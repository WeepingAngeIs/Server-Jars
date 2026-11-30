import hashlib
import json
import os
from pathlib import Path
import zipfile

jars = list(Path('build/libs').glob('Enhancement-Forge-1.21.1-*.jar'))
assert len(jars) == 1, jars
jar = jars[0]
with zipfile.ZipFile(jar) as archive:
    names = archive.namelist()
    assert len(names) == len(set(names)), 'Duplicate archive entries'
    assert archive.testzip() is None, 'Corrupt archive entry'
    assert all(not p.startswith('/') and '..' not in p.split('/') for p in names)
    assert 'META-INF/neoforge.mods.toml' in names
    assert 'dev/anya/enhancement/EnhancementForge.class' in names
    assert 'assets/enhancementforge/textures/item/fluorite.png' in names
    assert 'data/enhancementforge/recipe/fluorite.json' in names
    assert not any('/verification/' in p or '/visualverification/' in p.lower() or p.endswith('.jar') for p in names), 'Test or dependency payload leaked'
    for name in names:
        if name.endswith('.json') or name.endswith('.mcmeta'):
            json.loads(archive.read(name))
raw = jar.read_bytes()
report = {'file':jar.name,'bytes':len(raw),'sha256':hashlib.sha256(raw).hexdigest(),'entries':len(names),
          'commit':os.environ['GITHUB_SHA'],'run_id':os.environ['GITHUB_RUN_ID'],
          'repository':os.environ['GITHUB_REPOSITORY'],'runner':'standard GitHub-hosted ubuntu-24.04, public repository',
          'minecraft':'1.21.1','neoforge':'21.1.255','java':21,'bundled_dependencies':[]}
out = Path('build/delivery');out.mkdir(parents=True,exist_ok=True)
(out/'artifact-audit.json').write_text(json.dumps(report,indent=2)+'\n')
(out/'SHA256SUMS.txt').write_text(report['sha256']+'  '+jar.name+'\n')
print(json.dumps(report,indent=2))
