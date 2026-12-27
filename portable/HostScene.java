package app.keyscope.host;

/** Stable v1 scene reader declarations. The implementation ships in KeyScope. */
public final class HostScene {
    public static native int readScene();
    public static native String readSelectedPath(int source);
    public static native int readRate();
    public static native String readReplay(int source);
    public static native String readReplayClock();
}
