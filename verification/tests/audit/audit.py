#!/usr/bin/env python3
"""Offline Tweakeroo feature / Mixin inventory, no Java or third-party modules required."""
import argparse, collections, csv, hashlib, io, json, re, struct, sys, zipfile
from pathlib import Path
BASE='fi/dy/masa/tweakeroo/'
GROUPS={
 'FeatureToggle': ('功能开关','feature_toggle'),
 'Hotkeys': ('独立快捷键','hotkey'),
 'Configs$Generic': ('通用设置','generic'),
 'Configs$Disable': ('禁用项','disable'),
 'Configs$Fixes': ('修复项','fixes'),
 'Configs$Lists': ('列表','lists'),
 'Configs$Internal': ('内部设置','internal'),
}
CONFIGS={BASE+'config/'+name:name for name in GROUPS}
OLD='tweakeroo-fabric-1.20.4-0.19.4.jar'
NEW='tweakeroo-fabric-1.21.4-0.23.6.jar'
EXPECTED={
 OLD:'ea9fc47c73ee448e223d748ed49c3204ede478ed44cef4b40dd55944b00336d9',
 NEW:'59319baaedee64b19f341a42393b73d319f2b8297e2009f200a8d2f016c51a87'}
class Buffer:
 def __init__(self,b): self.b=io.BytesIO(b)
 def get(self,n):
  d=self.b.read(n)
  if len(d)!=n:raise ValueError('truncated class')
  return d
 def num(self,n):return int.from_bytes(self.get(n),'big')
 def one(self):return self.num(1)
 def two(self):return self.num(2)
 def many(self,fn):return [fn() for _ in range(self.two())]
def instructions(code):
 # JVM opcode operand lengths, including variable-length switch and wide encodings.
 p=0
 while p<len(code):
  op=code[p];q=p+1
  if op in (0xaa,0xab):
   q=(q+3)&~3
   if op==0xaa:
    lo,hi=struct.unpack_from('>ii',code,q+4);q+=12+4*(hi-lo+1)
   else:q+=8+8*struct.unpack_from('>i',code,q+4)[0]
  elif op==0xc4:q+=5 if code[q]==0x84 else 3
  elif op in (0x10,0x12,0xa9,0xbc) or 0x15<=op<=0x19 or 0x36<=op<=0x3a:q+=1
  elif op in (0x11,0x13,0x14,0x84,0xbb,0xbd,0xc0,0xc1,0xc6,0xc7) or 0x99<=op<=0xa8 or 0xb2<=op<=0xb8:q+=2
  elif op==0xc5:q+=3
  elif op in (0xb9,0xba,0xc8,0xc9):q+=4
  if q<=p or q>len(code):raise ValueError('bad opcode length')
  yield op,int.from_bytes(code[p+1:q],'big') if q-p<=3 else 0
  p=q
