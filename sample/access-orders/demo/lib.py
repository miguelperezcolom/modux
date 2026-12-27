"""What a browser and an API client send, through the two gateways. Secrets are read from .local and never printed."""
import base64, html, http.cookiejar, json, os, re, subprocess, time, urllib.error, urllib.parse as up, urllib.request as ur
HERE = os.path.dirname(os.path.abspath(__file__))
SHOP_DIR = os.path.dirname(HERE)
ACCESS_DIR = os.path.abspath(os.path.expanduser(os.environ['MODUX_ACCESS']))
ACCESS = 'http://localhost:' + os.environ.get('GATEWAY_PORT', '18688')
ACCESS_DIRECT = 'http://localhost:' + os.environ.get('ACCESS_PORT', '18642')
SHOP = 'http://localhost:' + os.environ.get('SHOP_GATEWAY_PORT', '18698')
SHOP_DIRECT = 'http://localhost:' + os.environ.get('SHOP_ORDERS_PORT', '18652')
KC = 'http://localhost:' + os.environ.get('KC_PORT', '18643')
ACCESS_UI, SHOP_UI = 'es.astra.access.infra.in.ui.pages', 'com.example.shop.orders.infra.in.ui.pages'
ADMIN = 'admin@example.com'
RUN = str(int(time.time()) % 1000000)

def env(path):
    return dict(l.split('=', 1) for l in open(path).read().splitlines() if '=' in l and not l.startswith('#'))
SECRETS = {**env(ACCESS_DIR + '/.local/settings.env'), **env(ACCESS_DIR + '/system/.env')}
PASSWORD = SECRETS['MODUX_USER_ADMIN_PASSWORD'].strip('"\'')

class Browser:
    def __init__(self, home):
        self.home = home
        # as browsers do, localhost counts as a secure origin: Keycloak marks its cookies Secure
        self.jar = http.cookiejar.CookieJar(http.cookiejar.DefaultCookiePolicy(secure_protocols=('http', 'https')))
        self.opener = ur.build_opener(ur.HTTPCookieProcessor(self.jar))
    def request(self, url, data=None, headers=None, method=None):
        try:
            r = self.opener.open(ur.Request(url, data, headers or {}, method=method), timeout=30)
            return r.status, r.read().decode('utf-8', 'replace'), r.url
        except urllib.error.HTTPError as e:
            return e.code, e.read().decode('utf-8', 'replace'), e.url
    def login(self, user, password=PASSWORD):
        status, body, final = self.request(self.home + '/oauth2/authorization/modux', headers={'Accept': 'text/html'})
        form = re.search(r'<form[^>]*id="kc-form-login"[^>]*action="([^"]+)"', body)
        if form:
            status, body, final = self.request(html.unescape(form[1]), up.urlencode(dict(username=user, password=password)).encode())
        self.ok = final.startswith(self.home) and 'kc-form-login' not in body
        self.final = final.split('?')[0]
        return self
    def csrf(self):
        return next(({'X-XSRF-TOKEN': up.unquote(c.value)} for c in self.jar if c.name == 'XSRF-TOKEN'), {})
    def json(self, path, payload=None, method=None, headers=None):
        status, body, _ = self.request(self.home + path, None if payload is None else json.dumps(payload).encode(),
            {'Content-Type': 'application/json', 'Accept': 'application/json', **self.csrf(), **(headers or {})}, method)
        try: return status, json.loads(body)
        except ValueError: return status, body

