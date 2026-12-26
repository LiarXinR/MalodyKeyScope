package app.keyscope.rhythm;

import static app.keyscope.rhythm.CardState.Scene.*;
import static app.keyscope.rhythm.CardState.ViewMode.*;

public class CardStateTest {
    static int checks;
    static void expect(CardState state, CardState.ViewMode expected, String why) {
        if (state.visible()!=expected) throw new AssertionError(why+" got "+state.visible());
        checks++;
    }
    public static void main(String[] args) {
        CardState state=new CardState();
        expect(state,BADGE,"launch");
        state.scene(OTHER);
        state.scene(HOME);
        expect(state,BADGE,"login and home");
        state.scene(SELECTION);
        expect(state,CARD,"open selection");
        state.scene(SELECTION);
        state.scene(OTHER);
        expect(state,CARD,"switch chart / preview");
        state.scene(PLAY);
        expect(state,HIDDEN,"start gameplay");
        state.select(CARD);
        state.scene(OTHER);
        state.scene(PLAY);
        expect(state,HIDDEN,"cannot reopen during play / pause / retry");
        state.scene(RESULT);
        expect(state,CARD,"result restores card");
        state.scene(PLAY);
        state.scene(SELECTION);
        expect(state,CARD,"quit directly to song list");
        state.select(BADGE);
        state.scene(SELECTION);
        expect(state,BADGE,"keep collapsed when switching difficulty");
        state.scene(HOME);
        state.scene(SELECTION);
        expect(state,CARD,"re-enter song opens card");
        state.scene(HOME);
        expect(state,BADGE,"close detail even when Unity stays in Song");
        state.scene(ROOM);
        state.scene(SELECTION);
        expect(state,CARD,"room confirmed");
        state.scene(REPLAY);
        expect(state,HIDDEN,"watch replay");
        state.scene(OTHER);
        state.select(CARD);
        expect(state,HIDDEN,"paused replay cannot reopen");
        state.scene(RESULT);
        expect(state,CARD,"playback ends with analysis");
        state.scene(PLAY);
        expect(state,HIDDEN,"also hide the badge");
        state.scene(HOME);
        expect(state,BADGE,"restore badge after quit");
        state.select(HIDDEN);
        state.scene(REPLAY);
        state.scene(RESULT);
        expect(state,HIDDEN,"explicit hide survives replay");
        state.scene(HOME);
        expect(state,HIDDEN,"home respects explicit hide");
        state.scene(SELECTION);
        state.scene(PLAY);
        state.scene(RESULT);
        state.scene(SELECTION);
        expect(state,HIDDEN,"manual hide persists");
        state.select(CARD);
        expect(state,CARD,"manual restore");
        state.source(ROOM,false);state.scene(ROOM);
        state.scene(SELECTION);state.select(CARD);
        expect(state,HIDDEN,"disabled room hides badge and card");
        state.source(OTHER,false);state.source(PLAY,false);state.scene(PLAY);
        if(!state.multiplayer()) throw new AssertionError("lost room during loading");
        state.source(RESULT,false);state.scene(RESULT);
        expect(state,CARD,"independent result");
        state.source(HOME,false);state.scene(HOME);
        if(state.multiplayer()) throw new AssertionError("left room");
        expect(state,BADGE,"home restored");
        System.out.println("PASS: "+checks+" visibility checks");
    }
}
