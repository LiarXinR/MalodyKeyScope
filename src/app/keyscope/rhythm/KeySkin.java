package app.keyscope.rhythm;

import android.content.*;
import android.graphics.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;

/** Only a compact, validated atlas is retained or passed to the game. */
final class KeySkin {
    private static final int MAGIC=0x4b533031;
    static final ExecutorService worker=java.util.concurrent.Executors.newSingleThreadExecutor();
    final String title;
    final int keys;
    final Bitmap[][] lanes;
    private final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG|Paint.ANTI_ALIAS_FLAG);
    private final RectF rect=new RectF();
    private final Rect[][] crop;
    private final Rect[] caps;
    // Ignore transparent or black padding along the time axis. Preserve the
    // artist's horizontal margins (e.g. a narrow hold stem on a circular skin).
    private static Rect bounds(Bitmap b,boolean body){
        if(b==null)return null;
        int width=b.getWidth(),height=b.getHeight(),peak=0;
        int[] row=new int[width],strength=new int[height];
        for(int y=0;y<height;y++){
            b.getPixels(row,0,width,0,y,width,1);
            for(int px:row)strength[y]=Math.max(strength[y],Color.alpha(px)*
                (body?Math.max(Color.red(px),Math.max(Color.green(px),Color.blue(px))):255));
            peak=Math.max(peak,strength[y]);
        }
        if(peak==0)return null;
        int start=0,end=height,limit=Math.max(1,peak/9);
        while(start<height-1&&strength[start]<limit)start++;
        while(end>start+1&&strength[end-1]<limit)end--;
        return new Rect(0,start,width,end);
    }
    private KeySkin(String name,int keys){
        title=name;this.keys=keys;lanes=new Bitmap[keys][4];crop=new Rect[keys][4];
        caps=new Rect[keys];
    }
    // Work from the decoded atlas, including previously imported skins. Measure
    // once, never on the playback thread or as a function of hold duration.
    private void splitBody(int col){
        Rect region=crop[col][SkinPack.BODY];
        if(region==null||crop[col][SkinPack.TAIL]!=null)return;
        Bitmap body=lanes[col][SkinPack.BODY];
        int w=body.getWidth(),h=body.getHeight(),peak=0;
        int[] pixels=new int[w*h],spans=new int[h];
        body.getPixels(pixels,0,w,0,0,w,h);
        for(int i=0;i<pixels.length;i++){
            int p=pixels[i];
            pixels[i]=Color.alpha(p)*Math.max(Color.red(p),Math.max(Color.green(p),Color.blue(p)));
            peak=Math.max(peak,pixels[i]);
        }
        for(int y=region.top;y<region.bottom;y++){
            int a=y*w,b=a+w,limit=Math.max(1,peak/9);
            while(a<b&&pixels[a]<limit)a++;
            while(b>a&&pixels[b-1]<limit)b--;
            spans[y]=b-a;
        }
        int cut=HoldShape.split(spans,region.top,region.bottom);
        if(cut>region.top){
            caps[col]=new Rect(0,region.top,w,cut);
            region.top=cut;
        }
    }
    static File folder(Context c){return new File(c.getFilesDir(),"note-skins");}
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("note-skins",0);}
    static String active(Context c,int keys){return SkinUse.PREVIEW.selected(prefs(c),keys);}
    static File file(Context c,String id)throws IOException{
        SkinPack.check(id.matches("[0-9a-f]{32}"),"无效皮肤");return new File(folder(c),id+".ks");
    }
    // The game supplies a compact note atlas only. Null means the game uses its default.
    static void current(Context host,int keys,String choice,String live,DataOutputStream out)throws Exception{
        GameSkin current=followLocal(host,keys,choice,live);
        out.writeBoolean(current!=null);
        if(current!=null)out.write(current.atlas);
    }
    // All cache reads and writes run on worker. A single validated atlas
    // serves the in-game preview and the companion's replay request.
    static final class GameSkin{
        final File folder;
        final long directoryTime;
        final String choice;
        final byte[] description,atlas;
        final KeySkin decoded;
        GameSkin(File folder,String choice,byte[] description,byte[] atlas,KeySkin decoded){
            this.folder=folder;this.choice=choice;this.description=description;
            this.atlas=atlas;this.decoded=decoded;directoryTime=folder.lastModified();
        }
    }
    private static GameSkin lastGame;
    static GameSkin followLocal(Context host,int keys,String choice,String live)throws Exception{
        File files=host.getExternalFilesDir(null);
        for(int pass=0;pass<2;pass++){
            File folder=SkinChoice.selected(files,keys,live);
            if(folder==null){lastGame=null;return null;}
            GameSkin hit=lastGame;
            if(hit!=null&&hit.decoded.keys==keys&&folder.equals(hit.folder)&&
               folder.lastModified()==hit.directoryTime&&Objects.equals(choice,hit.choice)&&
               Arrays.equals(hit.description,SkinPack.descriptor(folder)))return hit;
            try(SkinPack pack=new SkinPack(folder)){
                SkinPack.check(pack.keys==keys,"皮肤键数不符");
                int variant=pack.style(choice);
                ByteArrayOutputStream buf=new ByteArrayOutputStream();
                write(buf,pack,variant,pack.styleTitle(variant));
                byte[] atlas=buf.toByteArray();
                KeySkin decoded=read(new ByteArrayInputStream(atlas),keys);
                if(!folder.equals(SkinChoice.selected(files,keys,live))||
                        !Arrays.equals(pack.descriptor(),SkinPack.descriptor(folder)))continue;
                return lastGame=new GameSkin(folder,choice,pack.descriptor(),atlas,decoded);
            }
        }
        throw new IOException("皮肤正在更新");
    }
    static void prepare(Context host,int keys,String choice,String live){
        Context app=host.getApplicationContext();
        worker.execute(()->{try{followLocal(app,keys,choice,live);}catch(Exception ignored){}});
    }
    static void loadReplay(android.view.View v,int keys,KeySkin previous,Consumer<KeySkin> show){
        boolean follow=SkinUse.REPLAY.follows(SettingsReceiver.prefs(v.getContext()));
        load(v,keys,SkinUse.REPLAY,follow,previous,show);
    }
    static void loadManualPreview(android.view.View v,int keys,Consumer<KeySkin> show){
        load(v,keys,SkinUse.PREVIEW,false,null,show);
    }
    private static void load(android.view.View v,int keys,SkinUse use,boolean follow,KeySkin previous,Consumer<KeySkin> show){
        Context c=v.getContext().getApplicationContext();
        String id=use.selected(prefs(c),keys);
        if(!follow&&id.isEmpty()){show.accept(null);return;}
        worker.execute(()->{
            if(follow)try{
                KeySkin skin=HistoryLink.currentSkin(keys,use.preference(prefs(c),keys));
                v.post(()->show.accept(skin));return;
            }catch(Exception unavailable){
                // An unavailable host is distinct from a confirmed switch to default.
                if(previous!=null&&previous.keys==keys){v.post(()->show.accept(previous));return;}
            }
            if(id.isEmpty()){v.post(()->show.accept(null));return;}
            try{
                KeySkin skin=read(new FileInputStream(file(c,id)),keys);
                v.post(()->show.accept(skin));
            }catch(IOException|RuntimeException ignored){v.post(()->show.accept(null));}
        });
    }
    static KeySkin read(InputStream stream,int expected)throws IOException{
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(stream))){
            SkinPack.check(in.readInt()==MAGIC,"无法识别的贴图");
            int k=in.readInt();
            SkinPack.check(k==expected&&k>=1&&k<=18,"键数不符");
            KeySkin skin=new KeySkin(in.readUTF(),k);
            int count=in.readInt(),left=8<<20;
            SkinPack.check(count>0&&count<=k*4,"贴图数量异常");
            Bitmap[] images=new Bitmap[count+1];
            for(int i=1;i<=count;i++){
                int len=in.readInt();
                SkinPack.check(len>0&&len<=left&&len<=524288,"贴图大小异常");left-=len;
                byte[] b=new byte[len];in.readFully(b);
                BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
                BitmapFactory.decodeByteArray(b,0,len,o);
                SkinPack.check(o.outWidth>0&&o.outHeight>0&&Math.max(o.outWidth,o.outHeight)<=256,"贴图尺寸异常");
                images[i]=BitmapFactory.decodeByteArray(b,0,len);
                SkinPack.check(images[i]!=null,"贴图损坏");
            }
            for(Bitmap[] lane:skin.lanes)for(int i=0;i<4;i++){
                int ref=in.readUnsignedByte();
                SkinPack.check(ref<=count&&(i!=0||ref>0),"贴图索引异常");
                lane[i]=images[ref];
            }
            for(int i=0;i<k;i++)for(int role=0;role<4;role++)
                skin.crop[i][role]=bounds(skin.lanes[i][role],role==SkinPack.BODY);
            for(int i=0;i<k;i++)skin.splitBody(i);
            return skin;
        }
    }
    private static byte[] resize(byte[] b)throws IOException{
        BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(b,0,b.length,o);
        int size=Math.max(o.outWidth,o.outHeight);
        SkinPack.check(o.outWidth>0&&o.outHeight>0&&size<=8192&&(long)o.outWidth*o.outHeight<=24000000,"贴图尺寸异常");
        int sample=1;
        while(size/sample>512)sample*=2;
        o.inSampleSize=sample;o.inJustDecodeBounds=false;
        Bitmap src=BitmapFactory.decodeByteArray(b,0,b.length,o);
        SkinPack.check(src!=null,"贴图无法解码");
        float scale=Math.min(1,256f/Math.max(src.getWidth(),src.getHeight()));
        Bitmap small=Bitmap.createScaledBitmap(src,Math.max(1,Math.round(src.getWidth()*scale)),Math.max(1,Math.round(src.getHeight()*scale)),true);
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        SkinPack.check(small.compress(Bitmap.CompressFormat.PNG,100,out),"保存贴图失败");
        if(src!=small)src.recycle();small.recycle();return out.toByteArray();
    }
    static void write(OutputStream target,SkinPack pack,int variant,String title)throws IOException{
        String[][] lanes=pack.styles.get(variant);
        LinkedHashMap<String,Integer> ids=new LinkedHashMap<>();
        for(String[] lane:lanes)for(String path:lane)if(path!=null)ids.putIfAbsent(path,ids.size()+1);
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(target))){
            out.writeInt(MAGIC);out.writeInt(pack.keys);out.writeUTF(title);out.writeInt(ids.size());
            int left=8<<20;
            for(String key:ids.keySet()){
                byte[] png=resize(pack.image(key));
                SkinPack.check((left-=png.length)>=0,"贴图过大");
                out.writeInt(png.length);out.write(png);
            }
            for(String[] lane:lanes)for(String path:lane)out.writeByte(ids.getOrDefault(path,0));
        }
    }
    // Round taps and other nearly square artwork must scale on both axes
    // when the replay grid limits their height. Stems still stretch in time.
    boolean proportional(int col,int role){
        if(role==SkinPack.HEAD&&crop[col][role]==null)role=SkinPack.TAP;
        Rect area=crop[col][role];
        return role!=SkinPack.BODY&&area!=null&&area.height()>=area.width()*.80f&&area.height()<=area.width()*1.25f;
    }
    float stemInset(int col,float width,float height){
        if(!proportional(col,SkinPack.HEAD))return 0;
        Rect area=crop[col][SkinPack.HEAD];
        if(area==null)area=crop[col][SkinPack.TAP];
        return Math.max(0,(width-height*area.width()/area.height())*.5f);
    }
    boolean draw(Canvas c,int col,int role,float l,float top,float r,float bottom){
        if(col<0||col>=keys||r<=l||bottom<=top)return false;
        if(role==SkinPack.HEAD&&crop[col][role]==null)role=SkinPack.TAP;
        Bitmap b=lanes[col][role];
        // No tail asset means that the skin ends on the body, not another tap.
        if(crop[col][role]==null)return role==SkinPack.TAIL;
        if(role==SkinPack.BODY&&caps[col]!=null){
            Rect cap=caps[col];
            float joint=top+(r-l)*cap.height()/cap.width();
            rect.set(l,top,r,joint);
            if(joint>=bottom){
                int save=c.save();c.clipRect(l,top,r,bottom);
                c.drawBitmap(b,cap,rect,paint);c.restoreToCount(save);
                return true;
            }
            c.drawBitmap(b,cap,rect,paint);
            top=joint;
        }
        if(proportional(col,role)){
            Rect area=crop[col][role];
            float size=Math.min((r-l)/area.width(),(bottom-top)/area.height());
            float cx=(l+r)*.5f,cy=(top+bottom)*.5f,dx=size*area.width()*.5f,dy=size*area.height()*.5f;
            rect.set(cx-dx,cy-dy,cx+dx,cy+dy);
        }else rect.set(l,top,r,bottom);
        c.drawBitmap(b,crop[col][role],rect,paint);return true;
    }
    // Preview geometry uses the actual painted height of each role. A missing
    // tail is intentional in some skins and must not turn into a second tap.
    float noteHeight(int col,int role,float width){
        Rect region=crop[col][role];
        return region==null?0:width*region.height()/region.width();
    }
    float tailHalf(int col,float width){
        return .5f*Math.min(width,noteHeight(col,SkinPack.TAIL,width));
    }
    float half(int col,float w,float max){
        Bitmap b=lanes[col][0];
        Rect region=crop[col][0];
        return Math.min(max,Math.max(1,w*.5f*(region==null?b.getHeight():region.height())/b.getWidth()));
    }
}
