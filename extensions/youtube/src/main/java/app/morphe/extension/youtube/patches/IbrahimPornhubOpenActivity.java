/*
 * Ibrahim Pornhub link handoff activity.
 * Opens supported public progressive streams through YouTube's own watch activity.
 */
package app.morphe.extension.youtube.patches;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import app.morphe.extension.shared.spoof.IbrahimExternalSourceBridge;

public final class IbrahimPornhubOpenActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Uri data = getIntent() == null ? null : getIntent().getData();
        if (data == null) {
            fail("No Pornhub video link was received");
            return;
        }

        final String videoUrl = data.toString();
        new Thread(() -> {
            try {
                IbrahimPornhubResolver.Media media = IbrahimPornhubResolver.resolve(videoUrl);
                IbrahimExternalSourceBridge.registerPornhubStream(
                        media.title, media.url, media.width, media.height, media.durationMs, media.contentLength
                );

                runOnUiThread(() -> {
                    try {
                        Uri carrier = Uri.parse("https://www.youtube.com/watch?v="
                                + IbrahimExternalSourceBridge.CARRIER_VIDEO_ID);
                        Intent play = new Intent(Intent.ACTION_VIEW, carrier);
                        play.setClassName(getPackageName(),
                                "com.google.android.apps.youtube.app.watchwhile.MainActivity");
                        play.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                        startActivity(play);
                    } catch (Exception ex) {
                        IbrahimExternalSourceBridge.clear();
                        Toast.makeText(this, "Could not open the YouTube player: " + ex.getMessage(),
                                Toast.LENGTH_LONG).show();
                    } finally {
                        finish();
                    }
                });
            } catch (Exception ex) {
                String message = ex.getMessage() == null ? "Could not resolve a public MP4 stream" : ex.getMessage();
                runOnUiThread(() -> {
                    Toast.makeText(this, "Ibrahim source: " + message, Toast.LENGTH_LONG).show();
                    finish();
                });
            }
        }, "Ibrahim-Pornhub-Resolver").start();
    }

    private void fail(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        finish();
    }
}
