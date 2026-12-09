import concurrent.futures
import hashlib
import json
import urllib.request
import zipfile
from pathlib import Path

root = Path(__file__).parent / 'build' / 'client-baselines'
root.mkdir(parents=True, exist_ok=True)
manifest = json.load(urllib.request.urlopen('https://piston-meta.mojang.com/mc/game/version_manifest_v2.json', timeout=30))
versions = {row['id']: row['url'] for row in manifest['versions']}

def cache_file(folder, name, download):
    path = folder / name
    if not path.exists() or hashlib.sha1(path.read_bytes()).hexdigest() != download['sha1']:
        data = urllib.request.urlopen(download['url'], timeout=60).read()
        if hashlib.sha1(data).hexdigest() != download['sha1']:
            raise RuntimeError(f'Hash mismatch: {download["url"]}. Got {len(data)} bytes')
        path.write_bytes(data)
    return path

def prepare(version):
    folder = root / version
    folder.mkdir(exist_ok=True)
    config = json.load(urllib.request.urlopen(versions[version], timeout=30))
    jar = cache_file(folder, 'client.jar', config['downloads']['client'])
    cache_file(folder, 'client-mappings.txt', config['downloads']['client_mappings'])
    with zipfile.ZipFile(jar) as archive:
        archive.extract('version.json', folder)
        for name in archive.namelist():
            if name.startswith(('assets/minecraft/shaders/', 'assets/minecraft/textures/gui/sprites/hud/')) and not name.endswith('/'):
                archive.extract(name, folder)
        pack_version = json.loads(archive.read('version.json'))['pack_version']
        return (version, pack_version.get('resource', pack_version.get('resource_major')), pack_version)

with concurrent.futures.ThreadPoolExecutor(max_workers=4) as executor:
    for result in executor.map(prepare, [f'1.21.{minor}' for minor in range(4, 12)]):
        print(*result, flush=True)
