package app.keyscope.rhythm;

import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

/** Only a game-created identifier crosses the link. Never accept a path from the caller. */
final class GameSkins {
    static final int LIMIT=256;
    static final class Item {
        final String id,title,by;
        final int keys;
        Item(String id,String title,String by,int keys){
            this.id=id;this.title=title;this.by=by;this.keys=keys;
        }
        Item(DataInputStream in)throws IOException{this(in.readUTF(),in.readUTF(),in.readUTF(),in.readInt());}
        void send(DataOutputStream out)throws IOException{
            out.writeUTF(id);out.writeUTF(title);out.writeUTF(by);out.writeInt(keys);
        }
    }
    private static String token(File dir){
        return UUID.nameUUIDFromBytes(dir.getName().getBytes(StandardCharsets.UTF_8)).toString();
    }
    static void serve(File files,String id,DataOutputStream out)throws IOException{
        File root=files==null?null:new File(files,"skin");
        File[] dirs=root==null?null:root.listFiles(File::isDirectory);
        if(dirs==null){out.writeUTF("没有找到游戏皮肤目录");return;}
        Arrays.sort(dirs);
        List<Item> items=new ArrayList<>();
        for(File dir:dirs){
            String token=token(dir);
            if(id!=null&&!id.equals(token))continue;
            SkinPack skin;
            try{skin=new SkinPack(dir);}catch(IOException|RuntimeException e){continue;}
            try(SkinPack p=skin){
                if(id!=null){
                    out.writeUTF("");p.exportNotes(out);return;
                }
                items.add(new Item(token,p.title,p.creator,p.keys));
                if(items.size()>=LIMIT)break;
            }
        }
        if(id!=null){out.writeUTF("皮肤已变动，请重新识别");return;}
        out.writeUTF("");out.writeInt(items.size());
        for(Item item:items)item.send(out);
    }
}
