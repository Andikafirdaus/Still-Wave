package android.util;

/**
 * Stub android.util.Log untuk unit test JVM.
 * android.util.Log tidak tersedia di JVM; semua call menjadi no-op.
 * Ini mengizinkan analyzeCurveForTest yang memanggil Log.d() tanpa crash.
 */
public class Log {
    private Log() {}

    public static int d(String tag, String msg) { return 0; }
    public static int w(String tag, String msg) { return 0; }
    public static int w(String tag, String msg, Throwable tr) { return 0; }
    public static int e(String tag, String msg) { return 0; }
    public static int e(String tag, String msg, Throwable tr) { return 0; }
    public static int i(String tag, String msg) { return 0; }
    public static int v(String tag, String msg) { return 0; }
}
