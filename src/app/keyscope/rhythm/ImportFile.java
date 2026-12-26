package app.keyscope.rhythm;

import java.io.*;
import java.util.Locale;

/** Validate document metadata before opening the stream. */
final class ImportFile {
    static void check(String name,long size,boolean replay) throws IOException {
        String value=name==null?"":name.toLowerCase(Locale.ROOT);
        Chart.require(replay?value.endsWith(".mrv"):value.endsWith(".mc") || value.endsWith(".osu"),
                replay?"请选择 .mrv 回放文件":"请选择 .mc 或 .osu 谱面文件");
        Chart.require(size!=0,"所选文件为空");
        if(replay) Chart.require(size<=Replay.LIMIT,Replay.TOO_LARGE);
        else if(size>Chart.LIMIT) throw new Chart.TooLarge();
    }
    static byte[] read(InputStream stream,boolean replay,long size) throws IOException {
        if(stream==null) throw new IOException("无法打开所选文件");
        try(BufferedInputStream in=new BufferedInputStream(stream)) {
            in.mark(4);
            if(in.read()=='P' && in.read()=='K' && in.read()==3 && in.read()==4)
                throw new IOException("不能导入 APK 或 ZIP 压缩包");
            in.reset();
            return replay?Replay.read(in,size):Chart.read(in);
        }
    }
}
