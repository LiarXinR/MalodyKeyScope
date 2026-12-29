package app.keyscope.rhythm;
import java.io.*;
import java.nio.file.*;
import java.util.zip.*;

public final class PlayerTest {
    public static void main(String[] args)throws Exception{
        PreviewClock clock=new PreviewClock(-700,12345,100);
        assert clock.elapsedMillis()==0;
        PreviewClock clip=new PreviewClock(28300,32350,100);
        clip.seek(29900,0);assert clip.elapsedMillis()==900;
        clip.seek(30000,0);assert clip.elapsedSeconds()==1;
        clip.seek(32350,0);assert clip.elapsedMillis()==3000;
        clip.play(1);assert clip.elapsedMillis()==0;
        clock.play(1000);
        clock.tick(1700);
        assert clock.position==0;
        clock.rate(50,1800);
        clock.tick(2800);assert clock.position==600;
        clock.seek(3000,3000);
        clock.rate(200,3000);
        clock.tick(3900);assert clock.position==4800;
        clock.pause(4000);clock.tick(10000);assert clock.position==5000;
        clock.play(10000);clock.tick(18000);
        assert clock.position==clock.end&&!clock.playing;
        clock.play(20000);assert clock.position==clock.start;
        clock.seek(Integer.MAX_VALUE,20001);assert !clock.playing;
        clock.seek(Integer.MIN_VALUE,20002);assert clock.position==clock.start;
        clock.rate(500,20002);assert clock.rate==200;
        clock.rate(0,20003);assert clock.rate==50;
        System.out.println("PASS play, speed, seek, pause, end, restart and bounds");
        Path tmp=Files.createTempFile("bad-skin-", ".zip");
        try{
            for(byte[] invalid:new byte[][]{new byte[0],{10,127,2},{8,1,18,1,4},{15,1,0}}){
                try(ZipOutputStream z=new ZipOutputStream(Files.newOutputStream(tmp))){
                    z.putNextEntry(new ZipEntry("info.asm"));z.write(invalid);z.closeEntry();
                    z.putNextEntry(new ZipEntry("../unused.lua"));z.write(10);z.closeEntry();
                }
                try(SkinPack p=new SkinPack(tmp.toFile())){throw new AssertionError();}
                catch(IOException expected){}
            }
        }finally{Files.deleteIfExists(tmp);}
        System.out.println("PASS malformed skin rejection");
        int styles=0;
        for(String path:args)try(SkinPack pack=new SkinPack(new File(path))){
            assert !pack.styles.isEmpty();
            for(int i=0;i<pack.styles.size();i++)
                assert pack.style(pack.styleTitle(i))==i;
            assert pack.style("different skin")==pack.style(null);
            if(pack.title.equals("Robin key skin"))assert pack.styles.get(pack.style(null))[0][0].startsWith("notec");
            if(pack.title.equals("Rurudo 4K V7"))assert pack.styles.size()==4&&pack.styles.get(pack.style(pack.styleTitle(1)))[0][0].startsWith("circle");
            for(String[][] set:pack.styles){
                assert set.length==pack.keys;
                for(String[] lane:set){
                    assert lane[0]!=null;
                    for(String image:lane)if(image!=null)assert pack.image(image).length>0;
                }
                styles++;
            }
        }
        System.out.println("PASS "+args.length+" skin packs, "+styles+" lane sets");
    }
}
