from pathlib import Path
from datetime import datetime
import os,sys,subprocess as sp,zipfile as zf,json,hashlib,time,shutil,re,argparse,msvcrt
ROOT=Path(__file__).resolve().parent
def read(p):return json.loads(p.read_text('utf-8-sig'))
def sha(p,algo='sha1'):return hashlib.new(algo,p.read_bytes()).hexdigest()
def put(p,s):p.write_text(s,encoding='utf8')
def run(a,**kwargs):
    ret=sp.run([str(v) for v in a],creationflags=sp.CREATE_NO_WINDOW,**kwargs)
    if ret.returncode:raise RuntimeError(f'{a[0]} error: {ret.returncode}')
def main():
    ap=argparse.ArgumentParser()
    ap.add_argument('jar',type=Path,nargs='?',default=Path.home()/'Downloads'/'tweakeroo-fabric-1.20.4-0.19.4.jar')
    ap.add_argument('--mc',type=Path,default=Path(os.environ['APPDATA'])/'.minecraft')
    ap.add_argument('--instance',default='1.20.4-Fabric')
    ap.add_argument('--jdk',type=Path,default=Path(os.environ['APPDATA'])/'.minecraft/runtime/java-runtime-delta')
    ap.add_argument('--extra',type=Path,action='append',default=[])
    ap.add_argument('--malilib',type=Path,default=None)
    ap.add_argument('--world',action='store_true')
    ap.add_argument('--menu',action='store_true')
    ap.add_argument('--config',type=Path)
    ap.add_argument('--timeout',type=int,default=190)
    ap.add_argument('--label',default='run')
    opt=ap.parse_args()
    if not re.fullmatch(r'[A-Za-z0-9_-]+',opt.label):raise ValueError('--label')
    handle=open(ROOT/'active.lock','a+b')
    handle.seek(0); msvcrt.locking(handle.fileno(),msvcrt.LK_NBLCK,1)
    p=opt.mc.resolve(); v=p/'versions'/opt.instance
    version=next(v.glob('*.json'))
    meta=read(version)
    versionjar=version.with_suffix('.jar')
    assert sha(versionjar)==meta['downloads']['client']['sha1']
    assert meta['mainClass']=='net.fabricmc.loader.impl.launch.knot.KnotClient'
    assert meta['clientVersion']=='1.20.4'
    stamp=datetime.now().strftime('%Y%m%d_%H%M%S_%f')
    label=opt.label+'_'+stamp
    out=ROOT/'runs'/label
    print('RUN',out,flush=True)
    dst=out/'mods'
    for q in [out,dst,out/'natives',out/'config',out/'classes']:q.mkdir(parents=True,exist_ok=False)
    put(ROOT/'latest.txt',str(out))
    bin=opt.jdk.resolve()/'bin'
    java=bin/'java.exe';javac=bin/'javac.exe'
    cp=[];deps={};models=[]
    for item in meta['libraries']:
        g,a,ver,*r=item['name'].split(':')
        if r and r[0].startswith('natives-') and r[0]!='natives-windows':continue
        if 'linux-' in item['name'] or 'java-objc-bridge' in item['name']:continue
        rules=item.get('rules',[])
        if rules and not any(r.get('action')=='allow' and r.get('os',{}).get('name','windows')=='windows' for r in rules):continue
        jar=p/'libraries'/g.replace('.','/')/a/ver/('-'.join([a,ver]+r)+'.jar')
        assert jar.is_file(),jar
        key=g+':'+a+':'+str(r)
        if key in deps:continue
        sha1=item.get('downloads',{}).get('artifact',{}).get('sha1') or item.get('sha1')
        if sha1:assert sha(jar)==sha1,jar
        cp.append(jar);deps[key]=ver
        if r and r[0]=='natives-windows':
            with zf.ZipFile(jar) as z:
                for f in z.namelist():
                    if f.lower().endswith('.dll'):(out/'natives'/Path(f).name).write_bytes(z.read(f))
    cp.append(versionjar)
    assets=p/'assets'; idx=meta['assetIndex']['id']
    assert sha(assets/'indexes'/(idx+'.json'))==meta['assetIndex']['sha1']
    inter=next((v/'.fabric/remappedJars').glob('minecraft-1.20.4-*/client-intermediary.jar'))
    target=opt.jar.resolve()
    old=v/'mods'
    mods=[target,opt.malilib or old/'malilib-fabric-1.20.4-0.18.3.jar',old/'fabric-api-0.97.3+1.20.4.jar']
    if opt.menu:mods.append(next(old.glob('*modmenu-9.2.0.jar')))
    mods.extend(opt.extra)
    for path in mods:
        with zf.ZipFile(path) as z:info=json.loads(z.read('fabric.mod.json'))
        if path==target:assert info['id']=='tweakeroo'
        models.append({'id':info['id'],'version':info['version'],'sha256':sha(path,'sha256'),'file':path.name})
        shutil.copy2(path,dst/path.name)
    put(out/'mods.json',json.dumps(models,ensure_ascii=False,indent=2))
    if opt.config:shutil.copy2(opt.config,out/'config/tweakeroo.json')
    put(out/'options.txt','version:3700\nlang:en_us\nmaxFps:30\nrenderDistance:3\nsimulationDistance:5\nfullscreen:false\nshowAutosaveIndicator:false\nonboardAccessibility:false\nsoundCategory_master:0.0\n')
    cpc=';'.join(str(n) for n in [inter]+cp[:-1])
    probes=[ROOT/f for f in ['Targets.java','Probe.java','Invisible.java','Tick.java','WorldTest.java','NoGrab.java']]
    run([javac,'-J-Dfile.encoding=UTF-8','-encoding','UTF-8','--release','17','-proc:none','-cp',cpc,'-d',out/'classes',*probes],cwd=out)
    with zf.ZipFile(target) as z:
        ms=[]
        for file in json.loads(z.read('fabric.mod.json'))['mixins']:
            if type(file)==dict:file=file['config']
            mix=json.loads(z.read(file))
            for kind in ('client','mixins'):
                for cl in mix.get(kind,[]):ms.append(mix['package']+'.'+cl)
        put(out/'mixins.txt',''.join(m+'\n' for m in ms))
    run([java,'-cp',str(out/'classes')+';'+cpc,'Targets',target,out/'mixins.txt',out/'targets.txt'],cwd=out)
    with zf.ZipFile(dst/'zz-test-probe.jar','w') as z:
        z.writestr('fabric.mod.json',json.dumps({'schemaVersion':1,'id':'twtestprobe','version':'1.0.0','name':'Tweakeroo isolated test harness','environment':'client','mixins':['probe.mixins.json'],'depends':{'minecraft':'1.20.4','tweakeroo':'*'}}))
        z.writestr('probe.mixins.json',json.dumps({'required':True,'minVersion':'0.8','package':'twprobe.mixin','compatibilityLevel':'JAVA_17','client':['Invisible','Tick','NoGrab']}))
        for q in (out/'classes/twprobe').rglob('*.class'):z.write(q,q.relative_to(out/'classes').as_posix())
    natives=str(out/'natives')
    args=[java,'-Djdk.net.unixdomain.tmpdir=C:/not-a-real-path-csa/socket','-Dtwprobe.world='+str(opt.world).lower(),'-Xms256m','-Xmx1900m','-XX:ActiveProcessorCount=3','-Dfile.encoding=UTF-8','-Djava.library.path='+natives,'-Djna.tmpdir='+natives,'-Dorg.lwjgl.system.SharedLibraryExtractPath='+natives,'-Dio.netty.native.workdir='+natives,'-Dfabric.log.disableAnsi=true','-Dfabric.skipMcProvider=false','-Dfabric.disableModShuffle=true','-Dfabric.debug.disableErrorGui=true','-Djava.net.useSystemProxies=false','-Dhttp.proxyHost=127.0.0.1','-Dhttp.proxyPort=1','-Dhttps.proxyHost=127.0.0.1','-Dhttps.proxyPort=1','-cp',';'.join(str(n) for n in cp),meta['mainClass'],'--demo','--disableMultiplayer','--username','DemoPlayer','--version','1.20.4','--gameDir',out,'--assetsDir',assets,'--assetIndex',idx,'--accessToken','0','--uuid','00000000000000000000000000000000','--userType','legacy','--versionType','release','--width','960','--height','540']
    log=out/'console.log'
    with log.open('wb') as fp:
        proc=sp.Popen(list(map(str,args)),cwd=out,stdout=fp,stderr=sp.STDOUT,creationflags=sp.CREATE_NO_WINDOW|sp.BELOW_NORMAL_PRIORITY_CLASS)
        try:ret=proc.wait(timeout=opt.timeout)
        except sp.TimeoutExpired:
            proc.terminate();proc.wait(timeout=20);ret=-900
    txt=log.read_text('utf-8',errors='replace')
    lines=[line for line in txt.splitlines() if 'TWPROBE ' in line or 'Stopping!' in line]
    ok=ret==0 and 'TWPROBE PASS failures=0' in txt and 'Stopping!' in txt
    report={'success':ok,'exit':ret,'jar':models,'probe':lines}
    put(out/'result.json',json.dumps(report,indent=2,ensure_ascii=False))
    for line in lines:print(line[:128])
    if not ok:print('FAILED',ret,'see',log);print(txt[-2800:]);return 1
    print('OK',out);return 0
if __name__=='__main__':sys.exit(main())
