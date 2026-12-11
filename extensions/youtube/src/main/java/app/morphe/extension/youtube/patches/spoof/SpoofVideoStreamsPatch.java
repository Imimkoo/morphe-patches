package app.morphe.extension.youtube.patches.spoof;

import java.util.List;

import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.shared.spoof.ClientType;
import app.morphe.extension.youtube.patches.DisableVideoCodecsPatch;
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
     * Selects an AV1-capable non-TV client first, with AV1-capable fallbacks.
     * The AV1 preference changes the spoof client profile only; it does not filter codecs
     * or force the YouTube player to decode AV1.
     */
    public static void setClientOrderToUse() {
        // Apply once on first launch so an earlier saved TV/default-off profile cannot
        // override the requested initial setup. Users may change the switches afterwards.
        if (!Settings.IBRAHIM_AV1_PROFILE_INITIALIZED.get()) {
            Settings.SPOOF_VIDEO_STREAMS.save(true);
            Settings.SPOOF_VIDEO_STREAMS_CLIENT_TYPE.save(ClientType.VISIONOS_1_06);
            Settings.SPOOF_VIDEO_STREAMS_AV1.save(true);
            Settings.IBRAHIM_AV1_PROFILE_INITIALIZED.save(true);
        }

        ClientType client = Settings.SPOOF_VIDEO_STREAMS_CLIENT_TYPE.get();

        // Morphe's AV1-capable visionOS profile: 1.06 app version with the RealityDevice17,1
        // device model. AV1 is offered by the server for this device model.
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

        // AV1-capable alternatives first; TV SABR is only a fallback, not the default.
        final List<ClientType> availableClients = List.of(
                ClientType.VISIONOS_1_03,
                ClientType.ANDROID_XR_EXPERIMENTAL,
                ClientType.TV_SABR,
                ClientType.ANDROID_CREATOR
        );

        app.morphe.extension.shared.spoof.SpoofVideoStreamsPatch.setClientsToUse(
                availableClients, client);
    }
}
