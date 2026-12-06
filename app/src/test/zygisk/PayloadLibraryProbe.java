/** Kept in a separate DEX so System.loadLibrary uses the payload's class loader. */
public final class PayloadLibraryProbe {
    public static void load() {
        System.loadLibrary("androidx.graphics.path");
    }
}
