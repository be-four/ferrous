"""Ferrous private Python package store. Only activate on interpreter startup."""
import hashlib
import importlib
import json
import os
import shutil
import sys
import threading
from pathlib import Path
from bundle_versions import BASE

LOCKED = {'numpy','pandas','packaging'} | {n for n in BASE if n.startswith('chaquopy-')}
NAMES = sorted(set(BASE) - LOCKED)
MODULE = {n:n.replace('-', '_') for n in NAMES}
MODULE.update({'spotifyscraper':'spotify_scraper','python-dateutil':'dateutil'})
_guard = threading.Lock()
_active = {}
_note = ''
_root = None
_results = {}


def write(key, value):
    tmp = _root / (key + '.tmp')
    with tmp.open('w') as stream:
        json.dump(value, stream)
        stream.flush()
        os.fsync(stream.fileno())
    tmp.replace(_root / key)


def digest(folder):
    h = hashlib.sha256()
    for f in sorted(folder.rglob('*')):
        if f.is_file():
            h.update(str(f.relative_to(folder)).encode() + b'\0')
            h.update(hashlib.sha256(f.read_bytes()).digest())
    return h.hexdigest()


def bootstrap(path):
    global _root, _active, _note
    if _root is not None:
        return
    _root = Path(path)
    old_path = sys.path[:]
    before = dict(sys.modules)
    try:
        _root.mkdir(parents=True, exist_ok=True)
        pending = _root / 'pending'
        marker = _root / 'starting'
        current = _root / 'active'
        if marker.exists():
            raise RuntimeError('Previous package startup was interrupted')
        manifest = pending if pending.exists() else current
        if not manifest.exists():
            return
        batch = json.loads(manifest.read_text())
        marker.touch()
        sys.dont_write_bytecode = True
        for name, item in batch.items():
            folder = _root / item['hash']
            if name not in NAMES or folder.parent != _root or not folder.is_dir() or digest(folder) != item['hash']:
                raise ValueError('Integrity check failed for ' + name)
            sys.path.insert(0, str(folder))
        for key in before:
            if key.split('.')[0] in {MODULE[n] for n in batch}:
                sys.modules.pop(key, None)
        for name, item in batch.items():
            mod = importlib.import_module(MODULE[name])
            if not Path(mod.__file__).is_relative_to(_root / item['hash']):
                raise ImportError(name + ' loaded from the wrong location')
        if batch:
            from yt_dlp import YoutubeDL
            from yt_dlp.networking import Request
            from yt_dlp.networking.common import _REQUEST_HANDLERS
            from yt_dlp.networking import _helper
            from ytmusicapi import YTMusic
            from spotify_scraper import SpotifyClient
        if pending.exists():
            pending.replace(current)
        marker.unlink()
        _active = batch
        _note = 'Integrity and import checks passed.' if batch else 'Bundled packages restored.'
    except BaseException as exc:
        sys.path[:] = old_path
        for key in list(sys.modules):
            if key not in before:
                sys.modules.pop(key, None)
        sys.modules.update(before)
        _note = f'Using bundled packages. {type(exc).__name__} • {exc}'
        for key in ('starting','pending','active'):
            try:
                (_root / key).unlink(missing_ok=True)
            except OSError:
                pass


def fetch(url, host, limit):
    from urllib.parse import urlsplit
    from urllib.request import build_opener, HTTPRedirectHandler, Request
    class NoRedirect(HTTPRedirectHandler):
        def redirect_request(self, *args):
            return None
    if urlsplit(url).scheme != 'https' or urlsplit(url).netloc != host:
        raise ValueError('Untrusted package URL')
    with build_opener(NoRedirect).open(Request(url, headers={'User-Agent':'Ferrous/1.17.0'}), timeout=12) as response:
        data = response.read(limit + 1)
    if len(data) > limit:
        raise ValueError('Download exceeds size limit')
    return data


def compatible(spec):
    from packaging.specifiers import SpecifierSet
    return SpecifierSet(spec or '').contains('.'.join(map(str,sys.version_info[:3])))


def check(name):
    from packaging.version import Version
    from packaging.utils import canonicalize_name, parse_wheel_filename
    data = json.loads(fetch(f'https://pypi.org/pypi/{name}/json','pypi.org',12<<20))
    version = Version(data['info']['version'])
    if version <= Version(_active.get(name,{}).get('version',BASE[name][0])):
        return 'Up to date', None
    if not version.is_prerelease and compatible(data['info'].get('requires_python')):
        for f in data['urls']:
            if f.get('yanked') or not f['filename'].endswith('.whl'):
                continue
            dist, v, _, tags = parse_wheel_filename(f['filename'])
            if canonicalize_name(dist)==name and v==version and compatible(f.get('requires_python')) and any(
                    t.interpreter in ('py3','py3%d'%sys.version_info.minor) and t.abi=='none' and t.platform=='any' for t in tags):
                return f'{version} available', (str(version), f)
    return f'{version} needs a compatible stable Python wheel', None


