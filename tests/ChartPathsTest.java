package app.keyscope.rhythm;

import java.io.File;
import java.util.Arrays;

public class ChartPathsTest {
    public static void main(String[] args) {
        File dir=new File("chart").getAbsoluteFile();
        File a=new File(dir,"alpha/ex1.mc"), b=new File(dir,"alpha/ex2.mc");
        File c=new File(dir,"beta/ex1.mc"),d=new File(dir,"beta/练习.osu");
        File e=new File(dir,"pack%20A/a+b.osu");
        ChartPaths paths=new ChartPaths(dir,Arrays.asList(a,b,c,d,e));
        if(paths.resolveSelection("fresh/ex2.mc\nfresh\nex2.mc")!=null ||
                paths.resolveSelection("ex2.mc\nfresh\nex2.mc")!=null)
            throw new AssertionError("stale basename selected instead of a new download");
        if(paths.resolve("alpha/ex1.mc")!=a || paths.resolve("chart/alpha/ex2.mc")!=b
                || paths.resolve("ex1.mc")!=null || paths.resolve("ex2.mc")!=b
                || paths.resolve("beta\\ex1.mc")!=c || paths.resolve(d.getPath())!=d
                || paths.resolve("../alpha/ex1.mc")!=null || paths.resolve("/other/alpha/ex1.mc")!=null
                || paths.resolve("unknown")!=null || paths.resolve(null)!=null)
            throw new AssertionError("Wrong selection");
        if(paths.resolveSelection("\nchart/beta/\nex1.mc")!=c
                || paths.resolveSelection("alpha/ex1.mc\nbeta\nex1.mc")!=null
                || paths.resolveSelection("files/chart/pack A/a+b.osu\n\n")!=e
                || paths.resolveSelection("file://"+d.getAbsolutePath().replace('\\','/')+"\n\n")!=d
                || paths.resolveSelection("\n\nex1.mc")!=null
                || paths.resolveSelection("\n\nex2.mc")!=b
                || paths.resolveSelection("beta/%E7%BB%83%E4%B9%A0.osu\n\n")!=d)
            throw new AssertionError("Wrong composite selection");
        System.out.println("PASS: chart paths, encoded directories, Unicode, duplicates and conflicts");
    }
}
