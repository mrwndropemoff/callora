"""Publish once through the Central Portal API. Journal attempts before network writes."""
import base64
import json
import os
from pathlib import Path
import subprocess
import sys
import time
from uuid import UUID

from artifacts import CENTRAL, fetch, paths
from release import REPO, require, version_numbers

API = 'https://central.sonatype.com/api/v1/publisher/'
DEPLOYMENTS = f'repos/{REPO}/deployments'


def github(endpoint, **body):
    args = ['gh', 'api', endpoint]
    if body:
        args.extend(['--method', 'POST', '--input', '-'])
    return json.loads(subprocess.check_output(args, input=json.dumps(body).encode() if body else None))


def portal(endpoint, auth, upload=False):
    args = ['curl', '-q', '-sS', '--fail', '--max-time', '180', '--request', 'POST', '-K', '-']
    if upload:
        args.extend(['--form', 'bundle=@signed.zip;type=application/octet-stream'])
    # Never pass a token in a command argument or include a response body in an error.
    header = f'header = "Authorization: Bearer {auth}"\n'
    return subprocess.check_output([*args, API + endpoint], input=header.encode()).decode().strip()


def record(attempt, state, description):
    github(f'{DEPLOYMENTS}/{attempt}/statuses', state=state, description=description,
           auto_inactive=False, log_url=f'https://github.com/{REPO}/actions/runs/{os.environ["GITHUB_RUN_ID"]}')


def publish(version, sha):
    version_numbers(version)
    name = f'callora-{version}-{sha[:12]}'
    # Never infer absence from a timeout, authentication failure or partial propagation.
    for path in paths(version):
        if path.endswith('.pom') and fetch(CENTRAL, path) is not None:
            print('Central has release files. Skipping upload and requiring full verification.')
            return
    username = os.environ.pop('CENTRAL_USERNAME', '').strip()
    password = os.environ.pop('CENTRAL_PASSWORD', '').strip()
    require(username and password, 'Set CENTRAL_USERNAME and CENTRAL_PASSWORD from a Portal token.')
    auth = base64.b64encode(f'{username}:{password}'.encode()).decode()
    previous = github(f'{DEPLOYMENTS}?sha={sha}&environment=maven-central&per_page=100')
    attempt = next((d['id'] for d in previous if d['description'] == name), None)
    resume = os.getenv('DEPLOYMENT_ID', '').strip()
    deployment = ''
    if attempt:
        statuses = github(f'{DEPLOYMENTS}/{attempt}/statuses')
        last = statuses[0] if statuses else {}
        if last.get('state') == 'success':
            print('Already published. Continuing with verification.')
            return
        if last.get('state') == 'failure':
            require(os.getenv('RETRY_FAILED') == 'true', 'Portal rejected this deployment. Review it before retrying.')
            attempt = None
        else:
            deployment = last.get('description') or resume
            require(deployment, 'Upload outcome unknown. Inspect the Portal and supply its deployment ID.')
    if not attempt:
        require(not resume, 'Cannot resume an unrelated or failed deployment.')
        require(Path('signed.zip').is_file(), 'Missing signed bundle.')
        attempt = github(DEPLOYMENTS, ref=sha, environment='maven-central', description=name,
                         auto_merge=False, required_contexts=[])['id']
        try:
            deployment = portal(f'upload?name={name}&publishingType=AUTOMATIC', auth, upload=True)
        except subprocess.CalledProcessError:
            raise SystemExit('Upload outcome unknown. Check the Portal before retrying.') from None
        deployment = str(UUID(deployment))
        print('Portal deployment ID', deployment, flush=True)
        record(attempt, 'in_progress', deployment)
    deployment = str(UUID(deployment))
    for _ in range(120):
        result = json.loads(portal(f'status?id={deployment}', auth))
        require(result.get('deploymentName') == name, 'Unexpected deployment name. Inspect Portal status.')
        state = result['deploymentState']
        print(deployment, state, flush=True)
        if state == 'PUBLISHED':
            record(attempt, 'success', deployment)
            return
        if state == 'FAILED':
            record(attempt, 'failure', deployment)
            raise SystemExit('Validation failed. Inspect errors in the Central Portal.')
        time.sleep(20)
    raise SystemExit('Publication still pending. Retry to resume polling the same deployment.')


if __name__ == '__main__':
    publish(*sys.argv[1:])
