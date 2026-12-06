"""Start the Fedora loopback server using the preconfigured demo database."""
import argparse
import os
import pathlib
import re
from urllib.parse import urlsplit

root = pathlib.Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser()
parser.add_argument('--initialize-approved-demo', action='store_true',
                    help='enable Flyway for ukh_demo only after explicit approval')
args = parser.parse_args()
env = os.environ.copy()
raw = env.get('UKH_DB_URL', '')
if not raw.startswith('jdbc:postgresql://'):
    parser.error('Load the private UKH_DB_* development environment.')
try:
    url = urlsplit(raw[5:])
except ValueError:
    parser.error('Invalid development JDBC URL.')
if (not url.hostname or not url.hostname.endswith('.neon.tech') or '-pooler' in url.hostname
        or not re.fullmatch(r'[a-z0-9.-]+(?::[0-9]+)?', url.netloc) or url.path != '/ukh_demo' or url.fragment
        or url.query not in ('', 'sslmode=require', 'sslmode=verify-full')
        or not all(env.get(key) for key in ('UKH_DB_USER', 'UKH_DB_PASSWORD'))):
    parser.error('Expected a direct Neon JDBC URL for ukh_demo and its separate credentials.')
env['UKH_DB_URL'] = 'jdbc:postgresql://' + url.netloc + '/ukh_demo?sslmode=verify-full&sslrootcert=/etc/ssl/certs/ca-certificates.crt'
for key in list(env):
    if key.startswith(('SPRING_', 'UKH_TEST_DB_')):
        del env[key]
env['SPRING_FLYWAY_ENABLED'] = str(args.initialize_approved_demo).lower()
os.chdir(root)
os.execvpe('mvn', ['mvn', 'spring-boot:run', '-Dspring-boot.run.profiles=dev'], env)
