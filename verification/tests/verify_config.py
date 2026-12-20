from pathlib import Path
import json,csv,sys,hashlib
root=Path(__file__).resolve().parent
initial=Path(sys.argv[1]) if len(sys.argv)>1 else root/'personal/tweakeroo.json'
run=Path(sys.argv[2]) if len(sys.argv)>2 else Path((root/'smoke/latest.txt').read_text(encoding='utf8').strip())
items=json.loads(initial.read_text('utf-8-sig'))
maps={'carpetAccuratePlacementProtocol':'accuratePlacementProtocol','toggleCarpetAccuratePlacementProtocol':'toggleAccuratePlacementProtocol'}
records=[]
for tag in ['live.json','initial.json','config/tweakeroo.json']:
 data=json.loads((run/tag).read_text('utf-8-sig'))
 for group,opts in items.items():
  if not isinstance(opts,dict):continue
  for key,val in opts.items():
   k=maps.get(key,key)
   curr=data[group].get(k)
   typ='同名'
   if tag=='live.json' and isinstance(val,dict) and 'enabled' in val and isinstance(curr,bool) and group.endswith('Toggles'):
    curr={'enabled':curr,'hotkey':data[group.replace('Toggles','Hotkeys')][k]}
   if key!=k:typ='改名'
   if isinstance(val,bool) and isinstance(curr,dict) and 'enabled' in curr:
    typ='布尔值升级';curr=curr['enabled']
   if isinstance(curr,dict) and isinstance(val,dict) and 'keys' in val and 'keys' in curr and curr.get('keys')==val.get('keys') and curr.get("settings",{})==val.get("settings",{}):
    curr=val
   ok=val==curr
   records.append([tag,group,key,k,typ,'一致' if ok else '不同'])
   if not ok:print(tag,group,key,'DIFF',repr(val)[:60],repr(curr)[:60])
 if 'carpetAccuratePlacementProtocol' in items['Generic'] and 'accuratePlacementProtocolMode' not in items['Generic']:
  assert data['Generic']['accuratePlacementProtocolMode']=='v2'
n=sum(r[-1]=='一致' for r in records)
with (run/'config-check.csv').open('w',encoding='utf-8-sig',newline='') as f:
 w=csv.writer(f);w.writerow(['节点','设置组','原键','实际生效键','迁移类型','结果']);w.writerows(records)
backup=list((run/'config').glob('tweakeroo.json.before-*.bak'))
if '--restart' in sys.argv:
 assert not backup, 'unexpected second backup'
 before=json.loads((Path((root/'pass-mix.txt').read_text(encoding='utf-8-sig').strip())/'config/tweakeroo.json').read_text('utf8'))
 assert before==data,'restart changed the JSON'
 print('Restart JSON identical; no extra backup')
elif not items.get('_tweakerooPortFormat'):
 assert len(backup)==1 and backup[0].read_bytes()==initial.read_bytes(),'backup mismatch'
 print('Backup byte-for-byte OK')
print(n,'/',len(records), 'across live, first save, reload and exit')
assert n==len(records)
