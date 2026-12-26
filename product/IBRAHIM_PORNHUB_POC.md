# Ibrahim Pornhub native-player proof of concept

## What this patch does

- Adds an Android VIEW link handler for public Pornhub video pages under `www.pornhub.com/view_video.php`.
- Resolves only a publicly exposed HTTPS progressive MP4 URL from the page's media definitions.
- Registers that URL in the shared extension and hands a synthetic `StreamingData` response to Morphe's existing YouTube stream-construction hook.
- Opens the stream through YouTube's own `LoadVideoPatch` watch command and native player.
- Leaves other YouTube video IDs on their original response path.

## Intentionally unsupported

- HLS/DASH-only pages, protected/DRM media, logged-in media, paywalls, age-verification or anti-bot challenges, and region-restricted pages.
- No age-verification cookies, authentication tokens, challenge solvers, or content copying are used.
- The first experiment uses a temporary YouTube carrier video ID to enter YouTube's normal player lifecycle. Title/thumbnail and some watch metadata can therefore remain those of the carrier while the external stream is tested.

## How to test after importing the MPP

1. Build YouTube using a Morphe version compatible with this MPP and include **Ibrahim: Pornhub source**.
2. Open a public Pornhub video page URL in the browser.
3. Choose the patched YouTube app when Android asks which app should open the link.
4. Confirm whether playback starts inside YouTube's normal player. Test pause/resume, seek, fullscreen, rotation, and return to the feed.

A successful build is not proof of successful playback. The direct stream host may reject requests that do not carry the site's Referer header; that is one of the explicit items to verify on-device.
