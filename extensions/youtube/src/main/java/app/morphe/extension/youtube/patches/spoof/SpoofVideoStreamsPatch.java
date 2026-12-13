package app.morphe.extension.youtube.patches.spoof;

import java.util.List;

import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.shared.spoof.ClientType;
import app.morphe.extension.youtube.patches.DisableVideoCodecsPatch;
import app.morphe.extension.youtube.patches.VideoFormat;
import app.morphe.extension.youtube.patches.DisableVideoCodecsPatch.VideoCodec;
import app.morphe.extension.youtube.settings.Settings;

@SuppressWarnings("unused")
public class SpoofVideoStreamsPatch {

    public static final class SpoofClientAv1Availability implements Setting.Availability {
        @Override
        public boolean isAvailable() {
            ClientType client = Settings.SPOOF_VIDEO_STREAMS_CLIENT_TYPE.get();
            return Settings.SPOOF_VIDEO_STREAMS_CLIENT_TYPE.isAvailable()
                    && (client == ClientType.ANDROID_VR_DASH || client == ClientType.ANDROID_VR_SABR
                    || client == ClientType.ANDROID_VR_EXPERIMENTAL
                    || client == ClientType.VISIONOS_1_02 || client == ClientType.VISIONOS_1_06);
        }

        @Override
        public List<Setting<?>> getParentSettings() {
            return List.of(Settings.SPOOF_VIDEO_STREAMS_CLIENT_TYPE);
        }
    }

    /**
     * Keeps YouTube's original Android stream client and codec selection by default.
     * The previous Ibrahim build forced a visionOS/AV1-capable client and changed SABR
     * stream selection. Existing installs are migrated to native mode once; users can
     * still opt into stream spoofing manually in settings later.
     */
    public static void setClientOrderToUse() {
        if (!Settings.IBRAHIM_NATIVE_STREAMING_INITIALIZED.get()) {
            Settings.SPOOF_VIDEO_STREAMS.save(false);
            Settings.SPOOF_VIDEO_STREAMS_AV1.save(false);
            Settings.IBRAHIM_NATIVE_STREAMING_INITIALIZED.save(true);
        }

        final boolean spoofEnabled = Settings.SPOOF_VIDEO_STREAMS.get();
        final boolean preferAv1 = spoofEnabled
                && Settings.SPOOF_VIDEO_STREAMS_AV1.get()
                && VideoFormat.hasSoftwareAv1Decoder();
        app.morphe.extension.shared.spoof.requests.StreamingDataRequest.setPreferAv1Streams(preferAv1);

        if (!spoofEnabled) {
            return;
        }

        ClientType client = Settings.SPOOF_VIDEO_STREAMS_CLIENT_TYPE.get();
        final VideoCodec codec = DisableVideoCodecsPatch.getVideoCodec();
        if (Settings.SPOOF_VIDEO_STREAMS_AV1.get() && codec == VideoCodec.DEFAULT) {
            if (client == ClientType.ANDROID_VR_DASH) {
                client = ClientType.ANDROID_XR_DASH;
            } else if (client == ClientType.ANDROID_VR_SABR) {
                client = ClientType.ANDROID_XR_SABR;
            } else if (client == ClientType.ANDROID_VR_EXPERIMENTAL) {
                client = ClientType.ANDROID_XR_EXPERIMENTAL;
            } else if (client == ClientType.VISIONOS_1_02) {
                client = ClientType.VISIONOS_1_03;
            } else if (client == ClientType.VISIONOS_1_06) {
                client = ClientType.VISIONOS_1_06_AV1;
            }
        }

        final List<ClientType> availableClients = List.of(
                ClientType.VISIONOS_1_06_AV1,
                ClientType.VISIONOS_1_03,
                ClientType.ANDROID_XR_EXPERIMENTAL,
                ClientType.ANDROID_XR_SABR,
                ClientType.ANDROID_XR_DASH,
                ClientType.TV_SABR,
                ClientType.TV_SIMPLY,
                ClientType.ANDROID_CREATOR
        );
        app.morphe.extension.shared.spoof.SpoofVideoStreamsPatch.setClientsToUse(availableClients, client);
    }
}
