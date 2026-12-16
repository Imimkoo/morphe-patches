/*
 * Ibrahim embedded VideoLAN runtime resource packaging.
 *
 * The VideoLAN runtime is bundled by Ibrahim Player. Its ARM64 shared libraries are copied
 * into the target APK and used by YouTube's existing Media3 dav1d JNI adapter.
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
 * Packages the native runtime required by the replacement dav1dJNI adapter.
 * YouTube's existing Media3 Libdav1dVideoRenderer and Dav1dDecoder remain in use.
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
 * Replaces YouTube's stock Media3 dav1dJNI library with the Ibrahim-linked JNI adapter.
 * The existing YouTube Libdav1dVideoRenderer loads this library through Dav1dLibrary.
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
