#!/usr/bin/env bash
#
# Post a pretend station closure on STAGING, for the `closure` UI suite
# (docs/IOS_UI_TESTS.md §5). STAGING ONLY: refuses unless the host's .env says
# APP_ENV=staging.
#
#   scripts/uitest/post_test_closure.sh <stop-id> "<station name>"
#   scripts/uitest/post_test_closure.sh 940GZZDLBOW "Bow Church DLR Station"
#
# Adds one closed notice to the latest rail answer and posts it to the
# backend's loopback ingest, as the Syncer does. The Syncer's next real post
# (about a minute) replaces it, so the closure clears by itself. The ingest
# secret is read on the host and never printed.
#
# Key: Env/Staging/ssh/staging_main_key (override with STAGING_SSH_KEY).

set -euo pipefail

STOP_ID="${1:?stop id, e.g. 940GZZDLBOW}"
STOP_NAME="${2:?station name, e.g. \"Bow Church DLR Station\"}"
[[ "$STOP_ID" =~ ^[0-9A-Za-z]+$ ]] || { echo "error: bad stop id" >&2; exit 2; }

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
KEY="${STAGING_SSH_KEY:-$ROOT/../Env/Staging/ssh/staging_main_key}"
HOST="ubuntu@79.72.94.209"

ssh -i "$KEY" "$HOST" "python3 - $(printf %q "$STOP_ID") $(printf %q "$STOP_NAME")" <<'PY'
import json, os, sqlite3, sys, time, urllib.request
sid, name = sys.argv[1], sys.argv[2]
base = os.path.expanduser('~/stationly-backend')
env = dict(l.rstrip('\n').split('=', 1) for l in open(f'{base}/.env') if '=' in l and not l.startswith('#'))
if env.get('APP_ENV') != 'staging':
    sys.exit('refused: this host is not staging')
row = sqlite3.connect(f'{base}/data/stationly.sqlite').execute(
    "SELECT data FROM station_status_state WHERE grp='rail'").fetchone()
if not row:
    sys.exit('no rail answer stored yet; wait for the Syncer')
p = json.loads(row[0])
now = int(time.time() * 1000)
p['at'] = now
p['notices'] = [n for n in p.get('notices', []) if n.get('id') != sid] + [{
    'id': sid, 'kind': 'closed', 'title': 'Station closed',
    'details': ['Staging test closure', 'Clears within a minute'],
    'strip': 'Station closed',
    'reason': f'{name} is closed for a staging test. It reopens within a minute.',
    'directions': [], 'lines': [], 'certain': True,
    'from': now - 60_000, 'to': now + 30 * 60_000, 'expiresAt': now + 30 * 60_000, 'at': now}]
p['statuses'] = [s for s in p.get('statuses', []) if s.get('id') != sid] + [
    {'id': sid, 'name': name, 'mode': 'dlr' if 'DL' in sid else 'tube', 'kind': 'closed', 'text': 'staging test'}]
req = urllib.request.Request(
    f"http://127.0.0.1:{env.get('PORT', '3000')}/internal/station-statuses",
    data=json.dumps(p).encode(), method='POST',
    headers={'Content-Type': 'application/json', 'X-Internal-Secret': env['LIVESTREAM_INGEST_SECRET']})
print('posted test closure for', name, '->', urllib.request.urlopen(req, timeout=10).status)
PY