class Screens:
    """The requests Mateu's own CRUD screens send."""
    def __init__(self, browser, base, package, root):
        self.b, self.base, self.package, self.root = browser, base, package, root
    def run(self, seg, cls, action, state, params=None, initiator=None, headers=None):
        kind = '%s.%s.%sCrudOrchestrator' % (self.package, cls.lower(), cls)
        return self.b.json(self.base + '/mateu/v3/sync/' + seg, dict(serverSideType=kind, appState={}, componentState=state, parameters=params or {},
            initiatorComponentId=initiator or self.root, consumedRoute='' if not initiator else '/' + seg, route='/' + seg, actionId=action), headers=headers)
    def rows(self, seg, cls, headers=None):
        state = dict(_route='list', _componentRoute='/' + seg, _componentRouteEstablished=True, idFieldForRow='id', componentRoute='/' + seg, size=1000, page=0, sort=[])
        status, body = self.run(seg, cls, 'search', state, initiator='ux__%s_%s.%s.%sCrudOrchestrator_list' % (seg, self.package, cls.lower(), cls), headers=headers)
        found = []
        def walk(o):
            if isinstance(o, dict):
                if 'id' in o and '_rowNumber' in o: found.append(o)
                for v in o.values(): walk(v)
            elif isinstance(o, list):
                for v in o: walk(v)
        walk(body)
        return status, found, body
    def create(self, seg, cls, **fields):
        before = {r['id'] for r in self.rows(seg, cls)[1]}
        state = dict(id=None, _pageId='ux__%s_%s.%s.%sCrudOrchestrator_new' % (seg, self.package, cls.lower(), cls), _pageRoute='/' + seg, crud_selected_items=[], **fields)
        status, body = self.run(seg, cls, 'create', state, dict(crud_selected_items=[], initiatorState=state))
        new = [r for r in self.rows(seg, cls)[1] if r['id'] not in before]
        if len(new) != 1: raise RuntimeError('create %s: HTTP %s %s' % (seg, status, str(body)[:500]))
        return new[0]['id']
    def on(self, seg, cls, action, row, headers=None):
        state = dict(_route='list', _componentRoute='/' + seg, _componentRouteEstablished=True, idFieldForRow='id', componentRoute='/' + seg, size=10, page=0, sort=[], crud_selected_items=[row])
        return self.run(seg, cls, action, state, dict(crud_selected_items=[row], initiatorState=state), headers=headers)

def token(client, secret):
    r = ur.urlopen(KC + '/realms/access/protocol/openid-connect/token', up.urlencode(dict(grant_type='client_credentials', client_id=client, client_secret=secret)).encode(), timeout=10)
    return json.load(r)['access_token']

def kc(path, data=None, method=None):
    t = json.load(ur.urlopen(KC + '/realms/master/protocol/openid-connect/token', up.urlencode(dict(client_id='admin-cli', grant_type='password', username='admin', password=SECRETS['PROVISION_PASSWORD'])).encode(), timeout=10))['access_token']
    raw = ur.urlopen(ur.Request(KC + '/admin/realms/access' + path, None if data is None else json.dumps(data).encode(), {'Authorization': 'Bearer ' + t, 'Content-Type': 'application/json'}, method=method), timeout=10).read()
    return json.loads(raw) if raw else None

def kc_user(email):
    return next(iter(kc('/users?exact=true&email=' + up.quote(email))), None)

def compose(where, *args):
    e = {**os.environ, **SECRETS, 'SHOP_DB_PASSWORD': 'unused'}
    r = subprocess.run(['docker', 'compose', *args], cwd=where, env=e, capture_output=True, text=True, timeout=120)
    if r.returncode: raise RuntimeError(r.stderr[-400:])
    return r.stdout.strip()

def sql(query):
    """A read-only look at the state of the Access service."""
    assert query.lstrip().lower().startswith('select')
    return compose(ACCESS_DIR, 'exec', '-T', 'db', 'psql', '-U', 'user_app', '-d', 'access', '-At', '-c', query)

def granted(subject):
    r = ur.urlopen(ur.Request(ACCESS_DIRECT + '/v1/permissions/' + subject, headers={'Authorization': 'Bearer ' + token('permission-reader', SECRETS['MODUX_PERMISSION_READER_SECRET'])}), timeout=10)
    return json.load(r)['perm']

def wait(fn, seconds=60):
    end = time.time() + seconds
    while True:
        try:
            v = fn()
            if v: return v
        except Exception:
            if time.time() > end: raise
        if time.time() > end: return None
        time.sleep(1)
