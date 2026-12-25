import java.lang.instrument.*;
import java.security.ProtectionDomain;
import java.util.*;
import java.util.jar.*;
import org.objectweb.asm.*;
public class WidenAgent {
 public static void premain(String path, Instrumentation inst) throws Exception {
  Map<String,List<String[]>> rules=new HashMap<>();
  try(var jar=new JarFile(path);var in=jar.getInputStream(jar.getEntry("cobblemon-common.accesswidener"));
      var scanner=new Scanner(in)) {
   while(scanner.hasNextLine()){
    var row=scanner.nextLine().strip().split("\\s+");
    if(row.length<3||!row[0].contains("extendable")&&!row[0].contains("accessible")&&!row[0].contains("mutable"))continue;
    rules.computeIfAbsent(row[2], k->new ArrayList<>()).add(row);
   }
  }
  inst.addTransformer(new ClassFileTransformer(){
   public byte[] transform(Module mod,ClassLoader loader,String name,Class<?> c,ProtectionDomain pd,byte[] bytes){
    var entries=rules.get(name);if(entries==null)return null;
    var writer=new ClassWriter(0);
    new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9,writer){
     int adjust(int access,String kind,String item,String desc){
      for(var r:entries){
       if(!r[1].equals(kind))continue;
       if(!kind.equals("class")&&(r.length<5||!r[3].equals(item)||!r[4].equals(desc)))continue;
       if(r[0].contains("accessible")||r[0].contains("extendable"))
        access=(access&~(Opcodes.ACC_PRIVATE|Opcodes.ACC_PROTECTED))|Opcodes.ACC_PUBLIC;
       if(r[0].contains("extendable")||r[0].contains("mutable"))access&=~Opcodes.ACC_FINAL;
      }return access;
     }
     public void visit(int version,int access,String n,String sig,String sup,String[] ifaces){super.visit(version,adjust(access,"class",n,""),n,sig,sup,ifaces);}
     public FieldVisitor visitField(int access,String n,String desc,String sig,Object v){return super.visitField(adjust(access,"field",n,desc),n,desc,sig,v);}
     public MethodVisitor visitMethod(int access,String n,String desc,String sig,String[] ex){return super.visitMethod(adjust(access,"method",n,desc),n,desc,sig,ex);}
    },0);
    return writer.toByteArray();
   }
  });
 }
}