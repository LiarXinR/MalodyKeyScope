package app.keyscope.rhythm;

import java.nio.file.*;
import java.util.*;
import static java.nio.file.StandardOpenOption.*;
import static app.keyscope.rhythm.CardState.Scene.*;

public class SceneLogTest {
    public static void main(String[] args) throws Exception {
        Path dir=Files.createTempDirectory(Paths.get("build/checks"),"events-");
        String name="20261219_2133.log";
        Path file=dir.resolve(name);
        Files.writeString(file,"Malody.Play.ChartPlayer.Play ()\n");
        List<CardState.Scene> events=new ArrayList<>();
        SceneLog log=new SceneLog(dir.toFile(),events::add);
        log.baseline();
        log.changed(name);
        if(!events.isEmpty()) throw new AssertionError("replayed previous session");
        Files.writeString(file,String.join("\r\n",
            "Malody.Scene.SceneChartLoader.Open (Malody.Chart.isc song) (at <0000>:0)",
            "Malody.Scene.SceneChartLoader.Load (System.Int32 version) (at <0000>:0)",
            "Malody.Scene.SceneChart:mlb()",
            "Malody.Scene.SceneChart:Fill(isc)",
            "Malody.Scene.SceneChart:Show(isc)",
            "Malody.Scene.SceneSong.Start () (at <0000>:0)",
            "Malody.Scene.SceneSong:Start()",
            "Malody.Scene.SceneChart.Show (Malody.Chart.isc song) (at <0000>:0)",
            "Malody.Play.ChartPlayer.Load (song)",
            "PreviewPlay", "ToScene(PlayPreview)", "Malody.Play.ChartPlayer.PlayPreview()",
            "Malody.Play.ChartPlayer:Pl"),APPEND);
        log.changed(name);
        if(!events.equals(Arrays.asList(SELECTION,SELECTION,SELECTION,SELECTION))) throw new AssertionError(events);
        events.clear();
        Files.writeString(file,"ay()\n",APPEND);
        log.changed(name);
        log.changed(name);
        if(!events.equals(Arrays.asList(PLAY))) throw new AssertionError(events);
        Files.writeString(file,"Malody.Scene.SceneResult.OnEnable ()\n",TRUNCATE_EXISTING);
        log.changed(name);
        Files.writeString(dir.resolve("20261219_2140.log"),"SceneChanging target=Play; previous=Song\nToScene(Inventory)\n");
        log.changed("20261219_2140.log");
        log.changed("../20261219_2140.log");
        Files.writeString(dir.resolve("unrelated.log"),"ToScene(Play)\n");
        log.changed("unrelated.log");
        if(!events.equals(Arrays.asList(PLAY,RESULT,PLAY,SELECTION))) throw new AssertionError(events);
        System.out.println("PASS: device selection samples, synthetic play, return, partial lines, rotation and no stale data");
    }
}
