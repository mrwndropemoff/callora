"""Collect, sign and independently validate the fixed Callora release inventory."""
import base64
import hashlib
import io
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import time
import zipfile

from release import MODULES, REPO, require, version_numbers

CENTRAL = 'https://repo.maven.apache.org/maven2'
GITHUB = 'https://maven.pkg.github.com/' + REPO
FINGERPRINT = '94B4A2829F000B280B16FA1116B4D78865DDCBB9'
KEY = Path(__file__).resolve().parents[1] / 'docs/keys/callora.asc'
GROUP = 'io/github/mrwndropemoff'


def paths(version):
    version_numbers(version)
    for module in ('parent', *MODULES):
        name = 'callora-' + module
        stem = f'{GROUP}/{name}/{version}/{name}-{version}'
        yield stem + '.pom'
        if module != 'parent':
            for classifier in ('', '-sources', '-javadoc'):
                yield stem + classifier + '.jar'


def fetch(repo, name):
    """Return None only for a confirmed 404. Never pass credentials on argv."""
    config = ''
    if repo == GITHUB:
        user = os.environ['GITHUB_ACTOR']
        token = os.environ['GITHUB_TOKEN']
        auth = base64.b64encode(f'{user}:{token}'.encode()).decode()
        config = f'header = "Authorization: Basic {auth}"\n'
    data = subprocess.check_output(
        ['curl', '-q', '-sSL', '--proto', '=https', '--max-time', '90', '--retry', '3',
         '-K', '-', '-w', '%{http_code}', f'{repo}/{name}'], input=config.encode())
    code = int(data[-3:])
    if code == 404:
        return None
    require(code == 200 and data[:-3], f'{name} returned HTTP {code}.')
    return data[:-3]


def collect(root, version, dest):
    dest.mkdir(parents=True, exist_ok=True)
    initial = version == '0.1.0'
    if initial:
        # The tagged POM predates the staging plugin. Preserve original bytes,
        # including ZIP timestamps and the original publication metadata.
        for name in paths(version):
            data = fetch(GITHUB, name)
            require(data, f'Missing original {name}. Refusing to recreate it.')
            module = name.split('/')[-3]
            folder = root if module == 'callora-parent' else root/module
            if name.endswith('.pom'):
                require(data == (folder/'pom.xml').read_bytes(), f'Tag and published {name} differ.')
            else:
                with zipfile.ZipFile(io.BytesIO(data)) as original:
                    require(original.testzip() is None, f'Corrupt {name}.')
                    if not name.endswith(('-sources.jar', '-javadoc.jar')):
                        with zipfile.ZipFile(folder/'target'/Path(name).name) as rebuilt:
                            def contents(jar):
                                return {p: jar.read(p) for p in jar.namelist()
                                        if not p.endswith('/') and p != 'META-INF/MANIFEST.MF'}
                            require(contents(original) == contents(rebuilt), f'Runtime mismatch in {name}.')
            store(dest/name, data)
    else:
        with zipfile.ZipFile(root/'target/central-publishing/central-bundle.zip') as bundle:
            for name in paths(version):
                data = bundle.read(name)
                for algorithm in ('md5', 'sha1', 'sha256', 'sha512'):
                    digest = hashlib.new(algorithm, data).hexdigest()
                    require(digest == bundle.read(name + '.' + algorithm).decode().strip(),
                            f'Staged checksum mismatch for {name}.')
                store(dest/name, data)


def store(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)
    if path.suffix in (".jar", ".pom"):
        Path(str(path) + ".sha1").write_text(hashlib.sha1(data).hexdigest())


def check_signature(gpg, data, signature):
    status = subprocess.check_output([*gpg, '--status-fd', '1', '--verify', str(signature), str(data)],
                                     stderr=subprocess.DEVNULL)
    require(f'[GNUPG:] VALIDSIG {FINGERPRINT} '.encode() in status, f'Unexpected signer for {data}.')


def keyring(home):
    gpg = ['gpg', '--batch', '--homedir', home, '--no-auto-key-retrieve']
    subprocess.run([*gpg, '--import', str(KEY)], check=True, stderr=subprocess.DEVNULL)
    return gpg


