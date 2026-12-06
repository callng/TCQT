import dalvik.system.BaseDexClassLoader;
import dalvik.system.InMemoryDexClassLoader;
import java.lang.reflect.InvocationTargetException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipFile;

public final class PayloadClassLoaderRegression {
    private static native ClassLoader buildLoader(String apk, String nativeDir);

    public static void main(String[] args) throws Exception {
        System.load(args[0]);
        List<ByteBuffer> dex = new ArrayList<>();
        try (ZipFile zip = new ZipFile(args[1])) {
            for (int i = 1; ; i++) {
                var entry = zip.getEntry(i == 1 ? "classes.dex" : "classes" + i + ".dex");
                if (entry == null) break;
                dex.add(ByteBuffer.wrap(zip.getInputStream(entry).readAllBytes()));
            }
        }
        ClassLoader missingPath = new InMemoryDexClassLoader(
                dex.toArray(new ByteBuffer[0]), ClassLoader.getSystemClassLoader());
        try {
            missingPath.loadClass("PayloadLibraryProbe").getMethod("load").invoke(null);
            throw new AssertionError("Loader without a native search path unexpectedly succeeded");
        } catch (InvocationTargetException expected) {
            if (!(expected.getCause() instanceof UnsatisfiedLinkError)
                    || !expected.getCause().getMessage().contains("libandroidx.graphics.path.so")) {
                throw expected;
            }
            System.out.println("PAYLOAD_MISSING_PATH_REPRODUCED");
        }

        // Exercise the production JNI constructor, not a Java reimplementation.
        ClassLoader loader = buildLoader(args[1], args[2]);
        if (!(loader instanceof InMemoryDexClassLoader)) {
            throw new AssertionError("Production loader construction failed");
        }
        String resolved = ((BaseDexClassLoader) loader).findLibrary("androidx.graphics.path");
        if (!(args[2] + "/libandroidx.graphics.path.so").equals(resolved)) {
            throw new AssertionError("Unexpected library path: " + resolved);
        }
        loader.loadClass("PayloadLibraryProbe").getMethod("load").invoke(null);
        System.out.println("PAYLOAD_CLASS_LOADER_PASS");
    }
}
