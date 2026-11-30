"""Consolidate exact packaged-runtime identity and original hosted evidence."""
import hashlib
import json
import os
import shutil
import struct
import tomllib
from pathlib import Path
import zipfile


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def read_json(path):
    return json.loads(Path(path).read_text())


def write_json(path, payload):
    Path(path).write_text(json.dumps(payload, indent=2) + '\n')


require(os.environ.get('GITHUB_ACTIONS') == 'true'
        and os.environ.get('RUNNER_ENVIRONMENT') == 'github-hosted',
        'Artifact audit requires the standard GitHub-hosted workflow')
jars = list(Path('build/libs').glob('Enhancement-Forge-1.21.1-*.jar'))
require(len(jars) == 1, f'Expected one production JAR, found {jars}')
jar = jars[0]
raw = jar.read_bytes()
digest = hashlib.sha256(raw).hexdigest()
packaged = read_json('build/packaged-runtime.json')
require(Path(packaged['path']).resolve() == jar.resolve()
        and packaged['file'] == jar.name and packaged['bytes'] == len(raw)
        and packaged['sha256'] == digest, 'Production JAR changed after packaging')
require(packaged['compiledForNeoForge'] == '21.1.249'
        and packaged['minecraft'] == '1.21.1'
        and packaged['expectedJavaRuntimeVersion'] == '21.0.13.1+2-LTS',
        'Packaged build target differs from the verified live target')

with zipfile.ZipFile(jar) as archive:
    names = archive.namelist()
    require(len(names) == len(set(names)), 'Duplicate archive entries')
    require(archive.testzip() is None, 'Corrupt archive entry')
    require(all(not p.startswith('/') and '..' not in p.split('/') for p in names), 'Unsafe archive path')
    for required in ('META-INF/neoforge.mods.toml', 'dev/anya/enhancement/EnhancementForge.class',
                     'assets/enhancementforge/textures/item/fluorite.png', 'data/enhancementforge/recipe/fluorite.json'):
        require(required in names, f'Missing production entry {required}')
    require(not any('/verification/' in p or '/visual/' in p or p.endswith('.jar') for p in names),
            'Test harness or dependency payload leaked into the production JAR')
    metadata = tomllib.loads(archive.read('META-INF/neoforge.mods.toml').decode('utf-8'))
    mod = next(m for m in metadata['mods'] if m['modId'] == 'enhancementforge')
    require(mod['version'] == packaged['modVersion'] == '0.1.0', 'Unexpected production mod version')
    dependencies = {d['modId']: d for d in metadata['dependencies']['enhancementforge']}
    require(set(dependencies) == {'neoforge', 'minecraft'}, 'Unexpected required third-party dependency')
    require(dependencies['neoforge']['versionRange'] == '[21.1.249,21.2)'
            and dependencies['minecraft']['versionRange'] == '[1.21.1,1.21.2)', 'Wrong packaged loader/game ranges')
    require(all(d['type'] == 'required' and d['side'] == 'BOTH' for d in dependencies.values()),
            'Loader/game dependencies must apply to client and server')
    require(metadata['modLoader'] == 'javafml' and metadata['loaderVersion'] == '[4,)', 'Wrong language loader range')
    require(metadata['features']['enhancementforge']['javaVersion'] == '[21,)', 'Missing Java 21 minimum')
    class_versions = set()
    for name in names:
        if name.endswith('.json') or name.endswith('.mcmeta'):
            json.loads(archive.read(name))
        if name.endswith('.class'):
            content = archive.read(name)
            require(content[:4] == b'\xca\xfe\xba\xbe', f'Invalid class file {name}')
            class_versions.add(struct.unpack('>H', content[6:8])[0])
            compiled = Path('build/classes/java/main') / name
            require(compiled.is_file() and content == compiled.read_bytes(),
                    'Packaged class differs from hosted compiled class: ' + name)
        elif name != 'META-INF/MANIFEST.MF' and not name.endswith('/'):
            resource = Path('build/resources/main') / name
            require(resource.is_file() and archive.read(name) == resource.read_bytes(),
                    'Packaged resource differs from hosted processed resource: ' + name)
    require(class_versions == {65}, f'Expected Java 21 class files (major 65), got {class_versions}')

provenance = {'commit': os.environ['GITHUB_SHA'], 'run_id': os.environ['GITHUB_RUN_ID'],
              'run_attempt': os.environ['GITHUB_RUN_ATTEMPT'], 'repository': os.environ['GITHUB_REPOSITORY']}
