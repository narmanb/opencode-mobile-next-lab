"""B-LAB-001..004. Exercise the actual embedded helper without a login or paid calls."""
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest


class Guard(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.home = Path(folder.name)
        self.cli = self.home / 'codex'
        self.cli.write_text("""#!/usr/bin/env python3
import json,sys
if '--version' in sys.argv:
    print('codex-cli 0.177.4')
    sys.exit()
for line in sys.stdin:
    m=json.loads(line)
    print(json.dumps({'id':m['id'],'result':{'thread':{'id':'abc'},'config':m['params'].get('config')}}))
    for minutes in (300,10080):
        print(json.dumps({'method':'account/rateLimits/updated','params':{'rateLimits':{'primary':{'windowDurationMins':minutes,'usedPercent':30,'resetsAt':12345},'planType':'PRIVATE'}}}))
    for n in (12,17,17):
        print(json.dumps({'method':'thread/tokenUsage/updated','params':{'threadId':'abc','tokenUsage':{'total':{'inputTokens':n,'cachedInputTokens':5},'last':{'totalTokens':8},'modelContextWindow':64000}}}))
""")
        self.cli.chmod(0o700)

    def start(self, profile='Balanced', config=None, cwd='PRIVATE'):
        (self.home / '.lab-v1').write_text(profile)
        file = next((Path(__file__).resolve().parents[2] / 'engine/agents').rglob('PhoneHelperConfig.kt'))
        guard = file.read_text().split('GUARD: String = """')[1].split('"""')[0]
        request = {'method':'thread/start','id':1,'params':{'config':config,'cwd':cwd}}
        out = subprocess.check_output([sys.executable,'-c',guard,str(self.cli),'app-server'],
                                      input=json.dumps(request)+'\n',text=True,env={'HOME':str(self.home)})
        return json.loads(out.splitlines()[0])['result']['config']

    def test_B_LAB_001_profile(self):
        self.assertEqual(self.start(),dict(model_auto_compact_token_limit=128000,model_reasoning_effort='medium'))

    def test_B_LAB_002_explicit_settings_win(self):
        self.assertEqual(self.start('Economy',{'model_reasoning_effort':'high'}),
                         dict(model_auto_compact_token_limit=64000,model_reasoning_effort='high'))

    def test_B_LAB_008_project_over_home(self):
        rules="Balanced\napp Custom 64000 medium"
        self.assertEqual(self.start(rules,cwd="/root/projects/app")['model_auto_compact_token_limit'],64000)
        self.assertEqual(self.start(rules,cwd="/root/projects/app2")['model_auto_compact_token_limit'],128000)

    def test_B_LAB_003_restore_and_unknown(self):
        for profile in ('Original','invalid','Custom 0 low'):
            self.assertIsNone(self.start(profile))
        self.cli.write_text(self.cli.read_text().replace('0.177.4','9.9.9'))
        self.assertIsNone(self.start())

    def test_B_LAB_010_sparse_windows(self):
        self.start()
        for minutes in (300,10080):
            raw=(self.home / ('.lab-window-'+str(minutes))).read_text()
            self.assertNotIn('PRIVATE',raw)
            self.assertEqual(json.loads(raw)['remaining'],70)

    def test_B_LAB_004_snapshots(self):
        self.start()
        raw = next(self.home.glob('.lab-session-*')).read_text()
        self.assertNotIn('PRIVATE',raw)
        row = json.loads(raw)
        self.assertEqual((row['inputTokens'],row['cachedInputTokens'],row['context']), (17,5,8))


if __name__ == '__main__':
    unittest.main()
