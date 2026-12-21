"""Start a fresh local thread with the pinned CLI. No turn, prompt or account required."""
import json
from pathlib import Path
import subprocess
import sys
import tempfile

source = next((Path(__file__).resolve().parents[2] / 'engine/agents').rglob('PhoneHelperConfig.kt'))
guard = source.read_text().split('GUARD: String = """')[1].split('"""')[0]
cli = str(Path(sys.argv[1]).resolve())
with tempfile.TemporaryDirectory() as home:
    Path(home,"codex").mkdir()
    settings = Path(home) / '.lab-v1'
    p = subprocess.Popen([sys.executable, '-c', guard, cli, 'app-server'],
                         cwd=home, env={'HOME':home,'CODEX_HOME':home+'/codex','PATH':'/usr/bin:/bin'},
                         text=True, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
    def rpc(i, method, params):
        p.stdin.write(json.dumps(dict(id=i,method=method,params=params))+'\n')
        p.stdin.flush()
        for line in p.stdout:
            msg=json.loads(line)
            if msg.get('id') == i:
                assert 'result' in msg, (method, msg.get('error',{}).get('code'))
                return msg['result']
        raise RuntimeError("CLI closed")
    try:
        rpc(1,'initialize',dict(clientInfo=dict(name='lab',version='1')))
        for i,(profile,effort) in enumerate([('Balanced','medium'),('Economy','low'),('Performance','high'),('Custom 90000 medium','medium')],2):
            settings.write_text(profile)
            result=rpc(i,'thread/start',dict(cwd=home,ephemeral=True,model='gpt-5.4'))
            print(profile, result.get('reasoningEffort'))
            assert result.get('reasoningEffort') == effort
    finally:
        p.stdin.close()
        p.wait(timeout=10)
