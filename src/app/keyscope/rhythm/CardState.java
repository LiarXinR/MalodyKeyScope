package app.keyscope.rhythm;

/** A gameplay transition masks the user's preference without changing it. */
final class CardState {
    enum ViewMode { BADGE, CARD, HIDDEN }
    enum Scene { OTHER, SELECTION, PLAY, RESULT, HOME, ROOM, REPLAY }

    private ViewMode preference = ViewMode.BADGE;
    private boolean playing;
    private boolean inDetail;

    ViewMode visible() { return playing ? ViewMode.HIDDEN : preference; }
    boolean playing() { return playing; }

    void select(ViewMode choice) {
        if (playing) return;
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
