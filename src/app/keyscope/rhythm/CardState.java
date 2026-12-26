package app.keyscope.rhythm;

/** A gameplay transition masks the user's preference without changing it. */
final class CardState {
    enum ViewMode { BADGE, CARD, HIDDEN }
    enum Scene { OTHER, SELECTION, PLAY, RESULT, HOME, ROOM, REPLAY }

    private ViewMode preference = ViewMode.BADGE;
    private boolean playing;
    private boolean inDetail;
    private volatile boolean multiplayer;
    private boolean roomMasked;

    // Only actual scene changes identify the source of a play. Room details
    // also emit synthetic HOME and SELECTION events for card expansion.
    void source(Scene scene,boolean showRoom){
        if(scene==Scene.ROOM) multiplayer=true;
        if(scene==Scene.SELECTION || scene==Scene.HOME || scene==Scene.REPLAY) multiplayer=false;
        if(scene!=Scene.OTHER) roomMasked=scene==Scene.ROOM && !showRoom;
    }
    boolean multiplayer(){return multiplayer;}
    boolean masked(){return roomMasked;}
    ViewMode visible() { return playing || roomMasked ? ViewMode.HIDDEN : preference; }
    boolean playing() { return playing; }

    void select(ViewMode choice) {
        if (playing || roomMasked) return;
        preference = choice;
    }

    void scene(Scene scene) {
        switch (scene) {
            case PLAY:
            case REPLAY:
                playing = true;
                inDetail = false;
                break;
            case SELECTION:
                if (!inDetail && preference != ViewMode.HIDDEN) preference = ViewMode.CARD;
                inDetail = true;
                playing = false;
                break;
            case ROOM:
            case HOME:
                if (preference != ViewMode.HIDDEN) preference = ViewMode.BADGE;
                inDetail = false;
                playing = false;
                break;
            case RESULT:
                if (playing && preference != ViewMode.HIDDEN) preference = ViewMode.CARD;
                inDetail = false;
                playing = false;
                break;
            case OTHER:
                break;
        }
    }
}
