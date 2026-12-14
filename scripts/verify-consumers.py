"""Resolve the tagged consumers with empty caches and no GitHub repositories."""
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile

from artifacts import paths
from release import APPS, require


def verify(version, source, verified, rehearsal):
    with tempfile.TemporaryDirectory() as work:
        work = Path(work)
        settings = work/'settings.xml'
        origin = 'central'
        if rehearsal:
            origin = 'rehearsal'
            settings.write_text('<settings><profiles><profile><id>test</id><activation>'
                                '<activeByDefault>true</activeByDefault></activation><repositories>'
                                '<repository><id>rehearsal</id><url>' + verified.resolve().as_uri() +
                                '</url></repository></repositories></profile></profiles></settings>')
        else:
            settings.write_text('<settings/>\n')
        for app in APPS:
            project = work/app
            cache = project/'repository'
            shutil.copytree(source/'examples'/app, project, ignore=shutil.ignore_patterns('target'))
            pom = project/'pom.xml'
            contents = re.sub(r'<repositories>.*?</repositories>', '', pom.read_text(), flags=re.S)
            require('maven.pkg.github.com' not in contents, 'Remove GitHub Packages from the consumer.')
            pom.write_text(contents)
            env = {k: v for k, v in os.environ.items() if k in ('HOME', 'PATH', 'JAVA_HOME', 'LANG', 'MVNW_REPOURL')}
            subprocess.run([str(Path('mvnw').resolve()), '-B', '-ntp', '-s', str(settings), '-gs', str(settings),
                            f'-Dmaven.repo.local={cache}', 'clean', 'verify'], cwd=project, env=env, check=True)
            for name in paths(version):
                if name.endswith(('-sources.jar', '-javadoc.jar')):
                    continue
                if app == 'plain-java' and '/callora-quarkus/' in name:
                    continue
                require((cache/name).read_bytes() == (verified/name).read_bytes(), f'Unexpected {name}.')
                origins = (cache/name).parent/'_remote.repositories'
                require(Path(name).name + f'>{origin}=' in origins.read_text(), f'Wrong source for {name}.')
            print('Clean consumer passed:', origin, app)


if __name__ == '__main__':
    verify(sys.argv[1], Path(sys.argv[2]), Path(sys.argv[3]), sys.argv[4:] == ['--rehearse'])
