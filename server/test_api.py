"""Integration tests against a running API and a real PostgreSQL database. No SQLite fallback."""
import datetime,json,pathlib,subprocess,unittest,urllib.request,urllib.error,uuid
BASE='http://127.0.0.1:8088'
HTTP=urllib.request.build_opener(urllib.request.ProxyHandler({}))
def call(method,path,body=None,token=None):
    headers={'Content-Type':'application/json'}
    if token: headers['Authorization']='Bearer '+token
    req=urllib.request.Request(BASE+path,data=None if body is None else json.dumps(body).encode(),headers=headers,method=method)
    try:
        with HTTP.open(req,timeout=20) as r:return r.status,json.load(r)
    except urllib.error.HTTPError as e:
        with e:return e.code,json.load(e)
class ApiTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.prefix='itest_'+uuid.uuid4().hex[:8];cls.password='StudentPass_123'
        cls.a_name=cls.prefix+'_a';cls.b_name=cls.prefix+'_b'
        for name in [cls.a_name,cls.b_name]:
            code,r=call('POST','/auth/register',{'login':name,'password':cls.password});assert code==200,r
        credential=(pathlib.Path(__file__).parent/'.runtime/admin-credentials.txt').read_text().splitlines()
        admin_password=next(x.split(': ',1)[1] for x in credential if x.startswith('Password:'))
        code,r=call('POST','/auth/login',{'login':'admin','password':admin_password});assert code==200,r
        cls.admin=r['token']
    @classmethod
    def tearDownClass(cls):
        php=pathlib.Path('C:/OSPanel/modules/PHP-8.4/PHP')
        subprocess.run([str(php/'php.exe'),'-n','-d','extension_dir='+str(php/'ext'),'-d','extension=pdo_pgsql',str(pathlib.Path(__file__).parent/'tests_cleanup.php'),cls.prefix],check=True)
    def setUp(self):
        self.a=call('POST','/auth/login',{'login':self.a_name,'password':self.password})[1]['token']
        self.b=call('POST','/auth/login',{'login':self.b_name,'password':self.password})[1]['token']
        self.assertEqual(call('DELETE','/meals',token=self.a)[0],200)
    def meal(self,food=6):
        return {'id':str(uuid.uuid4()),'date':datetime.date.today().isoformat(),'type':0,'food':food,'grams':150}
    def food(self,name):return {'name':self.prefix+'_'+name,'category':9,'kcal':100,'protein':5,'fat':3,'carbs':12}
    def test_health_is_postgresql(self):
        status,r=call('GET','/health');self.assertEqual(status,200);self.assertEqual(r['database'],'PostgreSQL')
    def test_registration_cannot_grant_admin(self):
        status,r=call('POST','/auth/register',{'login':self.prefix+'_extra','password':self.password,'role':'admin'})
        self.assertEqual(status,200);self.assertEqual(r['user']['role'],'user')
        self.assertEqual(call('POST','/auth/register',{'login':self.prefix+'_extra','password':self.password})[0],409)
    def test_crud_persists_across_login(self):
        m=self.meal();status,r=call('POST','/meals',m,self.a);self.assertEqual(status,200);self.assertEqual(len(r['meals']),1)
        m['grams']=200;self.assertEqual(call('PUT','/meals/'+m['id'],m,self.a)[0],200)
        r=call('POST','/auth/login',{'login':self.a_name,'password':self.password})[1]
        self.assertEqual(float(r['meals'][0]['grams']),200)
        status,r=call('DELETE','/meals/'+m['id'],token=self.a);self.assertEqual(status,200);self.assertEqual(r['meals'],[])
    def test_other_user_cannot_access_diary(self):
        m=self.meal();call('POST','/meals',m,self.a)
        self.assertEqual(call('GET','/state',token=self.b)[1]['meals'],[])
        self.assertEqual(call('PUT','/meals/'+m['id'],m,self.b)[0],404)
        self.assertEqual(call('DELETE','/meals/'+m['id'],token=self.b)[0],404)
        self.assertEqual(len(call('GET','/state',token=self.a)[1]['meals']),1)
    def test_admin_rights_are_enforced_by_server(self):
        self.assertEqual(call('POST','/admin/foods',self.food('deny'),self.a)[0],403)
        self.assertEqual(call('PUT','/admin/foods/6',self.food('deny'),self.a)[0],403)
        self.assertEqual(call('DELETE','/admin/foods/6',token=self.a)[0],403)
        self.assertEqual(call('POST','/meals',self.meal())[0],401)
    def test_profile_and_goals_are_private_and_persistent(self):
        p={'name':'Тест','weight':75,'target':70,'height':180}
        self.assertEqual(call('PUT','/profile',p,self.a)[0],200)
        prefs={'goal':2300,'protein':30,'fat':30,'kj':False,'macros':True,'reminder':True}
        self.assertEqual(call('PUT','/preferences',prefs,self.a)[0],200)
        r=call('GET','/state',token=self.a)[1];self.assertEqual(float(r['profile']['weight']),75)
        self.assertEqual(r['profile']['preferences']['goal'],2300)
        r=call('GET','/state',token=self.b)[1];self.assertIsNone(r['profile']['weight']);self.assertEqual(r['profile']['preferences']['goal'],2000)
    def test_validation_rejects_bad_data(self):
        for grams in [0,-1,5001,float('nan')]:
            with self.subTest(grams=grams):
                m=self.meal();m['grams']=grams;self.assertIn(call('POST','/meals',m,self.a)[0],[400,422])
        m=self.meal();m['date']='2026-02-31';self.assertEqual(call('POST','/meals',m,self.a)[0],422)
        self.assertEqual(call('PUT','/profile',{'name':'x','height':2},self.a)[0],422)
        self.assertEqual(call('POST','/auth/login',{'login':"' OR 1=1 --",'password':self.password})[0],422)
    def test_import_deduplicates_and_is_private(self):
        f=self.food('import');f['barcode']='3017620422003'
        first=call('POST','/foods',f,self.a);self.assertEqual(first[0],200)
        second=call('POST','/foods',f,self.a);self.assertEqual(second[0],200)
        own=[x for x in second[1]['foods'] if x['name']==f['name']];self.assertEqual(len(own),1)
        self.assertFalse(any(x['name']==f['name'] for x in call('GET','/state',token=self.b)[1]['foods']))
        self.assertEqual(call('POST','/meals',self.meal(own[0]['id']),self.b)[0],422)
    def test_admin_archive_preserves_history_and_restore(self):
        f=self.food('common');status,r=call('POST','/admin/foods',f,self.admin);self.assertEqual(status,200)
        food=next(x for x in r['foods'] if x['name']==f['name']);id=food['id']
        self.assertEqual(call('POST','/meals',self.meal(id),self.a)[0],200)
        self.assertEqual(call('DELETE','/admin/foods/'+str(id),token=self.admin)[0],200)
        state=call('GET','/state',token=self.a)[1]
        self.assertEqual(len(state['meals']),1);self.assertFalse(next(x for x in state['foods'] if x['id']==id)['active'])
        self.assertEqual(call('POST','/meals',self.meal(id),self.a)[0],422)
        self.assertEqual(call('PUT','/admin/foods/'+str(id),f,self.admin)[0],200)
        self.assertEqual(call('POST','/meals',self.meal(id),self.a)[0],200)
    def test_logout_revokes_session(self):
        self.assertEqual(call('POST','/auth/logout',{},self.a)[0],200)
        self.assertEqual(call('GET','/state',token=self.a)[0],401)
    def test_password_reset_revokes_old_sessions(self):
        name=self.prefix+'_reset'
        r=call('POST','/auth/register',{'login':name,'password':self.password})[1]
        self.assertEqual(call('POST','/auth/login',{'login':name,'password':'WrongPass'})[0],401)
        self.assertEqual(call('POST','/auth/reset',{'login':name,'password':'NewPass_123','code':'wrong'})[0],401)
        self.assertEqual(call('POST','/auth/reset',{'login':name,'password':'NewPass_123','code':r['recoveryCode']})[0],200)
        self.assertEqual(call('GET','/state',token=r['token'])[0],401)
        self.assertEqual(call('POST','/auth/login',{'login':name,'password':self.password})[0],401)
        self.assertEqual(call('POST','/auth/login',{'login':name,'password':'NewPass_123'})[0],200)
if __name__=='__main__':unittest.main(verbosity=2)
