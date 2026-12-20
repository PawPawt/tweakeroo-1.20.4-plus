import java.util.*;
import java.util.zip.*;
import java.nio.file.*;
import java.io.*;
import org.objectweb.asm.*;
public class Targets {
 public static void main(String[] args)throws Exception{
   SortedSet<String> targets=new TreeSet<>();
   try(ZipFile z=new ZipFile(args[0])){
    for(String m:Files.readAllLines(Path.of(args[1]))){
     ZipEntry e=z.getEntry(m.replace('.','/')+".class"); if(e==null)throw new AssertionError(m);
     try(InputStream f=z.getInputStream(e)){
      new ClassReader(f).accept(new ClassVisitor(Opcodes.ASM9){
       public AnnotationVisitor visitAnnotation(String desc,boolean visible){
        if(!desc.equals("Lorg/spongepowered/asm/mixin/Mixin;"))return null;
        return new AnnotationVisitor(Opcodes.ASM9){
          public AnnotationVisitor visitArray(String field){return this;}
          public void visit(String key,Object val){
           if(val instanceof Type t)targets.add(t.getClassName());
           else if(val instanceof String s)targets.add(s.replace('/','.'));
          }
        };
       }
      },ClassReader.SKIP_CODE|ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
     }
    }
   }
   Files.write(Path.of(args[2]),targets);
   System.out.println("Target classes: "+targets.size());
 }
}
