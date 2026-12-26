/*
 * Adds one external source entry point for the Ibrahim proof of concept.
 * Requires Morphe's existing stream-replacement bridge and does not change normal YouTube URLs.
 */
package app.morphe.patches.youtube.misc.ibrahim

import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import app.morphe.patches.youtube.misc.spoof.spoofVideoStreamsPatch
import app.morphe.patches.youtube.misc.loadvideo.loadVideoHookPatch
import app.morphe.patches.youtube.video.buffer.playbackBufferPatch
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE

private const val PORNHUB_ACTIVITY =
    "app.morphe.extension.youtube.patches.IbrahimPornhubOpenActivity"

val ibrahimPornhubSourcePatch = patch(
    name = "Ibrahim: Pornhub source",
    description = "Opens public Pornhub MP4 video links in the native YouTube player (experimental).",
    default = true,
) {
    dependsOn(spoofVideoStreamsPatch, loadVideoHookPatch, playbackBufferPatch)
    compatibleWith(COMPATIBILITY_YOUTUBE)

    execute {
        resourceXml("AndroidManifest.xml").use { manifest ->
            val application = manifest.elements("application").first()
            application.appendChild("activity") {
                setAttribute("android:name", PORNHUB_ACTIVITY)
                setAttribute("android:exported", "true")
                setAttribute("android:excludeFromRecents", "true")
                // This activity resolves the source asynchronously. NoDisplay activities must
                // finish during onResume, so use a transparent theme and finish after resolution.
                setAttribute("android:theme", "@android:style/Theme.Translucent.NoTitleBar")
                appendChild("intent-filter") {
                    appendChild("action") {
                        setAttribute("android:name", "android.intent.action.VIEW")
                    }
                    appendChild("category") {
                        setAttribute("android:name", "android.intent.category.DEFAULT")
                    }
                    appendChild("category") {
                        setAttribute("android:name", "android.intent.category.BROWSABLE")
                    }
                    appendChild("data") {
                        setAttribute("android:scheme", "https")
                        setAttribute("android:host", "www.pornhub.com")
                        setAttribute("android:pathPrefix", "/view_video.php")
                    }
                    appendChild("data") {
                        setAttribute("android:scheme", "https")
                        setAttribute("android:host", "pornhub.com")
                        setAttribute("android:pathPrefix", "/view_video.php")
                    }
                    appendChild("data") {
                        setAttribute("android:scheme", "https")
                        setAttribute("android:host", "ar.pornhub.com")
                        setAttribute("android:pathPrefix", "/view_video.php")
                    }
                }
            }
        }
    }
}
