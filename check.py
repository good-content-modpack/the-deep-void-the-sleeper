#!/usr/bin/env python3
"""Disposable two-client check. Only stages fresh directories inside run/, never a supplied world."""
import hashlib
import os
from pathlib import Path
import re
import shutil
import signal
import socket
import subprocess
import tempfile
import time
import uuid

root = Path(__file__).resolve().parent
cache = Path.home()/'.cache/bc'
forge = '1.20.1-47.4.29'
mods = Path(os.getenv('BC_CUSTOM_MOD_JAR_DIR',root.parents[1]/'good-content-modpack/mods'))
libs = Path(os.getenv('FORGE_LIBRARIES',root.parents[1]/'good-content-hydrology/build/hydro-cache/good-content-server/libraries')).resolve()
launcher = os.getenv('PORTABLEMC') or shutil.which('portablemc') or next((Path.home()/'.cache/pipx').glob('*/bin/portablemc'))
assert (libs/f'net/minecraftforge/forge/{forge}/unix_args.txt').is_file()
(root/'run').mkdir(exist_ok=True)
work = Path(tempfile.mkdtemp(prefix='check-',dir=root/'run'))
print(work,flush=True)
with socket.socket() as sock:
    sock.bind(('127.0.0.1',0))
    port=str(sock.getsockname()[1])
(work/'libraries').symlink_to(libs,target_is_directory=True)
(work/'mods').mkdir()
for base,names in [(root/'build/libs',['the-deep-void-the-sleeper-0.1.0','the-deep-void-the-sleeper-0.1.0-fixture-only']),
                   (mods,['deaths-door-injuries-and-treatment-1.0.0','scout-your-spawn-1.0.0','hud-notification-library-1.0.1']),
                   (cache/'packwiz-downloads/mods',['the_deep_void-1.99.6-forge-1.20.1','geckolib-forge-1.20.1-4.8.6','curios-forge-5.14.1+1.20.1','kotlinforforge-4.13.0-all','pneumaticcraft-repressurized-6.0.23+mc1.20.1'])]:
    for name in names: shutil.copyfile(base/(name+'.jar'),work/'mods'/(name+'.jar'))
(work/'eula.txt').write_text('eula=true\n')
(work/'server.properties').write_text('''server-ip=127.0.0.1
server-port='''+port+'''
online-mode=false
level-name=sleeper-check
level-type=minecraft:flat
generator-settings={"layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:stone","height":62},{"block":"minecraft:grass_block","height":1}],"biome":"minecraft:plains"}
level-seed=245
difficulty=peaceful
spawn-protection=0
view-distance=8
simulation-distance=4
allow-flight=true
max-players=2
''')
(work/'defaultconfigs').mkdir()
trailer = os.getenv('SLEEPER_TRAILER') == '1'
config = work/'defaultconfigs/the_sleeper-server.toml'
if trailer:
    shutil.copyfile(mods.parent/'defaultconfigs'/config.name, config)
else:
    config.write_text('enabled = true\n')
(work/'config').mkdir()
(work/'config/Deep Void Config.toml').write_text('[Misc]\nGiveWikiBook = false\n')
processes=[]

def start(args,cwd,log):
    env=dict(os.environ,LIBGL_ALWAYS_SOFTWARE='1',ALSOFT_DRIVERS='null',MESA_GL_VERSION_OVERRIDE='4.6',MESA_GLSL_VERSION_OVERRIDE='460')
    with (work/log).open('w') as out:
        p=subprocess.Popen(args,cwd=cwd,env=env,stdin=subprocess.PIPE,stdout=out,stderr=subprocess.STDOUT,start_new_session=True,text=True)
    processes.append(p)
    return p

def wait(log,pattern,seconds):
    until=time.monotonic()+seconds
    while time.monotonic()<until:
        text=(work/log).read_text(errors='replace')
        if 'CHECK FAILED' in text or any(p.poll() is not None for p in processes): raise RuntimeError('process failed; see '+str(work))
        match=re.search(pattern,text)
        if match: return match
        time.sleep(.5)
    raise RuntimeError('timeout: '+pattern)

def connect(name,repeat=False):
    folder=work/name
    if not repeat:
        folder.mkdir()
        (folder/'mods').symlink_to('../mods',target_is_directory=True)
        (folder/'options.txt').write_text('onboardingAccessibility:false\nskipMultiplayerWarning:true\nrenderDistance:10\nguiScale:2\nenableVsync:false\nmaxFps:35\ngraphicsMode:0\npauseOnLostFocus:false\ntutorialStep:none\n')
    uid=uuid.UUID(bytes=hashlib.md5(('OfflinePlayer:'+name).encode()).digest(),version=3).hex
    start(['xvfb-run','-a','-s','-screen 0 1100x700x24',launcher,'--main-dir',cache/'client-launcher','--work-dir',folder,'--timeout','15','start','--jvm',shutil.which('java'),'--jvm-args=-Xmx3G -Dsleeper.test=true','--resolution','960x540','-u',name,'-i',uid,'-s','127.0.0.1','-p',port,'forge:'+forge],folder,('again-' if repeat else '')+name+'.log')

def send(server,cmd):
    server.stdin.write(cmd+'\n');server.stdin.flush()

def stop():
    if processes and processes[0].poll() is None:
        try:
            send(processes[0],'stop');processes[0].wait(50)
        except (BrokenPipeError,subprocess.TimeoutExpired): pass
    for p in processes:
        if p.poll() is None:
            os.killpg(p.pid,signal.SIGTERM)
            try: p.wait(10)
            except subprocess.TimeoutExpired: os.killpg(p.pid,signal.SIGKILL);p.wait()
    processes.clear()

def boot(repeat):
    log='restart.log' if repeat else 'server.log'
    server=start(['java','-Xmx3G','-Dsleeper.test='+str(not repeat).lower(),'-Dsleeper.trailer='+str(trailer).lower(),f'@libraries/net/minecraftforge/forge/{forge}/unix_args.txt','nogui'],work,log)
    wait(log,r'Done \(',100)
    return server

try:
    server=boot(False)
    connect('Snack'); time.sleep(1); connect('Witness')
    wait('server.log','CHECK entered',100)
    wait('server.log','CHECK PASSED',220)
    for name in ['Snack','Witness']:
        wait(name+'.log',r'CHECK FRAME FEED-115 .*watch='+str(name=='Snack').lower(),5)
    send(server,'data get entity Witness Pos')
    wait('server.log','Witness has the following entity data:',5)
    stop()
    # Verify the kill switch and restoration with the gameplay JAR still installed.
    (work/'sleeper-check/serverconfig/the_sleeper-server.toml').write_text('enabled = false\n')
    server=boot(True)
    connect('Witness',True)
    wait('restart.log','Witness joined the game',90)
    time.sleep(4)
    send(server,'data get entity Witness Pos')
    xyz=wait('restart.log',r'Witness has the following entity data: \[([^\]]+)\]',10)[1]
    y=int(re.search(r'CHECK entered Deep Void at y=(\d+)',(work/'server.log').read_text())[1])
    assert [float(x.strip().rstrip('d')) for x in xyz.split(',')]==[22.5,y,-24.5],xyz
    send(server,'execute as Witness unless data entity @s RootVehicle run say NO_GRIP')
    wait('restart.log',r'\[Witness\] NO_GRIP',8)
    assert 'Sleeper dormant' not in (work/'restart.log').read_text()
    print('PASS: two clients, excavation incl. PneumaticCraft, Death’s Door, spectator, restart recovery and disabled switch',flush=True)
finally:
    stop()
