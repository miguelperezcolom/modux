#!/usr/bin/env python3
"""The permission model, live: two gateways, Keycloak, PostgreSQL and two services.

    MODUX_ACCESS=<checkout of modux-access> python3 demo/demo.py [--outage]

Everybody is fictional and created through the Access screens. Prints PASS or FAIL per claim; exits 1 on any FAIL.
--outage also stops Keycloak for a while, so nobody else can sign in meanwhile.
"""
import sys
from concurrent.futures import ThreadPoolExecutor
from lib import *

results = []
def check(area, claim, expected, actual):
    ok = expected == actual
    results.append(ok)
    print('%s | %s | %s%s' % ('PASS' if ok else 'FAIL', area, claim, '' if ok else ' | expected %r, got %r' % (expected, actual)), flush=True)
    return ok

admin = Browser(ACCESS).login(ADMIN)
assert admin.ok, 'the administrator cannot sign in at ' + admin.final
ui = Screens(admin, '/access', ACCESS_UI, 'ux_root_app')
mail = lambda name: '%s-%s@example.test' % (name, RUN)
explain = lambda name, **k: admin.json('/v1/explain', dict(email=mail(name), **k))[1]

def subject(name):
    return sql("select i.subject from identity i join account_entity a on a.id=i.person where a.col_email='%s' and not i.pending" % mail(name))

def person(name):
    """Creates somebody in Access; what the invitation mail asks for (a password) is set in Keycloak."""
    account = ui.create('accounts', 'Account', email=mail(name))
    who = wait(lambda: subject(name))
    assert who, name + ' never reached Keycloak'
    kc('/users/' + who, dict(requiredActions=[], emailVerified=True, firstName=name, lastName='Example'), 'PUT')
    kc('/users/%s/reset-password' % who, dict(type='password', value=PASSWORD, temporary=False), 'PUT')
    return account, who

def role(name, *permissions):
    r = ui.create('roles', 'AccessRole', name=name + '-' + RUN)
    for p in permissions: ui.create('rolePermissions', 'Entitlement', accessRoleId=r, permission=p)
    return r

def assign(r, scope, account=None, team=None):
    return ui.create('assignments', 'Assignment', accessRoleId=r, accountId=account, teamId=team, scope=scope)

def shop(name):
    b = Browser(SHOP).login(mail(name))
    assert b.ok, name + ' cannot sign in at the shop: ' + b.final
    return b, Screens(b, '', SHOP_UI, 'ux_root_app')

def content(answer):
    status, body = answer
    if status != 200: return status
    rows = []
    def walk(o):
        if isinstance(o, dict):
            if 'store' in o and 'id' in o: rows.append(str(o['id']))
            for v in o.values(): walk(v)
        elif isinstance(o, list):
            for v in o: walk(v)
    walk(body)
    return sorted(set(rows), key=int)

names = ['manager', 'reader', 'palma', 'team', 'nobody']
people = {n: person(n) for n in names}
orders = role('Orders', 'orders:orders.view', 'orders:orders.place', 'orders:orders.cancel')
viewer = role('Viewer', 'orders:orders.view')
canceller = role('Canceller', 'orders:orders.cancel')
assign(orders, '*', account=people['manager'][0])
assign(viewer, '*', account=people['reader'][0])
assign(viewer, '*', account=people['palma'][0])
assign(canceller, 'store:palma', account=people['palma'][0])
afternoon = ui.create('teams', 'Team', name='Afternoon-' + RUN)
ui.create('memberships', 'Membership', accountId=people['team'][0], teamId=afternoon)
direct = assign(orders, 'store:palma', account=people['team'][0])
through = assign(orders, 'store:palma', team=afternoon)
with ThreadPoolExecutor(3) as pool: sessions = dict(zip(names, pool.map(shop, names)))
api = {n: s[0] for n, s in sessions.items()}
screen = {n: s[1] for n, s in sessions.items()}

def place(who, store):
    status, body = api[who].json('/v1/orders', dict(store=store, customer='Customer ' + RUN, status='PLACED'))
    return status, str(body)