def install(name, version, wheel):
    from email import message_from_bytes
    from packaging.utils import canonicalize_name
    from packaging.version import Version
    from io import BytesIO
    from zipfile import ZipFile
    data = fetch(wheel['url'],'files.pythonhosted.org',24<<20)
    if hashlib.sha256(data).hexdigest() != wheel['digests']['sha256']:
        raise ValueError('PyPI SHA-256 mismatch')
    tmp = _root / 'stage'
    if tmp.exists():
        shutil.rmtree(tmp)
    tmp.mkdir()
    with ZipFile(BytesIO(data)) as z:
        if len(z.infolist()) > 8000 or sum(i.file_size for i in z.infolist()) > 64<<20:
            raise ValueError('Wheel exceeds extraction limits')
        meta, = [s for s in z.namelist() if s.endswith('.dist-info/METADATA') and s.count('/')==1]
        info = message_from_bytes(z.read(meta))
        if canonicalize_name(info['Name']) != name or Version(info['Version']) != Version(version) or not compatible(info['Requires-Python']):
            raise ValueError('Wheel metadata mismatch')
        module = MODULE[name]
        for entry in z.infolist():
            s = entry.filename
            parts = s.rstrip('/').split('/')
            if any(p in ('','.','..') for p in parts) or '\\' in s or (entry.external_attr>>16)&0o170000 == 0o120000:
                raise ValueError('Unsafe wheel path')
            if entry.is_dir() or parts[0].endswith('.data'):
                continue
            if parts[0] not in (module, module+'.py', meta.split('/')[0]) or s.lower().endswith(('.so','.dll','.pyd','.pth','.pyc','.dylib')):
                raise ValueError('Unsupported wheel file ' + s)
            target = tmp / s
            target.parent.mkdir(parents=True, exist_ok=True)
            with target.open('xb') as dest:
                dest.write(z.read(entry))
            target.chmod(0o400)
        if not ((tmp/module/'__init__.py').is_file() or (tmp/(module+'.py')).is_file()):
            raise ValueError('Missing Python module')
    key = digest(tmp)
    if (_root/key).exists():
        if digest(_root/key) != key:
            raise ValueError('Damaged local package')
        shutil.rmtree(tmp)
    else:
        tmp.rename(_root/key)
    return dict(version=version, hash=key, deps=info.get_all('Requires-Dist', []))


def validate(batch):
    from packaging.requirements import Requirement
    from packaging.utils import canonicalize_name
    for name, (_, deps) in BASE.items():
        for spec in batch.get(name,{}).get('deps',deps):
            req = Requirement(spec)
            if req.marker and not req.marker.evaluate({'extra':''}):
                continue
            dep = canonicalize_name(req.name)
            if req.url or req.extras or dep not in BASE or not req.specifier.contains(batch.get(dep,{}).get('version',BASE[dep][0])):
                raise ValueError(f'{name} requires {spec}')


def upgrade(apply):
    from concurrent.futures import ThreadPoolExecutor
    import packaging.utils
    batch = dict(_active)
    _results.clear()
    with ThreadPoolExecutor(max_workers=3) as pool:
        checks = {n:pool.submit(check,n) for n in NAMES}
        for name, future in checks.items():
            try:
                status, candidate = future.result()
                if candidate and apply:
                    batch[name] = install(name,*candidate)
                    status = 'Verified wheel'
                _results[name] = status
            except Exception as exc:
                _results[name] = f'{type(exc).__name__} • {exc}'
    if batch != _active:
        validate(batch)
        write('pending',batch)


def run(action):
    with _guard:
        pending = _root/'pending'
        message = _note
        try:
            if action == 'restore':
                write('pending',{})
                _results.clear()
            elif action in ('check','update') and not pending.exists():
                keep = {i['hash'] for i in _active.values()}
                for folder in _root.iterdir():
                    if folder.is_dir() and folder.name not in keep:
                        shutil.rmtree(folder)
                upgrade(action=='update')
                message = 'Check complete. Review each package below.'
        except Exception as exc:
            message = f'No changes applied. {type(exc).__name__} • {exc}'
        staged = json.loads(pending.read_text()) if pending.exists() else _active
        if pending.exists():
            message = 'Updates verified and staged.' if staged else 'Restore scheduled.'
        rows = []
        for name in NAMES + sorted(LOCKED):
            version = _active.get(name,{}).get('version',BASE[name][0])
            new = staged.get(name,{}).get('version',BASE[name][0])
            status = 'APK update required' if name in LOCKED else _results.get(name,'')
            if new != version:
                status = 'Next launch • ' + new
            rows.append(dict(name=name,version=version,status=status))
        return json.dumps(dict(message=message,pending=pending.exists(),changed=bool(staged or _active),
                               python=sys.version.split()[0],rows=rows))
