"""Offline tests for tag validation and immutable repository recovery."""
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import artifacts
import portal
import release


class Releases(unittest.TestCase):
    def test_stable_versions(self):
        for invalid in ('1.2', 'v1.2.3', '01.2.3', '0.1.0-SNAPSHOT', '../', '1.2.3\n'):
            with self.assertRaises(SystemExit):
                release.version_numbers(invalid)
        self.assertEqual((2, 10, 0), release.version_numbers('2.10.0'))

    def test_project_versions_and_notes(self):
        release.validate(Path('.'), release.pom('pom.xml', 'version'))
        with self.assertRaises(SystemExit):
            release.check_notes('v1.0.0 TBD' * 10, '1.0.0')

    def test_inventory(self):
        self.assertEqual(13, len(set(artifacts.paths('0.1.0'))))

    @patch('artifacts.subprocess.run')
    @patch('artifacts.fetch', return_value=None)
    def test_no_bootstrap_redeploy(self, fetch, run):
        with self.assertRaises(SystemExit):
            artifacts.github('0.1.0', Path('.'))
        run.assert_not_called()

    @patch('artifacts.subprocess.run')
    def test_mirror_preserves_existing_modules(self, run):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            for name in artifacts.paths('0.1.1'):
                artifacts.store(root/name, b'test')
            with patch('artifacts.fetch', return_value=b'test'):
                artifacts.github('0.1.1', root)
            with patch('artifacts.fetch', side_effect=[b'test', b'test', None, None, None]):
                with self.assertRaises(SystemExit):
                    artifacts.github('0.1.1', root)
            run.assert_not_called()


@patch.dict('os.environ', {'CENTRAL_USERNAME': 'fixture', 'CENTRAL_PASSWORD': 'fixture',
                           'DEPLOYMENT_ID': '', 'RETRY_FAILED': 'false'})
@patch('portal.fetch', return_value=None)
@patch('portal.github')
@patch('portal.portal')
class PortalRecovery(unittest.TestCase):
    version = '0.1.1'
    sha = 'abcdef123456'
    journal = [{'id': 10, 'description': 'callora-0.1.1-abcdef123456'}]
    deployment = '12345678-0000-4000-9000-000000000000'

    @patch('portal.record')
    @patch('portal.Path.is_file', return_value=True)
    def test_journal_before_upload_and_publish_once(self, is_file, record, api, github, fetch):
        github.side_effect = [[], {'id': 10}]

        def response(endpoint, auth, upload=False):
            if upload:
                self.assertEqual(2, github.call_count)
                self.assertIn('publishingType=AUTOMATIC', endpoint)
                return self.deployment
            return '{"deploymentName":"callora-0.1.1-abcdef123456","deploymentState":"PUBLISHED"}'

        api.side_effect = response
        portal.publish(self.version, self.sha)
        self.assertEqual(2, api.call_count)
        self.assertEqual(['in_progress', 'success'], [call.args[1] for call in record.call_args_list])

    def test_propagating_release(self, api, github, fetch):
        fetch.return_value = b'pom'
        portal.publish(self.version, self.sha)
        api.assert_not_called()

    def test_unknown_upload(self, api, github, fetch):
        github.side_effect = [self.journal, []]
        with self.assertRaises(SystemExit):
            portal.publish(self.version, self.sha)
        api.assert_not_called()

    def test_rejected_upload_needs_explicit_retry(self, api, github, fetch):
        github.side_effect = [self.journal, [{'state': 'failure'}]]
        with self.assertRaises(SystemExit):
            portal.publish(self.version, self.sha)
        api.assert_not_called()

    @patch('portal.record')
    def test_resume_without_another_upload(self, record, api, github, fetch):
        github.side_effect = [self.journal, [{'state': 'in_progress', 'description': self.deployment}]]
        api.return_value = '{"deploymentName":"callora-0.1.1-abcdef123456","deploymentState":"PUBLISHED"}'
        portal.publish(self.version, self.sha)
        self.assertEqual(1, api.call_count)
        self.assertEqual('status?id=' + self.deployment, api.call_args.args[0])
        record.assert_called_once_with(10, 'success', self.deployment)


if __name__ == '__main__':
    unittest.main()