run_url = f"https://github.com/{provenance['repository']}/actions/runs/{provenance['run_id']}"
reports, identities = {}, {}
for stage, report_path, launch_path in (
        ('baseline', 'build/evidence/baseline.json', 'build/evidence/baseline-launch.json'),
        ('apotheosis', 'build/evidence/apotheosis.json', 'build/evidence/apotheosis-launch.json'),
        ('visual', 'build/visual/visual-verification.json', 'build/visual/visual-launch.json')):
    result = read_json(report_path)
    launch = read_json(launch_path)
    require(result.get('status') == 'PASS', f'{stage} runtime did not pass')
    identity = result['runtimeIdentity']
    require(identity['status'] == 'PASS' and identity['stage'] == stage, f'{stage} runtime identity did not pass')
    require(identity['minecraftVersion'] == identity['minecraftModVersion'] == '1.21.1'
            and identity['neoForgeVersion'] == '21.1.249', f'{stage} game/loader runtime differs from target')
    require(identity['javaFeature'] == 21 and identity['javaVersionNumbers'] == [21, 0, 13, 1]
            and identity['javaBuild'] == 2 and identity['javaRuntimeVersion'] == '21.0.13.1+2-LTS',
            f'{stage} JVM runtime differs from target')
    require(identity['githubCommit'] == provenance['commit'] and identity['githubRunId'] == provenance['run_id']
            and identity['githubRepository'] == provenance['repository'], f'{stage} runtime provenance mismatch')
    actual = identity['productionJar']
    require(actual['modId'] == 'enhancementforge' and actual['modVersion'] == '0.1.0'
            and actual['filename'] == jar.name and actual['bytes'] == len(raw)
            and actual['sha256'] == digest and actual['expectedSha256'] == digest
            and Path(actual['realPath']).resolve() == jar.resolve(), f'{stage} loaded a different production JAR')
    require(all(actual.get(key) is True for key in ('regularJar', 'pathMatchesExpected',
            'sha256MatchesExpected', 'classResourceMatchesJar', 'languageResourceMatchesJar')),
            f'{stage} did not prove loading the exact packaged mod and resources')
    require(launch['file'] == jar.name and launch['sha256'] == digest and launch['bytes'] == len(raw)
            and all(launch[k] == v for k, v in provenance.items()), f'{stage} launcher provenance mismatch')
    if stage == 'apotheosis':
        require(identity['apotheosisLoaded'] and identity['apotheosisVersion'] in ('8.9.0', '1.21.1-8.9.0'),
                'Required real Apotheosis 8.9.0 compatibility run is missing')
    else:
        require(identity['apotheosisLoaded'] is False, f'{stage} was intended to be the standalone runtime')
    if stage != 'visual':
        require(result['failureCount'] == 0 and result['caseCount'] >= (15 if stage == 'apotheosis' else 14),
                f'{stage} gameplay verification is incomplete')
    reports[stage], identities[stage] = result, identity

dependency_evidence = read_json('build/evidence/apotheosis-dependencies.json')
require(dependency_evidence['status'] == 'AVAILABLE' and dependency_evidence['root_version_id'] == 'veL1ccTb',
        'Missing author-published Apotheosis 8.9.0 dependency provenance')

scenarios = {
    'forge-plus12-locked.png': 'Actual forge opened by block interaction; +12 odds, costs and permanent unlock required',
    'forge-plus12-ready.png': 'Actual forge after the visible Unlock button; next-tier preview before Enhance',
    'forge-style-before-reroll.png': 'Server-synchronized +13 Aurora fixture in the actual forge before Reroll style',
    'forge-style-after-reroll.png': 'Actual server cosmetic roll after the visible Reroll style button; may retain the same style',
    'weapon-plus7-occasional-shine.png': '+7 fixture during its intermittent shine in the actual first-person renderer',
    'weapon-plus12-sparks.png': '+12 fixture during occasional visible sparks in the actual first-person renderer',
    'weapon-plus13-arcs-aura.png': '+13 fixture with connected electrical arcs and aura; Full effects',
    'weapon-plus13-effects-reduced.png': '+13 fixture with Reduced effects in the actual first-person renderer',
    'weapon-plus13-effects-off.png': '+13 fixture with enhancement effects Off in the actual first-person renderer',
    'weapon-plus13-third-person.png': '+13 held-weapon fixture in the actual native third-person renderer',
}
visual = reports['visual']
require(len(visual['screenshots']) == len(scenarios) and set(visual['screenshots']) == set(scenarios),
        'Expected visual scenarios are missing or duplicated')
