package app.keyscope.rhythm;

import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.nio.charset.StandardCharsets;

/** Read only the Key-mode image references in info.asm. Never unpack or execute a skin. */
final class SkinPack implements Closeable {
    static final int TAP=0,HEAD=1,BODY=2,TAIL=3;
    final String title,creator;
    final int keys;
    final List<String[][]> styles=new ArrayList<>();
    private int preferred;
    private int mixed=-1;
    String styleTitle(int index){
        if(index==mixed)return title+"  ·  游戏组合";
        return title+(styles.size()>1?"  ·  样式 "+(index+1):"");
    }
    int style(String choice){
        if(choice!=null)for(int i=0;i<styles.size();i++)if(styleTitle(i).equals(choice))return i;
        return preferred;
    }
    private final ZipFile zip;
    private final Map<String,File> local=new HashMap<>();
    private byte[] config;
    // A skin editor can replace the file in place without changing its
    // timestamp or size. Cache based on the descriptor bytes, not mtime.
    static byte[] descriptor(File folder)throws IOException{
        return read(new File(folder,"info.asm"),1<<20);
    }
    byte[] descriptor(){return config;}
    private final Map<String,ZipEntry> entries=new HashMap<>();
    private String prefix="";
    static void check(boolean ok,String reason)throws IOException{if(!ok)throw new IOException(reason);}
    static void copy(InputStream in,OutputStream out,int limit)throws IOException{
        byte[] block=new byte[16384];
        for(int n;(n=in.read(block))!=-1;){
            check(n>0&&(limit-=n)>=0,"皮肤文件过大或内容异常");
            out.write(block,0,n);
        }
    }
    private byte[] bytes(ZipEntry z,int limit)throws IOException{
        check(z!=null&&z.getSize()>0&&z.getSize()<=limit,"皮肤缺少文件或文件过大");
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try(InputStream in=zip.getInputStream(z)){copy(in,out,limit);}
        byte[] value=out.toByteArray();
        CRC32 crc=new CRC32();crc.update(value);
        check(z.getCrc()==crc.getValue(),"皮肤文件已损坏");return value;
    }
    private static byte[] read(File f,int limit)throws IOException{
        check(f!=null&&f.isFile()&&f.getCanonicalFile().equals(f.getAbsoluteFile())&&f.length()>0&&f.length()<=limit,"皮肤资源不可用");
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try(InputStream in=new FileInputStream(f)){copy(in,out,limit);}
        return out.toByteArray();
    }
    byte[] image(String name)throws IOException{return zip==null?read(local.get(name),8<<20):bytes(entries.get(prefix+name),8<<20);}
    // Transfer only images referenced by playable lanes. No scripts, audio or decoration.
    void exportNotes(OutputStream sink)throws IOException{
        Set<String> names=new TreeSet<>();
        for(String[][] style:styles)for(String[] lane:style)for(String name:lane)if(name!=null)names.add(name);
        try(ZipOutputStream out=new ZipOutputStream(new FilterOutputStream(sink){
            public void write(byte[] b,int off,int len)throws IOException{out.write(b,off,len);}
            public void close()throws IOException{flush();}
        })){
            out.setLevel(0);
            int left=60<<20;
            names.add("info.asm");
            for(String name:names){
                byte[] bytes=name.equals("info.asm")?config:image(name);
                check((left-=bytes.length)>=0,"音符贴图过大");
                ZipEntry entry=new ZipEntry(name);entry.setTime(946684800000L);
                out.putNextEntry(entry);out.write(bytes);out.closeEntry();
            }
        }
    }
    private String path(String name){
        name=name.toLowerCase(Locale.ROOT);
        if(name.isEmpty()||name.contains("..")||name.startsWith("/")||name.contains("\\")||
            !(name.endsWith(".png")||name.endsWith(".jpg")||name.endsWith(".webp")))return null;
        return (zip==null?local.containsKey(name):entries.containsKey(prefix+name))?name:null;
    }
    SkinPack(File f)throws IOException{
        boolean folder=f.isDirectory();
        check(folder||(f.length()>0&&f.length()<=(64L<<20)),"皮肤包最大 64 MiB");
        zip=folder?null:new ZipFile(f);
        try{
            if(folder){
                config=descriptor(f);
                File[] files=f.listFiles();
                check(files!=null&&files.length<=4096,"皮肤目录不可用");
                for(File file:files){
                    String name=file.getName().toLowerCase(Locale.ROOT);
                    if(name.endsWith(".png")||name.endsWith(".jpg")||name.endsWith(".webp"))
                        local.put(name,file);
                }
            }else{
            check(zip.size()<=4096,"皮肤包文件过多");
            boolean found=false;
            for(Enumeration<? extends ZipEntry> it=zip.entries();it.hasMoreElements();){
                ZipEntry e=it.nextElement();if(e.isDirectory())continue;
                String name=e.getName().toLowerCase(Locale.ROOT);
                check(name.length()<=512&&entries.put(name,e)==null,"皮肤内的文件名重复或过长");
                if(name.equals("info.asm")||name.endsWith("/info.asm")){
                    check(!found,"一次请导入一份皮肤");
                    found=true;prefix=name.substring(0,name.length()-8);
                }
            }
            check(found,"请选择包含 info.asm 的 Malody V Key 皮肤");
            config=bytes(entries.get(prefix+"info.asm"),1<<20);
            }
            Fields root=new Fields(config);
            Fields info=root.child(1);
            title=info.text(1);creator=info.text(3);
            keys=info.child(7).integer(4);
            check(keys>=1&&keys<=18&&!title.isEmpty()&&title.length()<=120&&creator.length()<=120,"无法识别皮肤名称或键数");
            int[][] next=new int[2][keys];
            // Retain the original variant order for manual choices. The editor
            // can enable tap and hold elements independently, even per lane.
            String[][] active=new String[keys][4];
            int[][] priority=new int[2][keys];
            for(byte[] obj:root.all(3)){
                Fields item=new Fields(obj);
                int kind=item.integer(2);
                if(item.integer(1)!=1||(kind!=6&&kind!=7))continue;
                int col=item.child(4).integer(3);
                if(col<0||col>keys)continue;
                List<byte[]> refs=item.child(11).all(1);
                String[] names=new String[3];
                for(int n=0;n<Math.min(3,refs.size());n++)names[n]=path(new Fields(refs.get(n)).text(1));
                if(kind==7?names[0]==null:names[0]==null&&names[1]==null)continue;
                boolean enabled=item.child(3).integer(6)==0;
                int weight=col==0?1:2;
                for(int lane=0;lane<keys;lane++){
                    if(col!=0&&col!=lane+1)continue;
                    if(enabled&&weight>priority[kind-6][lane]){
                        priority[kind-6][lane]=weight;
                        if(kind==7)active[lane][TAP]=names[0];
                        else System.arraycopy(names,0,active[lane],HEAD,3);
                    }
                    int variant=next[kind-6][lane]++;
                    if(variant>=8)continue;
                    while(styles.size()<=variant)styles.add(new String[keys][4]);
                    String[] laneImages=styles.get(variant)[lane];
                    if(kind==7)laneImages[TAP]=names[0];
                    else System.arraycopy(names,0,laneImages,HEAD,3);
                }
            }
            styles.removeIf(set->{for(String[] lane:set)if(lane[TAP]==null)return true;return false;});
            // Some scripted skins have no active static tap on one or more
            // lanes. Retain the first usable static tap on those lanes only.
            for(int lane=0;lane<keys;lane++){
                if(active[lane][TAP]==null&&!styles.isEmpty())active[lane][TAP]=styles.get(0)[lane][TAP];
                check(active[lane][TAP]!=null,"未找到与键数匹配的单点贴图");
            }
            for(int i=0;i<styles.size();i++)if(Arrays.deepEquals(styles.get(i),active)){
                preferred=i;return;
            }
            preferred=styles.size();
            if(preferred>0)mixed=preferred;
            styles.add(active);
        }catch(Exception e){
            close();
            if(e instanceof IOException)throw (IOException)e;
            throw new IOException("皮肤格式无法识别",e);
        }
    }
    @Override public void close()throws IOException{if(zip!=null)zip.close();}

