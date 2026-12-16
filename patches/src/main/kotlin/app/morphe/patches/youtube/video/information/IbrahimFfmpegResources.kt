package app.morphe.patches.youtube.video.information

import app.morphe.patcher.patch.listApkEntries
import app.morphe.patcher.patch.resourceFile
import app.morphe.util.inputStreamFromBundledResource

private const val ABI = "arm64-v8a"
private const val BUNDLE = "ibrahim-ffmpeg"
private val LIBRARIES = listOf(
    "libdav1dJNI.so",
    "libavcodec.so",
    "libavutil.so",
    "libswresample.so",
    "libswscale.so",
)

/**
 * Replaces YouTube's existing Media3 dav1d JNI implementation with a JNI adapter
 * backed by the exact FFmpeg/libdav1d runtime bundled in Ibrahim Player MPV build 85.
 * The host already constructs and schedules Libdav1dVideoRenderer, so no second
 * renderer or MediaCodec-ordering hook is added.
 */
internal fun copyIbrahimFfmpegResources(): Boolean {
    val appAbis = listApkEntries("lib/").mapNotNullTo(mutableSetOf()) { path ->
        path.split('/').getOrNull(1)
    }
    if (ABI !in appAbis) return false

    LIBRARIES.forEach { library ->
        val path = "lib/$ABI/$library"
        val destination = resourceFile(path, copy = false)
        destination.parentFile.mkdirs()
        checkNotNull(inputStreamFromBundledResource(BUNDLE, path)) {
            "Missing Ibrahim Player FFmpeg resource: $BUNDLE/$path. Build the ARM64 decoder payload first."
        }.use { input ->
            destination.outputStream().use(input::copyTo)
        }
    }
    return true
}
