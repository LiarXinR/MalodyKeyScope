package app.keyscope.rhythm;

import java.io.*;
import java.util.*;
import java.util.zip.CRC32;

/** App-private, disposable results only. Bump FORMAT when estimator semantics change. */
final class RatingStore {
    private static final int FORMAT=3, MAX_FILES=2048, MAX_SIZE=4096;
    private final File root;
    private int writes;
    RatingStore(File dir){root=new File(dir,"keyscope-ratings");}
    private File file(String hash,String key){
        if(hash==null || !hash.matches("[0-9a-fA-F]{32}")) return null;
        return new File(root,FORMAT+"-"+hash+"-"+key.replace('/','_')+".bin");
    }
    synchronized Rating get(String hash,String key){
        File f=file(hash,key);
        if(f==null) return null;
        try {
            long length=f.length();
            if(length<8 || length>MAX_SIZE) return null;
            byte[] data=new byte[(int)length-4];
            try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(f)))){
                in.readFully(data);
                CRC32 crc=new CRC32();crc.update(data);
                if((int)crc.getValue()!=in.readInt() || in.read()!=-1) return null;
            }
            DataInputStream in=new DataInputStream(new ByteArrayInputStream(data));
            if(!f.getName().equals(in.readUTF())) return null;
            Rating r=new Rating(in.readDouble(),in.readUTF(),in.readUTF(),in.readUTF());
            r.numeric=in.readDouble();r.lnStar=in.readDouble();r.vibro=in.readBoolean();
            r.sv=in.readBoolean();r.composition=in.readUTF();
            if(in.readBoolean()){
                r.curve=new float[128];
                for(int i=0;i<128;i++) r.curve[i]=in.readFloat();
            }
            if(in.available()!=0 || !Double.isFinite(r.star)) return null;
            if(System.currentTimeMillis()-f.lastModified()>86400000L) f.setLastModified(System.currentTimeMillis());
            return r;
        } catch(IOException | SecurityException ignored){return null;}
    }
    synchronized void put(String hash,String key,Rating r){
        File f=file(hash,key);
        if(f==null || !Double.isFinite(r.star)) return;
        File tmp=null;
        try {
            if(!root.isDirectory() && !root.mkdirs()) return;
            ByteArrayOutputStream data=new ByteArrayOutputStream();
            DataOutputStream out=new DataOutputStream(data);
            out.writeUTF(f.getName());out.writeDouble(r.star);out.writeUTF(r.rank);
            out.writeUTF(r.model);out.writeUTF(r.patterns);
            out.writeDouble(r.numeric);out.writeDouble(r.lnStar);out.writeBoolean(r.vibro);
            out.writeBoolean(r.sv);out.writeUTF(r.composition);
            boolean curve=r.curve!=null && r.curve.length==128;
            out.writeBoolean(curve);
            if(curve) for(float v:r.curve) out.writeFloat(v);
            if(data.size()+4>MAX_SIZE) return;
            CRC32 crc=new CRC32();crc.update(data.toByteArray());out.writeInt((int)crc.getValue());
            tmp=File.createTempFile("rating-",".tmp",root);
            try(FileOutputStream stream=new FileOutputStream(tmp)){data.writeTo(stream);}
            if(!tmp.renameTo(f)) return;
            tmp=null;
            if((writes++ & 63)==0){
                File[] files=root.listFiles((dir,name)->name.endsWith(".bin"));
                if(files!=null && files.length>MAX_FILES){
                    Map<File,Long> dates=new HashMap<>();
                    for(File entry:files) dates.put(entry,entry.lastModified());
                    Arrays.sort(files,Comparator.comparingLong(dates::get));
                    for(int i=0;i<files.length-MAX_FILES;i++) files[i].delete();
                }
            }
        } catch(IOException | SecurityException ignored){
            // Storage pressure must never prevent a live estimate.
        } finally {if(tmp!=null) tmp.delete();}
    }
}