class Class:
 def __init__(self,data):
  buf=Buffer(data);assert buf.get(4)==b'\xca\xfe\xba\xbe';buf.two();self.major=buf.two()
  n=buf.two();cp=[None];self.cp=cp
  while len(cp)<n:
   tag=buf.one()
   if tag==1: val=buf.get(buf.two()).decode('utf8','replace')
   elif tag in (3,4):val=buf.num(4)
   elif tag in (5,6): val=buf.num(8)
   elif tag in (7,8,16,19,20):val=buf.two()
   elif tag in (9,10,11,12,17,18):val=(buf.two(),buf.two())
   elif tag==15:val=(buf.one(),buf.two())
   else: raise ValueError('bad constant pool tag '+str(tag))
   cp.append((tag,val))
   if tag in (5,6):cp.append(None)
  def attrs():
   return buf.many(lambda:(self.text(buf.two()),buf.get(buf.num(4))))
  def member():
   flags=buf.two();name=self.text(buf.two());desc=self.text(buf.two());at=attrs()
   return flags,name,desc,at
  self.flags=buf.two();self.name=self.text(buf.two());parent=buf.two();self.parents=([self.text(parent)] if parent else [])+[self.text(i) for i in buf.many(buf.two)]
  self.fields=buf.many(member);self.methods=buf.many(member);self.attrs=attrs()
  self.an=self.annotations(self.attrs)
  self.static_reads=collections.defaultdict(set);self.calls=collections.defaultdict(set)
  self.strings={self.text(i) for i,c in enumerate(cp) if c and c[0]==8}
  self.init_strings={}
  for _,m,d,attrs in self.methods:
   for key,raw in attrs:
    if key!='Code':continue
    a=Buffer(raw);a.get(4);code=a.get(a.num(4));strings=[]
    for op,idx in instructions(code):
     if op in (0x12,0x13) and cp[idx][0]==8:strings.append(self.text(idx))
     if op in (0xb2,0xb3,0xb6,0xb7,0xb8):
      owner,nt=cp[idx][1];name,desc=cp[nt][1];owner=self.text(owner);name=self.text(name)
      if op==0xb2 and owner in CONFIGS:self.static_reads[(CONFIGS[owner],name)].add(m)
      if op==0xb3 and owner==self.name and m=='<clinit>':self.init_strings[name]=strings;strings=[]
      if op in (0xb6,0xb7,0xb8):self.calls[m].add(owner+'.'+name)
 def text(self,i):
  t,v=self.cp[i]
  return self.text(v) if t in (7,8,16,19,20) else str(v)
 def annotations(self,attrs):
  result=[]
  for key,val in attrs:
   if key not in ('RuntimeVisibleAnnotations','RuntimeInvisibleAnnotations'):continue
   a=Buffer(val)
   def item():
    tag=chr(a.one())
    if tag=='@':return nested()
    if tag=='[':return a.many(item)
    if tag=='e':return (self.text(a.two()),self.text(a.two()))
    return self.text(a.two())
   def nested():
    k=self.text(a.two()).strip(';').rsplit('/',1)[-1]
    return k,dict(a.many(lambda:(self.text(a.two()),item())))
   result.extend(a.many(nested))
  return result
