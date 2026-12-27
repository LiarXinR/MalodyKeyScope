package app.keyscope.rhythm;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.json.JSONObject;

public final class PortableTest {
    interface Step {void run()throws Exception;}
    static void reject(Step step)throws Exception {
        try{step.run();}catch(IOException e){return;}throw new AssertionError("unexpected success");
    }
    public static void main(String[] args)throws Exception{
        if(args.length>0){
            String source="me.mugzone.emiria";
            GameBackup.Details details=new GameBackup.Details();
            int n=GameBackup.read(System.in,source,null,-1,GameBackup.NONE,details);
            System.out.println("PASS "+n+" files, "+details.summary());return;
        }
        String[] invalid={"","single","123.key","com.123game","me.abc.","me..abc","me.a-b","a.b c","a.中","com._key",
            "a.b\n","a.b;","a/b.c","app.keyscope.rhythm","android.settings","com.android.test","app.keyscope.lab",
            "a."+"a".repeat(126),".test","a.b:c","a.b$","a.\u200bme"};
        for(String id:invalid)reject(()->GameManifest.validate(id,""));
        for(String id:new String[]{"a.b","app.keyscope.test_1","me.mugzone.emiria","A."+"x".repeat(125)})
            GameManifest.validate(id,"测试版");
        System.out.println("ID: "+invalid.length+" invalid and 4 valid inputs passed");
        Path temp=Files.createTempDirectory(Path.of("build"),"portable-test-");
        Path game=Files.createDirectories(temp.resolve("game")),dest=Files.createDirectories(temp.resolve("target"));
        Path config=game.resolve("config.json"),targetConfig=dest.resolve("config.json");
        Files.writeString(config,"{\"lang\":\"中文\",\"token\":\"private\",\"scene_scale_0\":0.784261763,\"scene_scale_7\":0.2,\"track_cover_0\":0.5,\"global_offset\":-12,\"hit_offset\":34,\"global_offset_0\":5,\"mode_speed2\":[-1.0,0.0],\"keymap\":[1,2,3]}");
        Files.createDirectories(game.resolve("chart/test"));
        Files.writeString(game.resolve("chart/test/歌曲.mc"),"notes");
        Files.writeString(game.resolve("score.bin"),"original");
        Files.writeString(game.resolve("notexported.txt"),"ignored");
        Files.writeString(dest.resolve("score.bin"),"previous");
        Files.writeString(targetConfig,"{\"token\":\"retain\",\"lang\":\"en\"}");
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        String id="me.mugzone.emiria";
        List<String> phases=new ArrayList<>();
        GameBackup.Progress progress=(phase,n,total)->{
            assert n>=0&&n<=total;
            if(!phases.contains(phase))phases.add(phase);
        };
        GameBackup.Space plan=GameBackup.estimate(game.toFile(),()->{});
        assert plan.count==2 && plan.bytes==13 && plan.recommended>plan.bytes;
        assert new GameBackup.Space(10,10L<<30).recommended>Integer.MAX_VALUE;
        plan.checkAvailable(-1);plan.checkAvailable(plan.recommended);
        reject(()->GameBackup.estimate(game.toFile(),()->{throw new IOException("running");}));
        reject(()->GameBackup.export(game.toFile(),id,data,()->{},progress,plan.recommended-1));
        assert data.size()==0;
        System.out.println("PASS backup size, large files, game running and no ZIP bytes on low space");
        assert GameBackup.export(game.toFile(),id,data,()->{},progress,plan.recommended)==2;
        byte[] copy=data.toByteArray();
        for(String phase:new String[]{"写入备份","写入暂存目录","回读校验","替换游戏数据"}){
            GameBackup.Progress cancel=(label,n,total)->{
                if(label.equals(phase)&&(n>0||total==0))throw new IllegalStateException("stopped");
            };
            try{
                if(phase.equals("写入备份"))GameBackup.export(game.toFile(),id,new ByteArrayOutputStream(),()->{},cancel);
                else GameBackup.restore(dest.toFile(),id,new ByteArrayInputStream(copy),()->{},copy.length,cancel,null);
                throw new AssertionError("stop failed");
            }catch(IllegalStateException e){assert e.getMessage().equals("stopped");}
            assert Files.readString(dest.resolve("score.bin")).equals("previous");
            assert !Files.exists(dest.resolve("chart"));
            try(var files=Files.list(dest)){assert files.noneMatch(f->f.getFileName().toString().startsWith(".keyscope-"));}
        }
        System.out.println("PASS: cancellation during backup, staging, readback and immediately before commit");
        assert GameBackup.source(new ByteArrayInputStream(copy)).equals(id);
        GameBackup.Details details=new GameBackup.Details();
        assert GameBackup.read(new ByteArrayInputStream(copy),id,null,copy.length,progress,details)==2;
        reject(()->GameBackup.read(new ByteArrayInputStream(copy,0,copy.length-1),id,null));
        reject(()->GameBackup.restore(dest.toFile(),id,new ByteArrayInputStream(copy),()->{},copy.length,progress,new byte[32]));
        assert Files.readString(dest.resolve("score.bin")).equals("previous");
        try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(copy))){
            for(ZipEntry item;(item=zip.getNextEntry())!=null;){
                assert !new String(zip.readAllBytes(),"UTF-8").contains("private");
            }
        }
        reject(()->GameBackup.restore(dest.toFile(),id,new ByteArrayInputStream(copy,0,copy.length/2),()->{}));
        reject(()->GameBackup.read(new ByteArrayInputStream(copy),"wrong.name",null));
        int[] counter={0};
        reject(()->GameBackup.restore(dest.toFile(),id,new ByteArrayInputStream(copy),()->{
            if(++counter[0]==4)throw new IOException("simulated game launch");
        }));
        assert Files.readString(dest.resolve("score.bin")).equals("previous");
        assert !Files.exists(dest.resolve("chart"));
        assert GameBackup.restore(dest.toFile(),id,new ByteArrayInputStream(copy),()->{},copy.length,progress,details.fingerprint)==2;
        assert phases.size()>=7:phases;
        assert Files.readString(targetConfig).contains("[-1.0,0.0]");
        assert Files.readString(dest.resolve("score.bin")).equals("original");
        assert Files.readString(dest.resolve("chart/test/歌曲.mc")).equals("notes");
        JSONObject settings=new JSONObject(Files.readString(targetConfig));
        assert settings.getDouble("scene_scale_0")==0.784261763 && settings.getDouble("scene_scale_7")==0.2;
        assert settings.getDouble("track_cover_0")==0.5;
        assert settings.getInt("global_offset")==-12&&settings.getInt("hit_offset")==34&&settings.getInt("global_offset_0")==5;
        assert details.summary().contains("global_offset = -12")&&details.summary().contains("hit_offset = 34");
        assert details.summary().contains("78.43%")&&details.summary().contains("20%");
        assert settings.getString("token").equals("retain");
        assert settings.getString("lang").equals("中文");
        assert !Files.exists(dest.resolve("notexported.txt"));
        String old=Arrays.stream(GameBackup.sessions(dest.toFile()).split("\n")).filter(x->x.endsWith("|restore")).findFirst().orElseThrow();
        reject(()->GameBackup.recover(dest.toFile(),"../score.bin",true,()->{}));
        reject(()->GameBackup.recover(dest.toFile(),old,false,()->{throw new IOException("busy");}));
        GameBackup.recover(dest.toFile(),old,false,()->{});
        assert Files.readString(dest.resolve("score.bin")).equals("previous");
        JSONObject restored=new JSONObject(Files.readString(targetConfig));
        assert restored.getString("lang").equals("en")&&!restored.has("global_offset");
        assert restored.getString("token").equals("retain");
        String redo=Arrays.stream(GameBackup.sessions(dest.toFile()).split("\n")).filter(x->x.endsWith("|restore")).findFirst().orElseThrow();
        GameBackup.recover(dest.toFile(),redo,false,()->{});
        assert Files.readString(dest.resolve("score.bin")).equals("original");
        for(String entry:GameBackup.sessions(dest.toFile()).split("\n")){
            if(!entry.endsWith("|blocked"))GameBackup.recover(dest.toFile(),entry,true,()->{});
        }
        assert Files.readString(dest.resolve("score.bin")).equals("original");
        Path blank=Files.createTempDirectory("settings-only");
        Files.writeString(blank.resolve("config.json"),"{\"lang\":\"en\"}");
        GameBackup.restore(blank.toFile(),id,new ByteArrayInputStream(copy),()->{});
        String prefsOnly=GameBackup.sessions(blank.toFile());
        assert prefsOnly.endsWith("|settings");
        GameBackup.recover(blank.toFile(),prefsOnly,false,()->{});
        assert Files.readString(blank.resolve("score.bin")).equals("original");
        assert new JSONObject(Files.readString(blank.resolve("config.json"))).getString("lang").equals("en");
        GameBackup.restore(blank.toFile(),id,new ByteArrayInputStream(copy),()->{});
        String record=Arrays.stream(GameBackup.sessions(blank.toFile()).split("\n")).filter(x->x.endsWith("|restore")).findFirst().orElseThrow();
        Path previous=blank.resolve(record.split("[|]")[0]).resolve("old/chart/test/歌曲.mc");
        Files.delete(previous);
        assert GameBackup.sessions(blank.toFile()).contains("|blocked");
        reject(()->GameBackup.recover(blank.toFile(),record,true,()->{}));
        reject(()->GameBackup.recover(blank.toFile(),record,false,()->{}));
        System.out.println("PASS settings-only undo and damaged rollback protection");
        System.out.println("PASS undo/redo, isolated cleanup, settings rollback");
        ByteArrayOutputStream bad=new ByteArrayOutputStream();
        try(ZipOutputStream z=new ZipOutputStream(bad)){
            for(String path:new String[]{"KeyScope/source","KeyScope/settings.json","chart/../../escape"}){
                z.putNextEntry(new ZipEntry(path));z.write((path.endsWith("source")?id:"{}").getBytes("UTF-8"));z.closeEntry();
            }
        }
        reject(()->GameBackup.read(new ByteArrayInputStream(bad.toByteArray()),id,null));
        System.out.println("PASS: backup, verify, restore, config filtering, rollback, truncated file, unsafe paths");
    }
}
