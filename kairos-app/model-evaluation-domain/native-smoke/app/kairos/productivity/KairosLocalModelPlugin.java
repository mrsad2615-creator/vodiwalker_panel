package app.kairos.productivity;

import java.io.FileDescriptor;
import java.io.RandomAccessFile;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

/** Desktop JNI smoke test against the GGUF embedded inside the built APK, not a phone test. */
public class KairosLocalModelPlugin {
    static { System.loadLibrary("kairos_local_model"); }
    private static native byte[] generateNative(int fd, long offset, byte[] prompt);
    private static native void cancelNative();
    private static native void resetNative();
    private static native void releaseNative();
    private static final byte[] PROMPT = ("<|im_start|>system\nتو دستیار کایروس هستی. کوتاه و به فارسی راهنمایی کن. /no_think<|im_end|>\n" +
        "<|im_start|>user\nبرای شروع تمرکز چه کنم؟<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n").getBytes(StandardCharsets.UTF_8);

    private static String generate(int fd, long offset) throws Exception {
        resetNative();
        byte[] bytes = generateNative(fd, offset, PROMPT);
        String result = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        if (result.trim().isEmpty()) throw new IllegalStateException("empty response");
        return result;
    }
    public static void main(String[] args) throws Exception {
        try (RandomAccessFile apk = new RandomAccessFile(args[0], "r")) {
            Field field = FileDescriptor.class.getDeclaredField("fd"); field.setAccessible(true);
            int fd = field.getInt(apk.getFD()); long offset = Long.parseLong(args[1]);
            long start = System.nanoTime(); String first = generate(fd, offset);
            long middle = System.nanoTime(); String second = generate(fd, offset);
            long finish = System.nanoTime();
            System.out.printf("first=%.2fs cached=%.2fs lengths=%d/%d%n",
                (middle-start)/1e9, (finish-middle)/1e9, first.length(), second.length());
            resetNative();
            AtomicReference<Throwable> problem = new AtomicReference<>();
            Thread worker = new Thread(() -> {
                try { generateNative(fd, offset, PROMPT); problem.set(new AssertionError("cancellation was ignored")); }
                catch (IllegalStateException expected) {
                    if (!"cancelled".equals(expected.getMessage())) problem.set(expected);
                } catch (Throwable failure) { problem.set(failure); }
            });
            worker.start(); Thread.sleep(50); cancelNative(); worker.join(30000);
            if (worker.isAlive()) throw new AssertionError("cancel timed out");
            if (problem.get() != null) throw new AssertionError("cancellation failed", problem.get());
            releaseNative();
            if (generate(fd, offset).isEmpty()) throw new AssertionError("reload failed");
            releaseNative();
        }
        System.out.println("Native JNI load, cached inference, cancellation and reload smoke passed; output quality NOT assessed.");
    }
}