def cancel(who, order): return api[who].json('/v1/orders/cancel', dict(id=int(order)))[0]
def status_of(order):
    return next((r['status'] for r in screen['manager'].rows('orders', 'Order')[1] if str(r['id']) == str(order)), None)
def text(v): return str(v.get('type') or v.get('message') or v) if isinstance(v, dict) else str(v)

# who gets in
check('identity', 'the Access administrator has no permission in the shop', 403, Browser(SHOP).login(ADMIN).json('/v1/orders')[0])
check('identity', 'somebody signed in without grants reads nothing', 403, api['nobody'].json('/v1/orders')[0])
check('identity', 'an anonymous API call is refused', 401, Browser(SHOP).json('/v1/orders')[0])
check('identity', 'a call to the service past the gateway is refused', 401, Browser(SHOP_DIRECT).json('/v1/orders')[0])
kc_token = token('permission-reader', SECRETS['MODUX_PERMISSION_READER_SECRET'])
check('identity', 'a token of the provider is not one of ours: the service refuses it', 401,
      Browser(SHOP_DIRECT).json('/v1/orders', headers={'Authorization': 'Bearer ' + kc_token})[0])
check('identity', 'somebody without access.view cannot open the Access screens', 403,
      Screens(Browser(ACCESS).login(mail('reader')), '/access', ACCESS_UI, 'ux_root_app').rows('accounts', 'Account')[0])

# reading and acting
(s1, p1), (s2, i1), (s3, p2) = place('manager', 'palma'), place('manager', 'ibiza'), place('manager', 'palma')
check('wildcard', 'a grant everywhere places orders in both stores', (200, 200, 200), (s1, s2, s3))
mine = lambda found: [o for o in found if o in (p1, i1, p2)] if isinstance(found, list) else found
check('reader', 'reads the orders of both stores', sorted([p1, i1, p2], key=int), mine(content(api['reader'].json('/v1/orders?size=1000'))))
check('reader', 'may not place one through the API', 403, place('reader', 'palma')[0])
check('reader', 'may not cancel one through the API', 403, cancel('reader', p1))
answer = screen['reader'].on('orders', 'Order', 'action-on-row-cancelOrder', dict(id=p1))
check('reader', 'the action of the screen, called by hand, changes nothing', 'PLACED', status_of(p1))
# 404, not 403: within what they may cancel, that order does not exist
check('scope', 'Palma may see Ibiza and still not cancel there', (True, 404), (i1 in content(api['palma'].json('/v1/orders?size=1000')), cancel('palma', i1)))
check('scope', 'the order of Ibiza stays as it was', 'PLACED', status_of(i1))
check('scope', 'picking Ibiza in the header does not widen the grant', 404,
      api['palma'].json('/v1/orders/cancel', dict(id=int(i1)), headers={'X-Scope': 'ibiza'})[0])
screen['palma'].on('orders', 'Order', 'action-on-row-cancelOrder', dict(id=i1))
check('scope', 'nor does the action of the screen', 'PLACED', status_of(i1))
check('scope', 'Palma cancels in Palma through the API', (200, 'CANCELLED'), (cancel('palma', p1), status_of(p1)))
screen['palma'].on('orders', 'Order', 'action-on-row-cancelOrder', dict(id=p2))
check('scope', 'and through the screen', 'CANCELLED', status_of(p2))
check('scope', 'somebody of Palma cannot place an order in Ibiza', 403, place('team', 'ibiza')[0])
check('wildcard', 'a grant everywhere cancels in Ibiza', (200, 'CANCELLED'), (cancel('manager', i1), status_of(i1)))

# two paths to the same permission
paths = text(explain('team', permission='orders:orders.cancel'))
check('paths', 'both paths are shown', (True, True), ('directly' in str(explain('team')).lower() or 'direct' in str(explain('team')).lower(), ('Afternoon-' + RUN) in str(explain('team'))))
before = granted(people['team'][1])
asked = str(ui.on('assignments', 'Assignment', 'action-on-row-askToDelete', dict(id=str(direct)))[1])
check('paths', 'before withdrawing, the confirmation says what stays and why', (True, True, '1'),
      (mail('team') + ' loses nothing.' in asked, 'through Afternoon-' + RUN in asked, sql('select count(*) from assignment_entity where id=%s' % direct)))
