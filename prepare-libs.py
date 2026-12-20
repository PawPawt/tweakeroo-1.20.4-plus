"""Collect the exact development dependencies from a local 1.20.4 Fabric mods folder."""
import hashlib,pathlib,sys,zipfile
Path=pathlib.Path
if len(sys.argv)!=2:
    raise SystemExit("Usage: python prepare-libs.py <path-to-1.20.4-mods>")
source=Path(sys.argv[1])
libs=Path(__file__).resolve().parent/'libs'
libs.mkdir(exist_ok=True)
files={}
for key in ['malilib-fabric-1.20.4-0.18.3.jar','modmenu-9.2.0.jar']:
    inp,=source.glob('*'+key)
    files[key]=inp.read_bytes()
api,=source.glob('*fabric-api-0.97.3+1.20.4.jar')
with zipfile.ZipFile(api) as z:
    for mod in ['fabric-api-base','fabric-command-api-v2','fabric-lifecycle-events-v1','fabric-networking-api-v1']:
        name=mod+'-0.97.3.jar'
        files[name]=z.read('META-INF/jars/'+name)
for name,content in files.items():
    target=libs/name
    if target.exists() and target.read_bytes()!=content:
        raise SystemExit("Existing library differs: "+str(target))
    if not target.exists():
        target.write_bytes(content)
    print(hashlib.sha256(content).hexdigest(), name)
