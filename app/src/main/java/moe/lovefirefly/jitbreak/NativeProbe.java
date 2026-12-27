package moe.lovefirefly.jitbreak;

public final class NativeProbe {
    static {
        System.loadLibrary("jitbreak");
    }

    private NativeProbe() {
    }

    public static native boolean isKernelSuLoaded();

    public static native int runExploit(String certPath, String koPath, String ksudPath, String logPath);

    public static native int reapChild(int pid);
}
