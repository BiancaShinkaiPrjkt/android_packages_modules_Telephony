import unittest
from unittest.mock import patch, mock_open, MagicMock
import os
import subprocess
import sys

# Import the module to be tested
import update_libphonenumber

class TestUpdateLibphonenumber(unittest.TestCase):

    @patch('update_libphonenumber.os.getcwd')
    @patch('update_libphonenumber.os.path.exists')
    def test_get_workspace_root_found(self, mock_exists, mock_getcwd):
        mock_getcwd.return_value = '/a/b/c/d'

        def exists_side_effect(path):
            if path == '/a/b/build/envsetup.sh':
                return True
            return False

        mock_exists.side_effect = exists_side_effect

        self.assertEqual(update_libphonenumber.get_workspace_root(), '/a/b')

    @patch('update_libphonenumber.os.getcwd')
    @patch('update_libphonenumber.os.path.exists')
    def test_get_workspace_root_not_found(self, mock_exists, mock_getcwd):
        mock_getcwd.return_value = '/a/b/c/d'
        mock_exists.return_value = False
        self.assertIsNone(update_libphonenumber.get_workspace_root())

    @patch('update_libphonenumber.subprocess.run')
    def test_run_command_success(self, mock_run):
        mock_result = MagicMock()
        mock_result.returncode = 0
        mock_result.stdout = 'test output\n'
        mock_run.return_value = mock_result

        output = update_libphonenumber.run_command(['echo', 'test output'])
        self.assertEqual(output, 'test output')
        mock_run.assert_called_once()

    @patch('update_libphonenumber.subprocess.run')
    def test_run_command_failure(self, mock_run):
        mock_result = MagicMock()
        mock_result.returncode = 1
        mock_result.stdout = 'error output\n'
        mock_run.return_value = mock_result

        with self.assertRaises(subprocess.CalledProcessError):
            update_libphonenumber.run_command(['failing_cmd'])

    @patch('update_libphonenumber.os.path.exists')
    def test_check_paths_exist_all_exist(self, mock_exists):
        mock_exists.return_value = True
        # Should not raise any exception or sys.exit
        update_libphonenumber.check_paths_exist({'/path1': 'desc1', '/path2': 'desc2'})

    @patch('update_libphonenumber.sys.exit')
    @patch('update_libphonenumber.os.path.exists')
    def test_check_paths_exist_missing(self, mock_exists, mock_exit):
        def exists_side_effect(path):
            return path == '/path1'
        mock_exists.side_effect = exists_side_effect
        mock_exit.side_effect = SystemExit(1)

        with self.assertRaises(SystemExit):
            update_libphonenumber.check_paths_exist({'/path1': 'desc1', '/path2': 'desc2'})
        mock_exit.assert_called_once_with(1)

    @patch('update_libphonenumber.run_command')
    def test_get_latest_commit_info(self, mock_run_command):
        mock_run_command.side_effect = ['abcdef123456', 'Initial commit']
        commit, subject = update_libphonenumber.get_latest_commit_info('/ext/dir')
        self.assertEqual(commit, 'abcdef123456')
        self.assertEqual(subject, 'Initial commit')

    @patch('update_libphonenumber.os.path.exists')
    def test_get_last_synced_commit_exists(self, mock_exists):
        mock_exists.return_value = True
        m_open = mock_open(read_data='123456abcdef\n')
        with patch('update_libphonenumber.open', m_open):
            commit = update_libphonenumber.get_last_synced_commit('/path/to/file')
            self.assertEqual(commit, '123456abcdef')

    @patch('update_libphonenumber.os.path.exists')
    def test_get_last_synced_commit_not_exists(self, mock_exists):
        mock_exists.return_value = False
        commit = update_libphonenumber.get_last_synced_commit('/path/to/file')
        self.assertEqual(commit, '')

    @patch('update_libphonenumber.run_command')
    def test_build_libphonenumber(self, mock_run_command):
        update_libphonenumber.build_libphonenumber('/workspace', 'my_target')
        mock_run_command.assert_called_once_with(
            "source build/envsetup.sh && lunch my_target && m libphonenumber-platform-nogeocoder",
            cwd='/workspace', shell=True
        )

    @patch('update_libphonenumber.subprocess.run')
    @patch('update_libphonenumber.os.path.exists')
    def test_copy_jar_file_success(self, mock_exists, mock_run):
        mock_exists.return_value = True
        update_libphonenumber.copy_jar_file('/src.jar', '/dest.jar')
        mock_run.assert_called_once_with(["cp", "/src.jar", "/dest.jar"], check=True)

    @patch('update_libphonenumber.sys.exit')
    @patch('update_libphonenumber.os.path.exists')
    def test_copy_jar_file_missing_src(self, mock_exists, mock_exit):
        mock_exists.return_value = False
        mock_exit.side_effect = SystemExit(1)
        with self.assertRaises(SystemExit):
            update_libphonenumber.copy_jar_file('/src.jar', '/dest.jar')
        mock_exit.assert_called_once_with(1)

    def test_update_tracking_file(self):
        m_open = mock_open()
        with patch('update_libphonenumber.open', m_open):
            update_libphonenumber.update_tracking_file('/path/file', 'abcdef')
            m_open.assert_called_once_with('/path/file', 'w')
            m_open().write.assert_called_once_with('abcdef\n')

    @patch('update_libphonenumber.run_command')
    def test_run_telephony_tests_success(self, mock_run_command):
        update_libphonenumber.run_telephony_tests('/workspace', 'my_target')
        mock_run_command.assert_called_once()

    @patch('update_libphonenumber.run_command')
    def test_run_telephony_tests_failure(self, mock_run_command):
        mock_run_command.side_effect = subprocess.CalledProcessError(1, 'cmd')
        # Should not raise exception
        update_libphonenumber.run_telephony_tests('/workspace', 'my_target')
        mock_run_command.assert_called_once()

    @patch('update_libphonenumber.os.remove')
    @patch('update_libphonenumber.subprocess.run')
    @patch('update_libphonenumber.run_command')
    def test_create_git_commit_no_changes(self, mock_run_command, mock_run, mock_remove):
        m_open = mock_open()
        with patch('update_libphonenumber.open', m_open):
            # mock_run is for the `git diff --cached --quiet` call
            # no exception raised means return code is 0 (no changes)
            update_libphonenumber.create_git_commit('/ws', '/telephony', 'latest_commit_hash', 'subject')
            mock_remove.assert_called_once_with('/telephony/temp_commit_msg.txt')
            # The only subprocess.run should be for `git diff --cached --quiet`
            mock_run.assert_called_once()

    @patch('update_libphonenumber.os.remove')
    @patch('update_libphonenumber.subprocess.run')
    @patch('update_libphonenumber.run_command')
    def test_create_git_commit_with_changes(self, mock_run_command, mock_run, mock_remove):
        m_open = mock_open()
        with patch('update_libphonenumber.open', m_open):
            # simulate git diff --cached raising CalledProcessError (changes exist)
            def run_side_effect(cmd, **kwargs):
                if 'diff' in cmd:
                    raise subprocess.CalledProcessError(1, cmd)
                return MagicMock()
            mock_run.side_effect = run_side_effect

            # mock repo upload returning a CL link
            def run_command_side_effect(cmd, **kwargs):
                if cmd[0] == 'repo' and cmd[1] == 'upload':
                    return "some output with https://example-review.example.com/c/platform/packages/modules/Telephony/+/1234567 inside"
                return ""
            mock_run_command.side_effect = run_command_side_effect

            update_libphonenumber.create_git_commit('/ws', '/telephony', 'latest_commit_hash', 'subject')
            mock_remove.assert_called_once_with('/telephony/temp_commit_msg.txt')
            # Check if repo upload was called
            repo_upload_called = any(
                call.args[0][0] == 'repo' and call.args[0][1] == 'upload'
                for call in mock_run_command.call_args_list
            )
            self.assertTrue(repo_upload_called)

if __name__ == '__main__':
    unittest.main()