def sign(version, folder, output):
    key = os.environ.pop('CALLORA_SIGNING_KEY').encode()
    password = os.environ.pop('CALLORA_SIGNING_PASSPHRASE').strip().encode()
    require(key and password, 'Both Callora signing secrets are required.')
    with tempfile.TemporaryDirectory() as home, zipfile.ZipFile(output, 'w', zipfile.ZIP_DEFLATED) as bundle:
        gpg = keyring(home)
        subprocess.run([*gpg, '--import'], input=key, check=True, stderr=subprocess.DEVNULL)
        for name in paths(version):
            file = folder/name
            data = file.read_bytes()
            signature = Path(home)/'signature.asc'
            subprocess.run([*gpg, '--yes', '--pinentry-mode', 'loopback', '--passphrase-fd', '0',
                            '--local-user', FINGERPRINT, '--digest-algo', 'SHA256', '--armor',
                            '--output', str(signature), '--detach-sign', str(file)], input=password, check=True)
            check_signature(gpg, file, signature)
            bundle.writestr(name, data)
            bundle.writestr(name + '.asc', signature.read_bytes())
            for algorithm in ('md5', 'sha1', 'sha256', 'sha512'):
                bundle.writestr(name + '.' + algorithm, hashlib.new(algorithm, data).hexdigest())
            print('Signed and verified', name)


def download(version, dest):
    """Allow for gradual replication to Central's public Maven endpoint."""
    deadline = time.monotonic() + 2700
    with tempfile.TemporaryDirectory() as home:
        gpg = keyring(home)
        for name in paths(version):
            for suffix in ('', '.asc', '.sha1', '.md5'):
                while (data := fetch(CENTRAL, name + suffix)) is None:
                    require(time.monotonic() < deadline, f'Waiting for Central propagation of {name + suffix}.')
                    time.sleep(30)
                store(dest/(name + suffix), data)
            file = dest/name
            for algorithm in ('md5', 'sha1'):
                digest = hashlib.new(algorithm, file.read_bytes()).hexdigest()
                require(digest == (dest/(name + '.' + algorithm)).read_text().split()[0],
                        f'Checksum mismatch for {name}.')
            check_signature(gpg, file, dest/(name + '.asc'))
            print('Verified from Central', name, flush=True)


def github(version, folder):
    """Mirror verified Central bytes one complete GAV at a time."""
    for module in ('parent', *MODULES):
        names = [p for p in paths(version) if f'/callora-{module}/' in p]
        remote = [fetch(GITHUB, name) for name in names]
        if any(remote):
            require(all(data == (folder/name).read_bytes() for name, data in zip(names, remote)),
                    f'Partial or conflicting GitHub package {module}. Inspect it before retrying.')
            print('Already verified on GitHub', module)
            continue
        require(version != '0.1.0', 'Original GitHub Packages artifacts must never be recreated.')
        files = [str((folder/name).resolve()) for name in names]
        command = ['./mvnw', '-B', '-ntp', '-N', 'org.apache.maven.plugins:maven-deploy-plugin:3.1.4:deploy-file',
                   '-DrepositoryId=github', '-Durl=' + GITHUB, '-DpomFile=' + files[0],
                   '-Dfile=' + files[0 if module == 'parent' else 1]]
        if module != 'parent':
            command.extend(['-Dsources=' + files[2], '-Djavadoc=' + files[3]])
        subprocess.run(command, check=True)
        for name in names:
            require(fetch(GITHUB, name) == (folder/name).read_bytes(), f'Verify GitHub upload of {name}.')


if __name__ == '__main__':
    action, version, folder, *extra = sys.argv[1:]
    version_numbers(version)
    folder = Path(folder)
    if action == 'collect':
        collect(Path(extra[0]), version, folder)
    elif action == 'sign':
        sign(version, folder, Path(extra[0]))
    elif action == 'download':
        download(version, folder)
    elif action == 'github':
        github(version, folder)
    else:
        raise SystemExit('Unknown artifact operation.')
