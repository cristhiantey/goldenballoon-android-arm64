import java.util.*;
import javax.tools.*;
import com.sun.source.util.JavacTask;
/** Parse only. Deliberately does not pretend to type-check against Android SDK. */
public final class JavaSyntaxCheck {
    public static void main(String[] args) throws Exception {
        JavaCompiler compiler=ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics=new DiagnosticCollector<>();
        try(StandardJavaFileManager files=compiler.getStandardFileManager(diagnostics,null,null)) {
            JavacTask task=(JavacTask)compiler.getTask(null,files,diagnostics,Arrays.asList("-proc:none"),null,files.getJavaFileObjects(args));
            task.parse();
            for(Diagnostic<?> d:diagnostics.getDiagnostics()) if(d.getKind()==Diagnostic.Kind.ERROR) throw new IllegalStateException(d.toString());
        }
        System.out.println("Java syntax: PASS; Android type-check NOT performed");
    }
}
