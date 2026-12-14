"""Prepare stable Callora releases and validate tags before any privileged job."""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

REPO = 'mrwndropemoff/callora'
MODULES = ('core', 'processor', 'quarkus')
APPS = ('plain-java', 'quarkus')
FIRST = '96e0469974fbb45302ac3646cb5497e279229a6b'


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def version_numbers(version):
    require(re.fullmatch(r'(?:0|[1-9][0-9]*)(?:\.(?:0|[1-9][0-9]*)){2}', version),
            'Use a stable X.Y.Z version without leading zeros.')
    return tuple(map(int, version.split('.')))


def git(*args):
    return subprocess.check_output(['git', *args], text=True).strip()


def pom(path, selector):
    root = ET.parse(path).getroot()
    return root.findtext('/'.join('{*}' + name for name in selector.split('/')))


def check_notes(notes, version):
    require(version in notes and len(notes.strip()) >= 40 and
            not re.search(r'\b(TODO|TBD|FIXME|PLACEHOLDER)\b', notes, re.I),
            'Supply meaningful versioned notes without placeholders.')


def validate(root, version):
    version_numbers(version)
    require(pom(root/'pom.xml', 'version') == version, 'Tag and project version disagree.')
    require(pom(root/'pom.xml', 'scm/tag') == 'v' + version, 'Unexpected SCM tag.')
    for module in MODULES:
        require(pom(root/f'callora-{module}/pom.xml', 'parent/version') == version,
                f'Wrong parent version in {module}.')
    for app in APPS:
        require(pom(root/f'examples/{app}/pom.xml', 'properties/callora.version') == version,
                f'Wrong example version in {app}.')
    check_notes((root/f'docs/releases/v{version}.md').read_text(), version)


def gate(tag):
    require(tag.startswith('v'), 'Expected vX.Y.Z.')
    version = tag[1:]
    version_numbers(version)
    ref = 'refs/tags/' + tag
    require(git('cat-file', '-t', ref) == 'tag', 'Use an annotated tag.')
    sha = git('rev-parse', ref + '^{commit}')
    git('merge-base', '--is-ancestor', sha, 'refs/remotes/origin/main')
    if os.environ['GITHUB_EVENT_NAME'] == 'push':
        require(sha == os.environ['GITHUB_SHA'], 'Tag changed since push.')
    if version == '0.1.0':
        require(sha == FIRST and git('rev-parse', ref) == '70091cba158f8fadc1a82d4bcbd876e5985dc860',
                'Original v0.1.0 tag required.')
    subprocess.run(['git', 'worktree', 'add', '--detach', 'source', sha], check=True)
    validate(Path('source'), version)
    url = f'repos/{REPO}/actions/workflows/ci.yml/runs?event=push&branch=main&head_sha={sha}'
    for _ in range(65):
        runs = json.loads(subprocess.check_output(['gh', 'api', url]))['workflow_runs']
        if runs:
            latest = runs[0]
            if latest['status'] == 'completed':
                require(latest['conclusion'] == 'success', 'Main CI must succeed for this commit.')
                print('Verified CI', latest['html_url'])
                break
        time.sleep(20)
    else:
        raise SystemExit('No successful main CI for the tagged commit. Retry after CI.')
    with open(os.environ['GITHUB_OUTPUT'], 'a') as output:
        print(f'version={version}\nsha={sha}', file=output)


def prepare(args):
    version = args.version
    new = version_numbers(version)
    old = pom('pom.xml', 'version')
    require(new > version_numbers(old), 'The release must increase the current version.')
    require(git('branch', '--show-current') == 'main', 'Switch to main.')
    require(not git('status', '--porcelain'), 'Commit or stash unrelated changes first.')
    tag = 'v' + version
    require(not git('tag', '--list', tag) and not git('ls-remote', '--tags', 'origin', 'refs/tags/' + tag),
            'This tag already exists.')
    remote = git('ls-remote', 'origin', 'refs/heads/main').split()[0]
    git('merge-base', '--is-ancestor', remote, 'HEAD')
    notes_path = Path(f'docs/releases/{tag}.md')
    if args.notes:
        notes = args.notes.read_text()
    elif notes_path.exists():
        notes = notes_path.read_text()
    else:
        changes = git('log', '--no-merges', '--format=- %s', f'v{old}..HEAD')
        require(changes, 'No changes since the previous tag. Supply --notes FILE.')
        notes = f'Callora {version}\n\n{changes}\n'
    check_notes(notes, version)
    edits = {notes_path: notes}
    for name in ['pom.xml', 'README.md', *(f'callora-{m}/pom.xml' for m in MODULES),
                 *(f'examples/{a}/pom.xml' for a in APPS)]:
        path = Path(name)
        text = path.read_text()
        if name == 'README.md':
            result = text.replace(old, version)
        elif name.startswith('examples/'):
            result = text.replace(f'<callora.version>{old}</callora.version>',
                                  f'<callora.version>{version}</callora.version>')
        else:
            result = text.replace(f'<version>{old}</version>', f'<version>{version}</version>', 1)
            result = result.replace(f'<tag>v{old}</tag>', f'<tag>{tag}</tag>')
        require(result != text, f'No version reference found in {name}.')
        edits[path] = result
    changelog = Path('CHANGELOG.md')
    entry = f'## [{version}](https://github.com/{REPO}/releases/tag/{tag})\n\n[Release notes]({notes_path})'
    edits[changelog] = changelog.read_text().replace('# Changelog', '# Changelog\n\n' + entry, 1)
    print(f'{old} -> {version}', *edits, notes, sep='\n')
    if args.dry_run:
        return
    for path, data in edits.items():
        path.write_text(data)
    validate(Path('.'), version)
    subprocess.run(['./mvnw', '-B', '-ntp', 'clean', 'install'], check=True)
    for app in APPS:
        subprocess.run(['./mvnw', '-B', '-ntp', '-f', f'examples/{app}/pom.xml', 'clean', 'verify'], check=True)
    git('add', '--', *map(str, edits))
    git('diff', '--cached', '--check')
    print(git('commit', '-m', f'Prepare Callora {version}', '--', *map(str, edits)))
    if args.publish:
        git('push', 'origin', 'main')
        git('tag', '-a', tag, '-m', f'Callora {version}')
        git('push', 'origin', 'refs/tags/' + tag)


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('version')
    parser.add_argument('--notes', type=Path)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument('--dry-run', action='store_true')
    mode.add_argument('--publish', action='store_true')
    mode.add_argument('--gate', action='store_true', help=argparse.SUPPRESS)
    args = parser.parse_args()
    gate(args.version) if args.gate else prepare(args)
