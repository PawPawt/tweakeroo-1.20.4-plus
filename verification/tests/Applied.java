import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import java.util.stream.*;
public class Applied {
 static Object val(AnnotationNode a,String name){if(a==null||a.values==null)return null; for(int i=0;i<a.values.size();i+=2)if(a.values.get(i).equals(name))return a.values.get(i+1);return null;}
 static ClassNode parse(byte[] b){ClassNode cn=new ClassNode();new ClassReader(b).accept(cn,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);return cn;}
 static List<AnnotationNode> ann(MethodNode n){
   var all=new ArrayList<AnnotationNode>();if(n.visibleAnnotations!=null)all.addAll(n.visibleAnnotations);if(n.invisibleAnnotations!=null)all.addAll(n.invisibleAnnotations);return all;}
 public static void main(String[] args)throws Exception{
   Path p=Paths.get(args[1]);List<String> rows=new ArrayList<>();
   try(var zip=new ZipFile(args[0])){
     for(String name:Files.readAllLines(p.resolve("mixins.txt"))){
       var mix=parse(zip.getInputStream(zip.getEntry(name.replace('.','/')+".class")).readAllBytes());
       List<Type> targets=(List<Type>)val(mix.invisibleAnnotations.stream().filter(a->a.desc.endsWith("/Mixin;")).findFirst().get(),"value");
       if(targets==null)continue;
       for(var target:targets){
         var file=p.resolve(".mixin.out/class/"+target.getInternalName()+".class");
         ClassNode after=Files.exists(file)?parse(Files.readAllBytes(file)):null;
         Set<String> invoked=new HashSet<>();
         if(after!=null)for(var m:after.methods)for(var ins:m.instructions)if(ins instanceof MethodInsnNode ref && ref.owner.equals(after.name))invoked.add(ref.name+ref.desc);
         for(var m:mix.methods)for(var a:ann(m)){
           if(!a.desc.matches(".*/(Inject|Redirect|ModifyConstant|ModifyArg|ModifyVariable|ModifyExpressionValue|ModifyReturnValue|WrapOperation|ModifyArgs|WrapWithCondition);"))continue;
           String hit=after==null?"NO_CLASS":"MISSED";
           if(after!=null)for(var sub:after.methods){
             if(!sub.name.contains("$tweakeroo$")&&!sub.name.equals(m.name))continue;
             if(!(sub.name.endsWith("$"+m.name.replaceFirst("^tweakeroo_", ""))||sub.name.endsWith("$"+m.name)||sub.name.contains("$"+m.name+"$")||sub.name.equals(m.name)))continue;
             if(!sub.desc.equals(m.desc))continue;
             if(invoked.contains(sub.name+sub.desc)){hit="APPLIED";break;}
           }
           rows.add(String.join("\t", hit, name.substring(name.indexOf(".mixin.")+7),m.name,m.desc,String.valueOf(val(a,"method")),target.getClassName()));
         }
       }
     }
   }
   Collections.sort(rows);Files.write(p.resolve("applied.tsv"),rows);
   System.out.println(rows.stream().collect(Collectors.groupingBy(x->x.split("\t")[0],Collectors.counting())));
   for(var r:rows)if(!r.startsWith("APPLIED"))System.out.println(r.split("\t")[1]+" "+r.split("\t")[2]);
 }
}