ui.on('assignments', 'Assignment', 'action-on-row-deleteConfirmed', dict(id=str(direct)))
gone = sql('select count(*) from assignment_entity where id=%s' % direct)
check('paths', 'one path is removed', '0', gone)
check('paths', 'and nothing is lost: the team still grants it', before, granted(people['team'][1]))
asked = str(ui.on('assignments', 'Assignment', 'action-on-row-askToDelete', dict(id=str(through)))[1])
check('paths', 'and of the last path, what is lost', True, mail('team') + ' loses orders:orders.cancel in store:palma' in asked)
ui.on('assignments', 'Assignment', 'action-on-row-deleteConfirmed', dict(id=str(through)))
check('paths', 'with the last path gone, nothing is granted', {}, {k: v for k, v in granted(people['team'][1]).items() if v})

# deactivation with a live session
check('deactivation', 'the manager is working', 200, api['manager'].json('/v1/orders')[0])
ui.on('accounts', 'Account', 'action-on-row-disableAccount', dict(id=str(people['manager'][0])))
check('deactivation', 'the grants are gone in the same transaction', {}, {k: v for k, v in granted(people['manager'][1]).items() if v})
started = time.time()
def ends(who):
    return wait(lambda: api[who].json('/v1/orders')[0] in (401, 403) and int(time.time() - started) + 1, 75)
with ThreadPoolExecutor(2) as pool: after = dict(zip(['team', 'manager'], pool.map(ends, ['team', 'manager'])))
check('revocation', 'a live session loses a removed grant', True, bool(after['team']))
check('deactivation', 'the live session of a disabled account too', True, bool(after['manager']))
print('     refused after %s s' % after)
check('deactivation', 'the provider disables the user', False, not wait(lambda: kc_user(mail('manager'))['enabled'] is False, 60))
check('deactivation', 'the account is kept', '1', sql("select count(*) from account_entity where col_email='%s'" % mail('manager')))

# who did it, once
who = sql('select subject from initial_admin')
check('audit', 'every change of an assignment names the administrator', '0',
      sql("select count(*) from journal where source='assignment_entity' and happened > now() - interval '10 minutes' and actor <> '%s'" % who))
check('audit', 'no entry lacks an actor or a time', '0', sql("select count(*) from journal where coalesce(actor,'')='' or happened is null"))
again = subprocess.run(['bash', ACCESS_DIR + '/bootstrap.sh', ADMIN], capture_output=True, text=True, cwd=ACCESS_DIR)
check('bootstrap', 'a second initialization is refused', True, again.returncode != 0)

# catalogue
def refused(permission):
    try: ui.create('rolePermissions', 'Entitlement', accessRoleId=viewer, permission=permission)
    except RuntimeError: return True
    return False
check('catalogue', 'an unknown permission cannot be granted', True, refused('orders:orders.refund'))
check('catalogue', 'nor one of a context nobody published', True, refused('billing:orders.view'))

if '--outage' in sys.argv:
    late = mail('late')
    compose(ACCESS_DIR, 'stop', 'kc')
    try:
        ui.create('accounts', 'Account', email=late)
        ui.on('accounts', 'Account', 'action-on-row-disableAccount', dict(id=str(people['reader'][0])))
        check('outage', 'disabling somebody takes their grants with the provider down', '0', sql("select count(*) from grants where subject='%s'" % people['reader'][1]))
        check('outage', 'the work waits, visibly', True, bool(wait(lambda: sql("select count(*) from identity i join account_entity a on a.id=i.person where i.pending and i.attempts > 0 and a.col_email in ('%s','%s')" % (late, mail('reader'))) == '2', 60)))
    finally:
        compose(ACCESS_DIR, 'start', 'kc')
    check('outage', 'and is done when the provider is back, with nobody asking again', True,
          bool(wait(lambda: kc_user(late) and kc_user(mail('reader'))['enabled'] is False, 240)))

print('%d passed, %d failed' % (sum(results), len(results) - sum(results)))
sys.exit(not all(results))