def norm(s):return re.sub('[^a-z0-9]','',s.lower())
def typename(s):return s.rstrip(';').split('/')[-1]
def jsonread(z,key):return json.loads(z.read(key).decode('utf-8-sig'))
def aslist(x):return x if isinstance(x,list) else [x]
def neat(s):return s.removeprefix(BASE).replace('/','.')
class Jar:
 def __init__(self,path):
  self.path=Path(path);self.sha=hashlib.sha256(self.path.read_bytes()).hexdigest()
  with zipfile.ZipFile(path) as z:
   if z.testzip() is not None:raise ValueError('invalid jar CRC')
   self.meta=jsonread(z,'fabric.mod.json')
   self.assets={lang:jsonread(z,'assets/tweakeroo/lang/'+lang+'.json') if 'assets/tweakeroo/lang/'+lang+'.json' in z.namelist() else {} for lang in ('en_us','zh_cn')}
   self.classes={}
   for p in z.namelist():
    if p.startswith(BASE) and p.endswith('.class'):
     cls=Class(z.read(p));self.classes[cls.name]=cls
   self.mixins={};self.hooks={};self.refmaps={}
   for m in self.meta.get('mixins',[]):
    cfg=jsonread(z,m if isinstance(m,str) else m['config'])
    refname=cfg.get('refmap')
    if refname and refname in z.namelist():self.refmaps.update(jsonread(z,refname).get('mappings',{}))
    for side in ('client','mixins','server'):
     for t in cfg.get(side,[]):
      name=(cfg['package']+'.'+t).replace('.','/'); c=self.classes.get(name)
      if not c:raise ValueError('missing registered mixin '+name)
      ma=dict(c.an).get('Mixin',{});targets=[i.removeprefix('L').rstrip(';') for i in aslist(ma.get('value',[]))]+aslist(ma.get('targets',[]))
      self.mixins[name]={'targets':targets,'side':side,'simple':t.split('.')[-1]}
      for flags,meth,desc,attrs in c.methods:
       for hk,options in c.annotations(attrs):
        if hk in ('Inject','Redirect','Overwrite','ModifyArg','ModifyArgs','ModifyVariable','ModifyConstant','Accessor','Invoker','WrapOperation','WrapMethod','ModifyExpressionValue','ModifyReturnValue','WrapWithCondition'):
         htarget=aslist(options.get('method',options.get('value',meth)))
         self.hooks[(name,meth,desc,hk)]={'targets':targets,'annot':options,'target_methods':htarget}
  self.config={};self.readers=collections.defaultdict(set);self.registered=collections.defaultdict(set)
  for name,c in self.classes.items():
   for k,methods in c.static_reads.items():
    for meth in methods:
     if name in CONFIGS and meth=='<clinit>':self.registered[k].add(neat(name))
     else:self.readers[k].add(neat(name)+'.'+meth)
   if name not in CONFIGS:continue
   kind=CONFIGS[name]
   for flags,f,desc,_ in c.fields:
    if not(flags&0x0008) or not(flags&0x0001) or not desc.startswith('L'):continue
    if not desc.startswith(('Lfi/dy/masa/malilib/','Lfi/dy/masa/tweakeroo/config/')):continue
    key=(kind,f);st=c.init_strings.get(f,[])
    if kind=='FeatureToggle' and f in st:st=st[st.index(f)+1:]
    self.config[key]={'type':typename(desc),'strings':st,'field':f,'class':kind}
  self.bind_language()
 def bind_language(self):
  for (kind,field),info in self.config.items():
   group=GROUPS[kind][1];langs=self.assets['en_us'];zh=self.assets['zh_cn']
   names=[k for k in langs if k.startswith('tweakeroo.config.'+group+'.name.')]
   strings=info['strings']
   key=next((q for q in names if q.rsplit('.',1)[-1] in strings),None)
   if key is None:key=next((q for q in names if norm(q.rsplit('.',1)[-1])==norm(field)),None)
   info['lang']=key or '';info['zh']=zh.get(key,'');info['id']=strings[0] if strings else '';info['binding']=strings[1] if len(strings)>1 and info['type'] in ('FeatureToggle','ConfigBooleanHotkeyed','ConfigHotkey') else None
   info['description']=zh.get(key.replace('.name.','.comment.'),'') if key else ''
if __name__=='__main__' and '--inspect' in sys.argv:
 x,y=[Jar(Path.home()/'Downloads'/n) for n in (OLD,NEW)]
 for z in [x,y]:
  print(z.meta["version"],collections.Counter(k for k,v in z.config),len(z.config),len(z.mixins),len(z.hooks))
  print('targets',len({t for m in z.mixins.values() for t in m['targets']}))
  print('samples',[(k,v['strings'][:3]) for k,v in list(z.config.items())[:2]])
  print('reads',sum(bool(z.readers[k]) for k in z.config))
 for g in GROUPS:
  print(g,'+',sorted(k[1] for k in y.config.keys()-x.config.keys() if k[0]==g),'-',sorted(k[1] for k in x.config.keys()-y.config.keys() if k[0]==g))
 print('unmatched',[(k[1],v['strings'][:2]) for k,v in y.config.items() if not v['lang']])
 print('missing readers',[k[1] for k in y.config if not y.readers[k]])
 sys.exit()

