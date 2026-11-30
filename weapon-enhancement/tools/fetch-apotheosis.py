"""Fetch author-published MC1.21.1 NeoForge dependencies for this disposable hosted test only."""
import hashlib
import json
from pathlib import Path
import shutil
from urllib.parse import urlencode
from urllib.request import Request, urlopen

API = 'https://api.modrinth.com/v2/'
ROOT_VERSION = 'veL1ccTb'  # Official Apotheosis 1.21.1-8.9.0.
directory = Path('verification-libs')
directory.mkdir(exist_ok=True)
evidence = Path('build/evidence')
evidence.mkdir(parents=True, exist_ok=True)
records, seen = [], set()

def get(path):
    with urlopen(Request(API+path, headers={'User-Agent':'anya6666-EnhancementForge-hosted-verification/0.1'}), timeout=60) as response:
        return json.load(response)

def install(version):
    project = version['project_id']
    if project in seen:
        return
    seen.add(project)
    if '1.21.1' not in version['game_versions'] or 'neoforge' not in version['loaders']:
        raise ValueError(f'Wrong loader/game version for {project}: {version["version_number"]}')
    file = next((f for f in version['files'] if f.get('primary')), version['files'][0])
    name = file['filename']
    if Path(name).name != name or not name.endswith('.jar'):
        raise ValueError('Unexpected dependency filename')
    with urlopen(Request(file['url'], headers={'User-Agent':'anya6666-EnhancementForge-hosted-verification/0.1'}), timeout=120) as response:
        data = response.read()
    digest = hashlib.sha512(data).hexdigest()
    if digest != file['hashes']['sha512']:
        raise ValueError('Dependency hash mismatch')
    (directory/name).write_bytes(data)
    records.append({'project_id':project,'version_id':version['id'],'version':version['version_number'],
                    'filename':name,'sha256':hashlib.sha256(data).hexdigest(),'url':file['url']})
    for dep in version.get('dependencies',[]):
        if dep.get('dependency_type') != 'required':
            continue
        if dep.get('version_id'):
            install(get('version/'+dep['version_id']))
        elif dep.get('project_id'):
            versions = get('project/'+dep['project_id']+'/version?'+urlencode({'loaders':json.dumps(['neoforge']), 'game_versions':json.dumps(['1.21.1'])}))
            if not versions:
                raise ValueError('No compatible required dependency '+dep['project_id'])
            releases = [v for v in versions if v['version_type']=='release'] or versions
            install(releases[0])

try:
    root = get('version/'+ROOT_VERSION)
    if root['project_id'] != 'rqFWfVlz' or root['version_number'] != '1.21.1-8.9.0':
        raise ValueError('Pinned dependency must be the official Apotheosis 1.21.1-8.9.0 version')
    install(root)
    (directory/'READY').write_text('Apotheosis and official required dependencies hash-verified.\n')
    result = {'status':'AVAILABLE','root_version_id':ROOT_VERSION,'files':records}
except Exception as exc:
    # Preserve the diagnostic reason. The workflow requires READY and stops here if unavailable.
    shutil.rmtree(directory)
    directory.mkdir()
    result = {'status':'NOT_AVAILABLE','reason':str(exc),'files':records}
(evidence/'apotheosis-dependencies.json').write_text(json.dumps(result, indent=2)+'\n')
print(json.dumps(result, indent=2))
