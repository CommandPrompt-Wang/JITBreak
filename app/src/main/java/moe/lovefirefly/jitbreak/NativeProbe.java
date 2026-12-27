package moe.lovefirefly.jitbreak;

public final class NativeProbe {
    static {
        System.loadLibrary("jitbreak");
    }

    private NativeProbe() {
    }

    public static native boolean isKernelSuLoaded();

    public static native int runExploit(String certPath, String koPath, String ksudPath, String logPath,
            String managerPkg, String managerCertLen, String managerCertSha);

    public static native int reapChild(int pid);
}
