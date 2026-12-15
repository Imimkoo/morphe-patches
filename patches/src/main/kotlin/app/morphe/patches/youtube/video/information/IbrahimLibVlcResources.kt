/*
 * Ibrahim embedded VideoLAN runtime resource packaging.
 *
 * The LibVLC engine is bundled by Ibrahim Player. These ARM64 libraries are copied
 * into the target APK by the patcher; they are not loaded from Android MediaCodec.
 */

package app.morphe.patches.youtube.video.information

import app.morphe.patcher.patch.listApkEntries
import app.morphe.patcher.patch.resourceFile
import app.morphe.util.inputStreamFromBundledResource

private const val BUNDLE = "ibrahim-libvlc"
private const val ABI = "arm64-v8a"
private val LIBRARIES = listOf("libvlc.so", "libvlcjni.so", "libc++_shared.so")

/**
 * Copies Ibrahim Player's exact VideoLAN ARM64 runtime into the patched YouTube APK.
 *
 * This only packages the engine. Playback is not considered switched to LibVLC until
 * a separate player bridge initializes it and reports an active VideoLAN dav1d decode.
 */
internal fun copyIbrahimLibVlcResources(): Boolean {
    val appAbis = listApkEntries("lib/").mapNotNullTo(mutableSetOf()) { path ->
        path.split('/').getOrNull(1)
    }

    if (ABI !in appAbis) return false

    LIBRARIES.forEach { library ->
        val path = "lib/$ABI/$library"
        val destination = resourceFile(path, copy = false)
        destination.parentFile.mkdirs()
        checkNotNull(inputStreamFromBundledResource(BUNDLE, path)) {
            "Missing Ibrahim LibVLC runtime resource: $BUNDLE/$path"
        }.use { input ->
            destination.outputStream().use(input::copyTo)
        }
    }

    return true
}


/**
 * Copies the Media3 dav1d JNI runtime into the host YouTube APK.
 * The Java renderer uses this library directly; it does not call Android MediaCodec for AV1.
 */
internal fun copyIbrahimDav1dResources(): Boolean {
    val appAbis = listApkEntries("lib/").mapNotNullTo(mutableSetOf()) { path ->
        path.split('/').getOrNull(1)
    }

    if (ABI !in appAbis) return false

    val path = "lib/$ABI/libdav1dJNI.so"
    val destination = resourceFile(path, copy = false)
    destination.parentFile.mkdirs()
    checkNotNull(inputStreamFromBundledResource("ibrahim-dav1d", path)) {
        "Missing bundled dav1d JNI runtime: ibrahim-dav1d/$path. Build the ARM64 dav1d native payload before creating the MPP."
    }.use { input ->
        destination.outputStream().use(input::copyTo)
    }

    return true
}
