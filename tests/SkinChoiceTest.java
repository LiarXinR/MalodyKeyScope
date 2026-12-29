package app.keyscope.rhythm;

import java.io.IOException;
import java.nio.file.*;
import org.json.JSONObject;

public class SkinChoiceTest {
    public static void main(String[] args)throws Exception {
        JSONObject config=new JSONObject().put("use_skin_0_4","5");
        JSONObject source=new JSONObject().put("contexts",new JSONObject()
            .put("default:0:4",new JSONObject().put("skin","skin:Rurudo_4K_VI"))
            .put("default:0:7",new JSONObject().put("skin","skin:Test7")));
        config.put("skin_speeds",source.toString());
        assert SkinChoice.name(config,4).equals("Rurudo_4K_VI");
        assert SkinChoice.name(config,7).equals("Test7");
        config.put("use_skin_0_4","");
        assert SkinChoice.name(config,4).isEmpty();
        source.put("lastMode",0).put("lastKeys",6).put("lastSkin","skin:Test6");
        config.put("skin_speeds",source);
        assert SkinChoice.name(config,6).equals("Test6");
        source.put("lastKeys",4).put("lastSkin","skin:New4");
        config.put("use_skin_0_4","6");
        assert SkinChoice.name(config,4).equals("New4");
        assert SkinChoice.name(config,7).equals("Test7");
        source.put("pendingSkin",true);
        try{SkinChoice.name(config,4);throw new AssertionError();}
        catch(IOException expected){}
        source.put("pendingSkin",false).put("lastMode",1);
        assert SkinChoice.name(config,4).equals("Rurudo_4K_VI");
        try{SkinChoice.name(config,5);throw new AssertionError();}
        catch(IOException expected){}
        Path files=Files.createTempDirectory("skin-switch-");
        Path old=files.resolve("skin/Rurudo_4K_VI"),live=files.resolve("skin/Taiko");
        Path saved=files.resolve("config.json");
        try{
            Files.createDirectories(old);Files.createDirectories(live);
            assert SkinChoice.selected(files.toFile(),4,"Taiko").equals(live.toFile());
            Files.writeString(saved,config.toString());
            assert SkinChoice.selected(files.toFile(),4,"Taiko").equals(live.toFile());
            for(String invalid:new String[]{null,"","../Taiko","NotInstalled","skin/Taiko"})
                assert SkinChoice.selected(files.toFile(),4,invalid).equals(old.toFile());
        }finally{
            for(Path p:new Path[]{saved,live,old,files.resolve("skin"),files})Files.deleteIfExists(p);
        }
        System.out.println("PASS serialized and nested settings, default, key count and fallback");
    }
}
