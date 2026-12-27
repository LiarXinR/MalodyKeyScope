package app.keyscope.rhythm;

import java.io.*;
import java.util.concurrent.TimeoutException;

/** Fixed categories only. Exception text, filenames and raw traces never enter the event buffer. */
enum Issue {
    PERMISSION("权限不足"),TIMEOUT("连接超时"),BUSY("游戏仍在运行"),DISCONNECT("游戏或服务连接中断"),
    STORAGE("存储空间不足"),ARCHIVE("备份格式或完整性异常"),PAUSE("暂停恢复记录无法核对"),
    MISMATCH("谱面或判定不匹配"),LIMIT("文件过大"),FORMAT("回放格式或模式不支持"),
    TRUNCATED("记录不完整"),FILE("文件不存在或不可访问"),IO("文件读写或校验失败"),
    LINKAGE("组件不兼容"),OTHER("未分类错误");
    final String text;
    Issue(String s){text=s;}
    static Issue classify(Throwable e){
        if(e instanceof SecurityException)return PERMISSION;
        if(e instanceof TimeoutException)return TIMEOUT;
        if(e instanceof LinkageError)return LINKAGE;
        if(e instanceof FileNotFoundException)return FILE;
        if(e instanceof EOFException)return TRUNCATED;
        if(e instanceof java.util.zip.ZipException)return ARCHIVE;
        String s=e.getMessage();if(s==null)s="";
        if(s.contains("暂停")||s.contains("倒退"))return PAUSE;
        if(s.contains("强行停止"))return BUSY;
        if(s.contains("超时"))return TIMEOUT;
        if(s.contains("空间不足")||s.contains("ENOSPC"))return STORAGE;
        if(s.contains("权限")||s.contains("授权")||s.contains("EACCES"))return PERMISSION;
        if(s.contains("断开")||s.contains("联动中断")||s.contains("连接游戏"))return DISCONNECT;
        if(s.contains("上限")||s.contains("过大")||s.contains("MiB"))return LIMIT;
        if(s.contains("备份")||s.contains("来源发生变化")||s.contains("文件数不符")||s.contains("暂存回读"))return ARCHIVE;
        if(s.contains("谱面")||s.contains("原谱")||s.contains("判定")||s.contains("配谱"))return MISMATCH;
        if(s.contains("回放")||s.contains("记录序号"))return FORMAT;
        return e instanceof IOException?IO:OTHER;
    }
    enum Area {
        GAME_RESULT("游戏结算"),GAME_REPLAY("游戏回放"),HISTORY("历史成绩"),MATCH("回放匹配"),
        IMPORT("回放导入"),SCORE("回放换算"),CHART("谱面预览"),TOOLS("本机工具"),
        SAVE("备份"),CHECK("校验"),RESTORE("恢复"),BUILD("制作副本");
        final String text;
        Area(String s){text=s;}
    }
}
