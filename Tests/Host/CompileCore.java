import java.util.ArrayList;
import java.util.List;
import javax.tools.ToolProvider;
class CompileCore {
 public static void main(String[] args) {
   if(args.length<2)throw new IllegalArgumentException("output directory and sources");
   var compiler=ToolProvider.getSystemJavaCompiler();
   if(compiler==null)throw new IllegalStateException("Java compiler not available");
   List<String> options=new ArrayList<>(List.of("-source","11","-target","11","-Xlint:all","-d",args[0]));
   for(int i=1;i<args.length;i++)options.add(args[i]);
   if(compiler.run(null,System.out,System.err,options.toArray(new String[0]))!=0)System.exit(1);
 }
}
