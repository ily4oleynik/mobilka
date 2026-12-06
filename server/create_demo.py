"""Create optional demonstration records through the same public API as the Android app."""
import datetime,json,pathlib,secrets,urllib.request,urllib.error,uuid
BASE='http://127.0.0.1:8088'
HTTP=urllib.request.build_opener(urllib.request.ProxyHandler({}))
file=pathlib.Path(__file__).parent/'.runtime/demo-credentials.json'
def request(path,method='POST',data=None,token=None):
    headers={'Content-Type':'application/json'}
    if token:headers['Authorization']='Bearer '+token
    req=urllib.request.Request(BASE+path,data=None if data is None else json.dumps(data).encode(),headers=headers,method=method)
    with HTTP.open(req,timeout=20) as r:return json.load(r)
if file.exists():
    credentials=json.loads(file.read_text());request('/auth/login',data=credentials)
    print('Demo account already exists. Credentials: server/.runtime/demo-credentials.json')
else:
    credentials={'login':'demo','password':secrets.token_urlsafe(18)}
    response=request('/auth/register',data=credentials);token=response['token']
    file.parent.mkdir(exist_ok=True)
    file.write_text(json.dumps(credentials,indent=2),encoding='utf-8')
    (file.parent/'demo-recovery.txt').write_text(response['recoveryCode'],encoding='utf-8')
    request('/profile',method='PUT',token=token,data={'name':'Демо-профиль','weight':75,'target':70,'height':180})
    for type,food,grams in [(0,0,60),(0,6,150),(1,3,200),(1,5,150),(2,17,150)]:
        request('/meals',token=token,data={'id':str(uuid.uuid4()),'date':datetime.date.today().isoformat(),'type':type,'food':food,'grams':grams})
    print('Created optional demo profile with 5 meals. Credentials: server/.runtime/demo-credentials.json')
