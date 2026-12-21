package app.keyscope.rhythm;

/** The native adapter checks actual scene, chart and path signatures at runtime. */
final class GameSupport {
    // Only these status codes cross processes. Never send chart names or paths.
    static final int CONNECTED=1, MATCHED=2, NO_FILE=3, NO_READER=4, NO_SELECTION=5, DOWNLOAD=6;
    static int selection(String status){
        switch(status){
            case "matched": case "room matched": return MATCHED;
            case "unmatched path": case "room missing": return NO_FILE;
            case "room download": return DOWNLOAD;
            case "pending": case "closed": case "room lookup": return 0;
            default: return NO_SELECTION;
        }
    }
    static String message(int code){
        switch(code){
            case CONNECTED: return "已连接游戏，等待选谱";
            case MATCHED: return "已匹配选中的难度";
            case NO_FILE: return "未匹配到本地谱面，请确认已下载或刷新谱库";
            case NO_READER: return "无法读取游戏场景，请重启游戏后重试";
            case NO_SELECTION: return "已连接游戏，但未能读取选中的谱面";
            case DOWNLOAD: return "等待下载房间谱面";
            default: return "暂无识别记录，请重启游戏并进入歌曲详情";
        }
    }
}