def check_malilib(jar,libpath):
 libbase='fi/dy/masa/malilib/'
 classes={};memberrefs=collections.defaultdict(set)
 libpath=Path(libpath)
 with zipfile.ZipFile(libpath) as z:
  meta=jsonread(z,'fabric.mod.json')
  if meta.get('id')!='malilib':raise ValueError('expected malilib')
  for name in z.namelist():
   if name.startswith(libbase) and name.endswith('.class'):
    c=Class(z.read(name));classes[c.name]=c
 for cn,c in jar.classes.items():
  for idx,it in enumerate(c.cp):
   if not it:continue
   tag,val=it
   if tag==7:
    cls=c.text(idx).lstrip('[').removeprefix('L').rstrip(';')
    if cls.startswith(libbase):memberrefs[(cls,'类型','','')].add(neat(cn))
   if tag not in (9,10,11):continue
   own,pair=val;owner=c.text(own)
   if not owner.startswith(libbase):continue
   n,d=c.cp[pair][1]
   memberrefs[(owner,'字段' if tag==9 else '方法',c.text(n),c.text(d))].add(neat(cn))
 def resolve(owner,kind,name,desc):
  todo=[owner];visited=set();missing_external=False
  while todo:
   cls=todo.pop()
   if cls in visited:continue
   visited.add(cls)
   if cls=="java/lang/Enum" and kind=="方法" and name=="ordinal" and desc=="()I":return "有声明",cls
   if cls not in classes:
    if cls!=owner and not cls.startswith(libbase):missing_external=True
    continue
   c=classes[cls]
   if kind=='类型' or any(n==name and d==desc for _,n,d,_ in (c.fields if kind=='字段' else c.methods)):
    return '有声明',cls
   if name!='<init>':todo.extend(c.parents)
  if owner not in classes:return '缺少类',''
  if missing_external:return '外部父类待查',''
  return '未找到签名',''
 rows=[]
 for (owner,kind,name,desc),refs in sorted(memberrefs.items()):
  status,decl=resolve(owner,kind,name,desc)
  rows.append([status,owner,kind,name,desc,decl,', '.join(sorted(refs))])
 counts=collections.Counter(r[0] for r in rows)
 return {'id':meta.get('id'),'version':meta.get('version'),'sha256':hashlib.sha256(libpath.read_bytes()).hexdigest(),'count':len(rows),'counts':dict(counts),'depends':meta.get('depends',{})},rows

def status(j,k):
 if j is None:return ''
 if k not in j.config:return '未见同名字段'
 if not j.readers[k]:return '仅声明或初始化'
 return '有读取点'
def slot(i):
 if not i:return ''
 if i['binding'] is None:return '—'
 return i['binding'] or '未绑定'
def arr(x):return '; '.join(sorted(x))
def show(x):
 if isinstance(x,str):return x
 return json.dumps(x,ensure_ascii=False,sort_keys=True)
def savecsv(out,name,headers,rows):
 with (out/(name+'.csv')).open('w',encoding='utf-8-sig',newline='') as f:
  w=csv.writer(f);w.writerow(headers)
  for row in rows:
   w.writerow(["'"+x if isinstance(x,str) and x.startswith(('=','+','-','@')) else x for x in row])
def hookid(k):return k[0].split('/')[-1],k[1],k[3]
def mixsimple(z):return {info['simple']:name for name,info in z.mixins.items()}
def mixdata(z,m):
 if not z or not m:return ['','','','']
 t=z.mixins[m];return [neat(m),t['side'],arr(t['targets']),sum(k[0]==m for k in z.hooks)]
def profile(z):
 return {'file':z.path.name,'sha256':z.sha,'version':z.meta['version'],'depends':z.meta.get('depends',{}),'package_classes':len(z.classes),'max_jvm_major':max(c.major for c in z.classes.values()),'config_fields':len(z.config),'categories':dict(collections.Counter(k[0] for k in z.config)),'registered_mixins':len(z.mixins),'mixin_targets':len(set(t for v in z.mixins.values() for t in v['targets'])),'annotated_hooks':len(z.hooks),'hook_types':dict(collections.Counter(k[-1] for k in z.hooks)),'language_keys':{l:len(d) for l,d in z.assets.items()},'read_fields':sum(bool(z.readers[k]) for k in z.config)}