screenshots = []
for filename in visual['screenshots']:
    path = Path('build/visual') / filename
    png = path.read_bytes()
    require(png[:8] == b'\x89PNG\r\n\x1a\n' and png[12:16] == b'IHDR', f'Invalid original PNG {filename}')
    width, height = struct.unpack('>II', png[16:24])
    require((width, height) == (1280, 800), f'Unexpected native screenshot size {filename}')
    screenshots.append({'file': filename, 'scenario': scenarios[filename], 'bytes': len(png),
                        'sha256': hashlib.sha256(png).hexdigest(), 'width': width, 'height': height})

out = Path('build/delivery')
out.mkdir(parents=True, exist_ok=True)
shutil.copy2('README.md', out / 'README.md')
shutil.copytree('docs', out / 'docs', dirs_exist_ok=True)
shutil.copy2('build/packaged-runtime.json', out / 'packaged-runtime.json')
shutil.copy2('build/visual/client.log', 'build/evidence/visual-client.log')
configs = {}
for root, filename, target in (
        (Path('run-verification'), 'enhancementforge-server.toml', 'enhancementforge-server.example.toml'),
        (Path('run-visual/config'), 'enhancementforge-client.toml', 'enhancementforge-client.example.toml')):
    candidates = sorted(root.rglob(filename))
    if candidates:
        source = candidates[0]
        shutil.copy2(source, out / target)
        configs[target] = source.as_posix()

jar_identity = {'file': jar.name, 'bytes': len(raw), 'sha256': digest}
report = dict(jar_identity, **provenance, run_url=run_url, entries=len(names),
              runner='standard GitHub-hosted ubuntu-24.04, public repository',
              minecraft=identities['baseline']['minecraftVersion'], neoforge=identities['baseline']['neoForgeVersion'],
              java=identities['baseline']['javaRuntimeVersion'], java_vendor=identities['baseline']['javaVendor'],
              class_file_major=65, mod_version=mod['version'], bundled_dependencies=[],
              dependency_ranges={key: value['versionRange'] for key, value in dependencies.items()},
              java_feature_range=metadata['features']['enhancementforge']['javaVersion'],
              language_loader_range=metadata['loaderVersion'], runtime_stages=identities,
              observed_config_paths=configs)
write_json(out / 'artifact-audit.json', report)
write_json(out / 'screenshot-provenance.json', dict(provenance, run_url=run_url,
           jar=jar_identity, runtime=identities['visual'], capture_method=visual['captureMethod'],
           scope=visual['fixtureNote'], screenshots=screenshots,
           headless_stages={'baseline': 'No screenshot; dedicated-server JSON and log evidence only',
                            'apotheosis': 'No screenshot; dedicated-server JSON and log evidence only'}))
(out / 'SHA256SUMS.txt').write_text(digest + '  ' + jar.name + '\n')
(out / 'EVIDENCE-INDEX.txt').write_text(
    f"Enhancement Forge exact packaged-JAR verification\nRun: {run_url}\nCommit: {provenance['commit']}\n"
    f"Artifact: Enhancement-Forge-1.21.1-verified\nJAR: {jar.name}\nBytes: {len(raw)}\nSHA-256: {digest}\n\n"
    "Headless: evidence/baseline.json and baseline-server.log; evidence/apotheosis.json and apotheosis-server.log.\n"
    "These dedicated-server checks have no screenshots. Apotheosis 8.9.0 is tested only in its headless stage.\n"
    "Graphical: visual/visual-verification.json and all ten original visual/*.png; evidence/visual-client.log.\n"
    "These are actual client captures from this run, using the same packaged JAR and a disposable integrated-server world.\n"
    "High-tier visual fixtures are not claimed random upgrade successes or evidence of a live/TEST installation.\n"
    "delivery/screenshot-provenance.json maps every original capture to its scenario, dimensions and hash.\n"
    "delivery/artifact-audit.json records actual game/loader/JVM/mod versions, packaged metadata ranges, and each loaded JAR.\n"
    "No player saves, downloaded third-party JARs, live data, or credentials are included.\n")
print(json.dumps(report, indent=2))
