package app.morphe.extension.youtube.patches;

import android.os.Handler;
import android.util.Log;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/**
 * Adds Ibrahim's bundled VideoLAN dav1d renderer to YouTube's existing ExoPlayer renderer array.
 *
 * This bridge deliberately uses reflection at the boundary. YouTube ships a host-owned and
 * partially obfuscated Media3 implementation, so a compile-time dependency on every host API
 * class could turn an optional decoder mismatch into a startup crash. The hook is only called
 * after the host has returned its actual Renderer[] from RenderersFactory.createRenderers().
 */
public final class IbrahimDav1dRendererFactory {
    private static final String TAG = "IbrahimAV1Bridge";
    private static final String DAV1D_LIBRARY =
            "androidx.media3.decoder.av1.Dav1dLibrary";
    private static final String DAV1D_RENDERER =
            "androidx.media3.decoder.av1.Libdav1dVideoRenderer";
    private static final String VIDEO_LISTENER =
            "androidx.media3.exoplayer.video.VideoRendererEventListener";

    // Media3 C.TRACK_TYPE_VIDEO is stable at value 2.
    private static final int TRACK_TYPE_VIDEO = 2;

    private static volatile String status = "Waiting for ExoPlayer renderer creation";
    private static volatile long decoderCreationCount;
    private static volatile long renderedFrameCount;

    private IbrahimDav1dRendererFactory() {}

    /**
     * Check the app-bundled dav1d bridge, not Android's MediaCodec registry.
     * This is used by YouTube's default codec policy before it decides whether AV1
     * should be offered to the track selector.
     */
    public static boolean isAvailable() {
        try {
            ClassLoader loader = IbrahimDav1dRendererFactory.class.getClassLoader();
            Class<?> libraryClass = Class.forName(DAV1D_LIBRARY, true, loader);
            Object available = libraryClass.getMethod("isAvailable").invoke(null);
            boolean result = Boolean.TRUE.equals(available);
            if (result) {
                setStatus("Ibrahim bundled VideoLAN dav1d is available");
            } else {
                setStatus("Ibrahim bundled VideoLAN dav1d JNI is unavailable");
            }
            return result;
        } catch (Throwable error) {
            setStatus("Ibrahim dav1d unavailable: " + error.getClass().getSimpleName());
            Log.w(TAG, status, error);
            return false;
        }
    }

    /**
     * Insert the dav1d renderer immediately before the first existing video renderer.
     * Returns the exact original array on any ABI, class-loading, or native-library failure.
     */
    public static Object inject(Object renderersObject) {
        if (renderersObject == null || !renderersObject.getClass().isArray()) {
            setStatus("Skipped: ExoPlayer did not return a renderer array");
            return renderersObject;
        }

        try {
            ClassLoader loader = renderersObject.getClass().getClassLoader();
            Class<?> rendererType = renderersObject.getClass().getComponentType();
            int length = Array.getLength(renderersObject);

            if (rendererType == null || length == 0) {
                setStatus("Skipped: empty renderer array");
                return renderersObject;
            }

            Class<?> rendererClass = Class.forName(DAV1D_RENDERER, true, loader);
            if (!rendererType.isAssignableFrom(rendererClass)) {
                setStatus("Skipped: bundled renderer does not implement the host Renderer interface");
                return renderersObject;
            }

            // Do not inject twice if YouTube recreates or wraps an already-augmented array.
            for (int i = 0; i < length; i++) {
                Object current = Array.get(renderersObject, i);
                if (current != null && rendererClass.isInstance(current)) {
                    setStatus("Renderer already registered");
                    return renderersObject;
                }
            }

            Class<?> libraryClass = Class.forName(DAV1D_LIBRARY, true, loader);
            Object available = libraryClass.getMethod("isAvailable").invoke(null);
            if (!(available instanceof Boolean) || !((Boolean) available)) {
                setStatus("Skipped: bundled dav1d JNI library is unavailable");
                return renderersObject;
            }

            Method getTrackType = rendererType.getMethod("getTrackType");
            int firstVideoRenderer = -1;
            for (int i = 0; i < length; i++) {
                Object current = Array.get(renderersObject, i);
                if (current == null) continue;

                Object trackType = getTrackType.invoke(current);
                if (trackType instanceof Number &&
                        ((Number) trackType).intValue() == TRACK_TYPE_VIDEO) {
                    firstVideoRenderer = i;
                    break;
                }
            }

            if (firstVideoRenderer < 0) {
                setStatus("Skipped: no existing video renderer found");
                return renderersObject;
            }

            Class<?> listenerClass = Class.forName(VIDEO_LISTENER, false, loader);
            Constructor<?> constructor = rendererClass.getConstructor(
                    long.class, Handler.class, listenerClass, int.class);

            // A null listener is supported by Media3's DecoderVideoRenderer event dispatcher.
            Object dav1dRenderer = constructor.newInstance(
                    Long.valueOf(5_000L), null, null, Integer.valueOf(50));

            Object augmented = Array.newInstance(rendererType, length + 1);
            for (int i = 0, target = 0; i < length; i++, target++) {
                if (target == firstVideoRenderer) {
                    Array.set(augmented, target++, dav1dRenderer);
                }
                Array.set(augmented, target, Array.get(renderersObject, i));
            }

            setStatus("dav1d renderer inserted before YouTube's platform video renderer");
            Log.i(TAG, status + "; originalRenderers=" + length +
                    "; augmentedRenderers=" + (length + 1));
            return augmented;
        } catch (Throwable error) {
            // Keep YouTube's native renderer array intact when this optional bridge is incompatible.
            String detail = error.getClass().getSimpleName();
            if (error.getMessage() != null && !error.getMessage().isEmpty()) {
                detail += ": " + error.getMessage();
            }
            setStatus("Injection skipped safely: " + detail);
            Log.e(TAG, status, error);
            return renderersObject;
        }
    }

    /** Called only after a libdav1d decoder instance was successfully created. */
    public static void onDecoderCreated() {
        decoderCreationCount++;
        setStatus("libdav1d decoder initialized; waiting for first rendered frame");
        Log.i(TAG, status + "; creations=" + decoderCreationCount);
    }

    /** Called only after a decoded frame was successfully submitted to YouTube's output Surface. */
    public static void onFrameRendered() {
        long frames = ++renderedFrameCount;
        if (frames == 1L || frames % 120L == 0L) {
            setStatus("DAV1D ACTIVE; renderedFrames=" + frames);
            Log.i(TAG, status);
        }
    }

    public static String getStatus() {
        return status;
    }

    public static long getDecoderCreationCount() {
        return decoderCreationCount;
    }

    public static long getRenderedFrameCount() {
        return renderedFrameCount;
    }

    private static void setStatus(String newStatus) {
        status = newStatus;
    }
}