def delta(target,cand):
 same=target.config.keys()&cand.config.keys();missing=target.config.keys()-cand.config.keys()
 diff=lambda typ:[k for k in same if target.config[k][typ]!=cand.config[k][typ]]
 hooknames={hookid(k) for k in cand.hooks}
 return {'same':len(same),'missing':len(missing),'extra':len(cand.config.keys()-target.config.keys()),'matching_type':len(same)-len(diff('type')),'matching_id':len(same)-len(diff('id')),'matching_binding':len(same)-len(diff('binding')),'fields_read':sum(bool(cand.readers[k]) for k in same),'matched_mixin_class_names':len(mixsimple(target).keys()&mixsimple(cand).keys()),'matched_hook_names':sum(hookid(k) in hooknames for k in target.hooks),'en_us_keys':len(target.assets['en_us'].keys()&cand.assets['en_us'].keys()),'zh_cn_keys':len(target.assets['zh_cn'].keys()&cand.assets['zh_cn'].keys()),'missing_fields':sorted('.'.join(k) for k in missing),'type_changes':sorted('.'.join(k) for k in diff('type')),'name_changes':sorted('.'.join(k) for k in diff('id')),'binding_changes':sorted('.'.join(k) for k in diff('binding')),'unread':sorted('.'.join(k) for k in same if not cand.readers[k])}