    // Bounded protobuf reader. Decode only the known fields, ignoring unrelated decorations.
    private static final class Fields{
        final byte[] b;
        int i;
        final Map<Integer,Integer> numbers=new HashMap<>();
        final Map<Integer,List<byte[]>> fields=new HashMap<>();
        private int number()throws IOException{
            int n=0;
            for(int s=0;s<=63;s+=7){
                check(i<b.length,"皮肤配置不完整");int c=b[i++]&255;
                if(s<32)n|=(c&127)<<s;
                if(c<128)return n;
            }
            throw new IOException("无效的皮肤配置");
        }
        Fields(byte[] data)throws IOException{
            b=data;
            for(int count=0;i<b.length;count++){
                check(count<8192,"皮肤配置过大");
                int code=number(),k=code>>>3;
                switch(code&7){
                    case 0:numbers.put(k,number());break;
                    case 1:i+=8;break;
                    case 5:i+=4;break;
                    case 2:
                        int len=number();
                        check(len>=0&&len<=b.length-i,"皮肤配置不完整");
                        fields.computeIfAbsent(k,a->new ArrayList<>()).add(Arrays.copyOfRange(b,i,i+len));
                        i+=len;break;
                    default:throw new IOException("无法识别皮肤配置");
                }
                check(i<=b.length,"皮肤配置不完整");
            }
        }
        int integer(int n){return numbers.getOrDefault(n,0);}
        List<byte[]> all(int n){return fields.getOrDefault(n,Collections.emptyList());}
        byte[] first(int n){return all(n).isEmpty()?new byte[0]:all(n).get(0);}
        Fields child(int n)throws IOException{return new Fields(first(n));}
        String text(int n){return new String(first(n),StandardCharsets.UTF_8).replaceAll("\\p{Cc}","").trim();}
    }
}
