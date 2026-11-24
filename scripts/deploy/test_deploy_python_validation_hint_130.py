"""前端热替换边界：不得切换/重启后端，进程变化必须拒绝成功。"""
import unittest
from unittest.mock import patch
import deploy_python_validation_hint_130 as deploy

class HotSwapTest(unittest.TestCase):
    def test_switch_only_updates_nginx(self):
        with patch.object(deploy.core, 'remote_python') as run_python, patch.object(deploy.core, 'sudo_bash') as run_shell:
            deploy.switch(None, 'hidden')
        source = run_python.call_args.args[2]
        compile(source, '<remote>', 'exec')
        self.assertIn(deploy.core.SITE_PATH, source)
        command = run_shell.call_args.args[2]
        self.assertIn('systemctl reload nginx', command)
        self.assertNotIn('restart', command)
        self.assertNotIn(deploy.core.UNIT_PATH, source)

    def test_stage_never_uploads_jar(self):
        with patch.object(deploy.core, 'sudo_bash'), patch.object(deploy.core, 'upload_file') as upload:
            deploy.stage(None, 'hidden', {'frontend': {'indexSha256': 'a'*64}})
        self.assertEqual([call.args[1].name for call in upload.call_args_list], ['frontend.tar.gz','manifest.json',deploy.core.SQL_NAME])

    def test_health_requires_same_backend_pid(self):
        target = {'indexSha256': 'abc'}
        state = {**target,'MainPID':'123','NRestarts':'0','ActiveState':'active','SubState':'running'}
        with patch.object(deploy.core,'current_release',return_value=state), patch.object(deploy.core,'remote130') as remote:
            remote.run.return_value = (0,'abc','')
            self.assertEqual(deploy.wait_healthy(None,target,'123'),state)
            with patch.object(deploy.time,'monotonic',side_effect=[0,1,50]), patch.object(deploy.time,'sleep'):
                with self.assertRaises(deploy.core.DeployError):
                    deploy.wait_healthy(None,target,'456')

if __name__=='__main__':
    unittest.main()
