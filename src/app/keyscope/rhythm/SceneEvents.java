package app.keyscope.rhythm;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import static app.keyscope.rhythm.CardState.Scene;

/** Parse specific Unity transitions. A chart read, a preview or a load is
 * not a gameplay event. Never retain or print the source line here. */
final class SceneEvents {
    private static final Pattern METHOD=Pattern.compile(
        "^\\s*(?:at\\s+)?Malody\\.(Play\\.ChartPlayer|Scene\\.Scene(?:Song|Inventory|Chart|Result|Play|Replay|Room|Lobby|Home))"+
        "[.:](Play|Start|OnEnable|Show)\\s*\\(");
    private static final Pattern TARGET=Pattern.compile(
        "\\b(?:ToScene|ChangeScene|SceneChanging)\\s*(?:target\\s*=|[:=(]|->)\\s*"+
        "(Song|Inventory|Play|Replay|Result|Room|Lobby|Home)(?=$|[);,\\s])");

    static Scene parse(String line) {
        Matcher m=METHOD.matcher(line);
        if(m.find()) {
            String owner=m.group(1), call=m.group(2);
            if(owner.equals("Play.ChartPlayer")) return call.equals("Play")?Scene.PLAY:Scene.OTHER;
            if(owner.equals("Scene.SceneChart")) return call.equals("Show")?Scene.SELECTION:Scene.OTHER;
            if(call.equals("Start") || call.equals("OnEnable"))
                return named(owner.substring("Scene.Scene".length()));
        }
        m=TARGET.matcher(line);
        return m.find()?named(m.group(1)):Scene.OTHER;
    }

    static Scene named(String name) {
        switch(name) {
            case "Play": return Scene.PLAY;
            case "Replay": return Scene.REPLAY;
            case "Song": case "Inventory": return Scene.SELECTION;
            case "Result": return Scene.RESULT;
            case "Room": return Scene.ROOM;
            case "Lobby": case "Home": return Scene.HOME;
            default: return Scene.OTHER;
        }
    }
}