def run(x,y,c,out,malilib=None):
 out.mkdir(parents=True,exist_ok=True)
 versions=[('1.20.4 原包',x),('1.21.4 目标',y)]+([('1.20.4 候选',c)] if c else [])
 report={name:profile(z) for name,z in versions}
 report['原包对照目标']=delta(y,x)
 if c:report['候选对照目标']=delta(y,c)
 keyset=set().union(*(z.config.keys() for name,z in versions))
 order=lambda k:(list(GROUPS).index(k[0]),k[1])
 rows=[];reads=[]
 headers=['分类','声明类','字段','原版→目标','目标中文名称','目标中文说明','目标语言键']
 for name,z in versions:headers.extend([name+' 状态',name+' 类型',name+' 配置名',name+' 初始按键字串',name+' 读取点数'])
 headers.extend(['目标对照候选','目标读取点','候选读取点'])
 for k in sorted(keyset,key=order):
  v=y.config.get(k,{})
  tag='两版同名' if k in x.config and k in y.config else '目标新增或换名' if k in y.config else '仅旧版' if k in x.config else '候选附加'
  line=[GROUPS[k[0]][0],k[0],k[1],tag,v.get('zh',''),v.get('description',''),v.get('lang','')]
  for name,z in versions:
   value=z.config.get(k,{})
   line.extend([status(z,k),value.get('type',''),value.get('id',''),slot(value),len(z.readers[k])])
   for loc in sorted(z.readers[k]):reads.append([name,GROUPS[k[0]][0],k[0],k[1],loc])
  if not c:result='未提供候选'
  elif k not in y.config:result='不在目标字段内'
  elif k not in c.config:result='未见同名字段'
  else:
   checks=[label+'不同' for prop,label in [('type','类型'),('id','配置名'),('binding','初始按键字串')] if c.config[k][prop]!=v[prop]]
   if not c.readers[k]:checks.append('未见读取点')
   result='、'.join(checks) or '声明匹配，有读取点'
  line.extend([result,arr(y.readers[k]),arr(c.readers[k]) if c else ''])
  rows.append(line)
 savecsv(out,'01-逐项配置',headers,rows)
 savecsv(out,'02-读取位置',['版本','分类','声明类','字段','GETSTATIC 所在类与方法'],reads)
 bymix=[mixsimple(z) for _,z in versions];mixrows=[]
 for name in sorted(set().union(*(m.keys() for m in bymix))):
  vals=[name]
  for (_,z),names in zip(versions,bymix):vals.extend(mixdata(z,names.get(name)))
  mixrows.append(vals)
 savecsv(out,'03-Mixin注册',['Mixin 短类名']+[v+' '+lab for v,_ in versions for lab in ['注册类','环境','声明目标','挂钩注解数量']],mixrows)
 hooks=[]
 lookups=[collections.defaultdict(list) for _ in versions]
 for lookup,(_,z) in zip(lookups,versions):
  for key,val in z.hooks.items():lookup[hookid(key)].append((key,val))
 for label,z in versions:
  for k,v in sorted(z.hooks.items()):
   owner,meth,desc,annot=k
   h=[label,neat(owner),arr(v['targets']),annot,meth,desc,arr(v['target_methods']),show(v['annot'])]
   h.extend(['有' if hookid(k) in lookup else '无' for lookup in lookups])
   hooks.append(h)
 savecsv(out,'04-挂钩注解',['版本','注册类','注解目标类','注解类型','处理函数','处理函数签名','方法选择器','完整注解参数']+[v+' 同短类名、处理函数和注解类型' for v,z in versions],hooks)
 names={i['lang'] for i in y.config.values() if i['lang']}
 keys=set().union(*(vals.keys() for _,z in versions for vals in z.assets.values()))
 langrows=[]
 for key in sorted(keys):
  tag='对应目标声明' if key in names else '目标无同名配置映射' if '.name.' in key and key in y.assets['en_us'] else '界面、说明或其他'
  langrows.append([key,tag]+[z.assets[lang].get(key,'') for _,z in versions for lang in ('zh_cn','en_us')])
 savecsv(out,'05-语言资源',['键名','状态']+[v+' '+lang for v,_ in versions for lang in ('zh_cn','en_us')],langrows)
 classes=sorted(set().union(*(z.classes.keys() for _,z in versions)))
 savecsv(out,'06-实现类',['完整类名']+[v+' 方法数（含构造器）' for v,_ in versions],[[neat(cls)]+[len(z.classes[cls].methods) if cls in z.classes else '' for _,z in versions] for cls in classes if '/mixin/' not in cls])
 if malilib:
  apid,apirows=check_malilib(c or x,malilib)
  report['前置静态签名核对']=apid
  savecsv(out,'07-MaLiLib引用',['状态','引用类','种类','名称','JVM 签名','声明位置','调用方'],apirows)
 out.joinpath('summary.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf8')
 missingnames=[k for k in y.assets['en_us'] if '.name.' in k and k not in names]
 result=['# Tweakeroo 逐项静态核对','', '以下数据来自指定 JAR 的 class、已登记 Mixin 和语言资源。字段、读取指令、挂钩名称匹配均不能证明在游戏内行为一致。','', '| 范围 | '+' | '.join(v for v,_ in versions)+' |','|---|'+'---:|'*len(versions)]
 for g,(lab,_) in GROUPS.items():result.append('| '+lab+' | '+' | '.join(str(sum(k[0]==g for k in z.config)) for _,z in versions)+' |')
 for label,field in [('配置字段总数','config_fields'),('可见字段读取','read_fields'),('已登记 Mixin','registered_mixins'),('声明的目标类','mixin_targets'),('挂钩注解','annotated_hooks')]:
  result.append('| '+label+' | '+' | '.join(str(report[v][field]) for v,_ in versions)+' |')
 for lab in ['原包对照目标']+(['候选对照目标'] if c else []):
  d=report[lab];result.extend(['','## '+lab,'',f"目标中有 {d['same']} 个同名字段，缺 {d['missing']} 个。另有 {d['extra']} 个额外字段。同名且同类型 {d['matching_type']} 个，同名且有静态读取 {d['fields_read']} 个。",f"按短类名、处理函数名和注解种类匹配 {d['matched_hook_names']}/{len(y.hooks)} 条挂钩。跨版本重命名、合并、拆分和迁移至事件回调会导致数值变化。",f"资源中与目标重合的英文键 {d['en_us_keys']} 个，简体中文键 {d['zh_cn_keys']} 个。",''])
  for field,desc in [('missing_fields','未见同名字段'),('type_changes','字段类型差异'),('name_changes','配置名差异'),('binding_changes','按键字串差异'),('unread','未见静态读取')]:
   if d[field]:result.extend(['**'+desc+'**','',*['- `'+k+'`'for k in d[field]],''])
 if malilib:
  result.extend(['## MaLiLib 前置静态核对','',f"对应{('候选包' if c else '旧原包')}与 MaLiLib {apid['version']}，按 JVM 常量池核对 {apid['count']} 条唯一类型、字段和方法引用。",*['- '+k+' '+str(v)+' 条' for k,v in apid['counts'].items()],'','此检查沿 MaLiLib 内部继承链查找声明。外部父类、访问权限、加载器、实际调用和 Mixin 注入仍需启动验证。',''])
 result.extend(['## 计数口径与原包局限','',f"- 统计 7 个配置类中 public static 的 Tweakeroo 和 MaLiLib 配置字段，不把列表容器、常量、注释与语言条目当作独立功能。目标有 {sum(k[0]=='Configs$Generic' and i['type']=='ConfigBooleanHotkeyed' for k,i in y.config.items())} 个通用可绑键布尔项，已在通用设置内计数。",'- 读取点按 JVM GETSTATIC 所在类、方法名去重，排除配置类自身的静态初始化。界面显示或回调注册也可能是读取点，字段经反射或别名使用则可能未计入。',f"- 目标英文资源有 {len(missingnames)} 个 .name. 键未对应到同组配置字段。目标无静态读取的字段为 "+('、'.join(k[1] for k in y.config if not y.readers[k]) or '无')+'。','- 初始按键来自类初始化时按键类型字段的字串常量，不等于用户当前配置。未逐项执行游戏输入、网络握手、世界更新或渲染测试。','- 03 表按短类名归组，04 表另列原始注解及方法选择器。声明位置可能使用不同命名空间，挂钩数包含 Accessor 与 Invoker。','- 05 表为语言资源排查，06 表为非 Mixin 实现类列表。summary.json 中记录输入文件 SHA-256、Java class 主版本和依赖声明。'])
 out.joinpath('静态核对.md').write_text('\n'.join(result)+'\n',encoding='utf-8-sig')
 return report
