"""Atomic, idempotent and owner-isolated PostgreSQL synchronization."""
import copy, unittest, uuid
from test_api import call
import test_api as base_api

class SyncTests(unittest.TestCase):
    setUpClass=classmethod(base_api.ApiTests.setUpClass.__func__)
    tearDownClass=classmethod(base_api.ApiTests.tearDownClass.__func__)
    setUp=base_api.ApiTests.setUp
    meal=base_api.ApiTests.meal
    def batch(self,*ops,base=None,token=None):
        token=token or self.a
        if base is None:base=call('GET','/state',token=token)[1]['revision']
        return call('POST','/sync',{'baseRevision':base,'operations':list(ops)},token)
    def op(self,kind,body):return {'id':str(uuid.uuid4()),'kind':kind,'body':body}
    def test_batch_is_atomic_on_invalid_second_operation(self):
        before=call('GET','/state',token=self.a)[1]
        good=self.op('meal_save',self.meal())
        bad=self.op('meal_save',dict(self.meal(),grams=-1))
        self.assertEqual(self.batch(good,bad)[0],422)
        after=call('GET','/state',token=self.a)[1]
        self.assertEqual(after['meals'],[]);self.assertEqual(after['revision'],before['revision'])
        self.assertEqual(self.batch(good)[0],200)
    def test_lost_response_retry_does_not_duplicate_or_accept_changed_payload(self):
        op=self.op('meal_save',self.meal());base=call('GET','/state',token=self.a)[1]['revision']
        status,first=self.batch(op,base=base);self.assertEqual(status,200)
        status,retry=self.batch(op,base=base);self.assertEqual(status,200)
        self.assertEqual(retry['revision'],first['revision']);self.assertEqual(len(retry['meals']),1)
        reordered=dict(reversed(list(op.items())));reordered['body']=dict(reversed(list(op['body'].items())))
        self.assertEqual(self.batch(reordered,base=base)[0],200)
        changed=copy.deepcopy(op);changed['body']['grams']=200
        self.assertEqual(self.batch(changed)[0],409)
        self.assertEqual(float(call('GET','/state',token=self.a)[1]['meals'][0]['grams']),150)
    def test_conflict_requires_explicit_rebase_and_preserves_unrelated_record(self):
        base=call('GET','/state',token=self.a)[1]['revision']
        local=self.op('meal_save',self.meal())
        remote=self.meal();self.assertEqual(call('POST','/meals',remote,self.a)[0],200)
        status,conflict=self.batch(local,base=base);self.assertEqual(status,409);self.assertTrue(conflict['conflict'])
        self.assertEqual(len(conflict['serverState']['meals']),1)
        status,merged=self.batch(local,base=conflict['serverState']['revision']);self.assertEqual(status,200)
        self.assertEqual({m['id'] for m in merged['meals']},{local['body']['id'],remote['id']})
    def test_sync_cannot_overwrite_another_owners_meal(self):
        foreign=self.meal();self.assertEqual(call('POST','/meals',foreign,self.b)[0],200)
        status,_=self.batch(self.op('meal_save',dict(foreign,grams=400)))
        self.assertEqual(status,403)
        row=next(m for m in call('GET','/state',token=self.b)[1]['meals'] if m['id']==foreign['id'])
        self.assertEqual(float(row['grams']),150)
    def test_full_diary_profile_and_preferences_batch(self):
        meal=self.meal();changed=dict(meal,grams=220)
        prefs={'goal':2400,'protein':30,'fat':30,'kj':False,'macros':True,'reminder':False}
        ops=[self.op('meal_save',meal),self.op('meal_save',changed),
             self.op('profile',{'name':'Offline student','weight':76,'target':70,'height':180}),self.op('preferences',prefs)]
        status,r=self.batch(*ops);self.assertEqual(status,200)
        self.assertEqual(float(r['meals'][0]['grams']),220);self.assertEqual(r['profile']['preferences'],prefs)
        self.assertEqual(r['profile']['name'],'Offline student')
        status,r=self.batch(self.op('meal_delete',{'id':meal['id']}));self.assertEqual(status,200);self.assertEqual(r['meals'],[])
        status,r=self.batch(self.op('meal_save',self.meal()),self.op('meal_clear',{}));self.assertEqual(status,200);self.assertEqual(r['meals'],[])

if __name__=='__main__':unittest.main(verbosity=2)
