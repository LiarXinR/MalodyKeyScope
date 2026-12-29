package app.keyscope.rhythm;

import java.io.*;
import java.nio.file.Files;
import org.json.JSONObject;

/** Read Malody's last saved Key-mode selection. The directory name stays in this process. */
final class SkinChoice {
    static String name(JSONObject cfg,int keys)throws Exception{
        String key="use_skin_0_"+keys;
        if(cfg.has(key)&&cfg.optString(key,"").isEmpty())return "";
        Object raw=cfg.opt("skin_speeds");
        JSONObject root=raw instanceof JSONObject?(JSONObject)raw:new JSONObject(String.valueOf(raw));
        JSONObject contexts=root.optJSONObject("contexts");
        JSONObject selected=contexts==null?null:contexts.optJSONObject("default:0:"+keys);
        String value=selected==null?"":selected.optString("skin","");
        // The per-key context can lag the most recent switch. Never use
        // another mode's last selection, or an unfinished selection.
        if(root.optInt("lastMode",-1)==0&&root.optInt("lastKeys",-1)==keys){
            String last=root.optString("lastSkin","");
            if(root.optBoolean("pendingSkin",false))throw new IOException("正在切换皮肤");
            if(last.startsWith("skin:")&&last.length()>5||last.equals("default:0:"+keys))value=last;
        }
        if(value.equals("default:0:"+keys))return "";
        if(!value.startsWith("skin:")||value.length()<=5)throw new IOException("游戏还未保存此键数的皮肤");
        return value.substring(5);
    }
    static File selected(File files,int keys,String live)throws Exception{
        if(files==null||keys<1||keys>18)throw new IOException();
        if(live!=null&&!live.isEmpty()&&live.length()<=255){
            File current=match(files,live);
            if(current!=null)return current;
        }
        return selected(files,keys);
    }
    static File selected(File files,int keys)throws Exception{
        if(files==null||keys<1||keys>18)throw new IOException();
        File config=new File(files,"config.json");
        if(!config.getCanonicalFile().equals(config.getAbsoluteFile())||!config.isFile()||config.length()>262144)throw new IOException();
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(InputStream in=Files.newInputStream(config.toPath())){SkinPack.copy(in,bytes,262144);}
        String folder=name(new JSONObject(bytes.toString("UTF-8")),keys);
        if(folder.isEmpty())return null;
        File found=match(files,folder);
        if(found==null)throw new IOException("当前皮肤目录不可用");
        return found;
    }
    private static File match(File files,String folder)throws IOException{
        if(folder.equals(".")||folder.equals("..")||folder.indexOf('/')>=0||folder.indexOf(92)>=0||folder.indexOf(0)>=0)return null;
        File base=new File(files,"skin");
        if(!base.getCanonicalFile().equals(base.getAbsoluteFile()))throw new IOException();
        File[] dirs=base.listFiles();
        if(dirs!=null)for(File dir:dirs)if(dir.getName().equals(folder)&&dir.isDirectory()&&dir.getCanonicalFile().equals(dir.getAbsoluteFile()))return dir;
        return null;
    }
}
