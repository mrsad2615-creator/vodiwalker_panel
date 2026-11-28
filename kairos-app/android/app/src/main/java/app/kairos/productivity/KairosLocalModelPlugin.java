package app.kairos.productivity;

import android.content.res.AssetFileDescriptor;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** An isolated, optional on-device text generator. It has no tools or database access. */
@CapacitorPlugin(name = "KairosLocalModel")
public class KairosLocalModelPlugin extends Plugin {
    private static final String MODEL_HASH = "4553e20544d2667785db4e48b5556d02e70989234be5853b8bf200d65381d701";
    private static final String ASSET = "local_model/model.gguf";
    private static final long MODEL_SIZE_LIMIT = 380_000_000L;
    private static final boolean AVAILABLE;
    static {
        boolean loaded;
        try { System.loadLibrary("kairos_local_model"); loaded = true; }
        catch (LinkageError error) { loaded = false; }
        AVAILABLE = loaded;
    }
    private static native byte[] generateNative(int fd, long offset, byte[] prompt);
    private static native void cancelNative();
    private static native void resetNative();
    private static native void releaseNative();

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean busy = new AtomicBoolean(false);
    private static final AtomicBoolean cancelled = new AtomicBoolean(false);
    // The bundled asset is immutable for this installed process.
    private static volatile boolean verified;

    @PluginMethod public void status(PluginCall call) {
        boolean asset = false;
        if (AVAILABLE) {
            try (InputStream ignored = getContext().getAssets().open(ASSET)) { asset = true; }
            catch (Exception ignored) { }
        }
        JSObject result = new JSObject(); result.put("available", AVAILABLE && asset); call.resolve(result);
    }

    @PluginMethod public void generate(PluginCall call) {
        String input = call.getString("text", "").trim();
        if (!AVAILABLE) { call.reject("model_unavailable"); return; }
        if (input.isEmpty() || input.length() > 800) { call.reject("invalid_prompt"); return; }
        if (!busy.compareAndSet(false, true)) { call.reject("model_busy"); return; }
        cancelled.set(false);
        resetNative();
        // No conversation delimiters from user input may become role tokens.
        String safe = input.replace("<|", "‹|").replace("|>", "|›");
        String prompt = "<|im_start|>system\nتو دستیار کایروس هستی. درباره برنامه‌ریزی، تمرکز و عادت‌ها کوتاه و به فارسی راهنمایی کن. به اطلاعات برنامه یا ابزار دسترسی نداری و کاری را اجرا نمی‌کنی. /no_think<|im_end|>\n"
                + "<|im_start|>user\n" + safe + "<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n";
        executor.execute(() -> {
            try {
                verifyModel();
                if (cancelled.get()) throw new IllegalStateException("cancelled");
                byte[] result;
                try (AssetFileDescriptor asset = getContext().getAssets().openFd(ASSET)) {
                    result = generateNative(asset.getParcelFileDescriptor().getFd(), asset.getStartOffset(), prompt.getBytes(StandardCharsets.UTF_8));
                }
                if (cancelled.get()) throw new IllegalStateException("cancelled");
                String text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(result)).toString().trim();
                if (text.isEmpty()) throw new IllegalStateException("empty_response");
                JSObject data = new JSObject(); data.put("text", text); call.resolve(data);
            } catch (Exception | LinkageError error) {
                call.reject(cancelled.get() ? "cancelled" : "local_model_failed");
            } finally { busy.set(false); }
        });
    }

    @PluginMethod public void cancel(PluginCall call) {
        cancelled.set(true);
        if (AVAILABLE) cancelNative();
        call.resolve();
    }

    private void cancelAndRelease() {
        cancelled.set(true);
        if (AVAILABLE) {
            cancelNative();
            // Serial execution prevents freeing a model that native inference uses.
            executor.execute(KairosLocalModelPlugin::releaseNative);
        }
    }

    @PluginMethod public void release(PluginCall call) {
        cancelAndRelease();
        call.resolve();
    }

    @Override protected void handleOnStop() {
        cancelAndRelease();
        super.handleOnStop();
    }

    @Override protected void handleOnDestroy() {
        cancelAndRelease();
        super.handleOnDestroy();
    }

    private void verifyModel() throws Exception {
        if (verified) return;
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        long size = 0;
        try (InputStream input = getContext().getAssets().open(ASSET)) {
            byte[] buffer = new byte[128 * 1024]; int count;
            while ((count = input.read(buffer)) != -1) {
                if (cancelled.get()) throw new IllegalStateException("cancelled");
                size += count;
                if (size > MODEL_SIZE_LIMIT) throw new IllegalStateException("invalid_model_size");
                digest.update(buffer, 0, count);
            }
        }
        if (!hex(digest.digest()).equals(MODEL_HASH)) throw new IllegalStateException("invalid_model_checksum");
        verified = true;
    }
    private static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) out.append(String.format(java.util.Locale.US, "%02x", b & 0xff));
        return out.toString();
    }
}