def main():
 p=argparse.ArgumentParser(description='按 Tweakeroo 实际 JAR 清点配置、绑定、读取、Mixin 和 MaLiLib 引用')
 p.add_argument('--old',type=Path,default=Path.home()/'Downloads'/OLD)
 p.add_argument('--target',type=Path,default=Path.home()/'Downloads'/NEW)
 p.add_argument('--candidate',type=Path);p.add_argument('--malilib',type=Path)
 p.add_argument('--out',type=Path,default=Path('audit-results'))
 args=p.parse_args();x,y=Jar(args.old),Jar(args.target)
 for z,orig in ((x,OLD),(y,NEW)):
  if z.sha!=EXPECTED[orig]:raise SystemExit('原包 SHA-256 与本次指定版本不一致：'+str(z.path))
 c=Jar(args.candidate) if args.candidate else None
 if c and c.meta['id']!='tweakeroo':raise SystemExit('候选包 mod id 不是 tweakeroo。')
 r=run(x,y,c,args.out,args.malilib)
 for name,entry in r.items():
  if 'config_fields' in entry:print(name,entry['config_fields'],entry['registered_mixins'],entry['annotated_hooks'])
  elif 'same' in entry:print(name,'同名',entry['same'],'缺少',entry['missing'],'类型变更',len(entry['type_changes']))
  else:print(name,entry['counts'])
if __name__=='__main__':main()
