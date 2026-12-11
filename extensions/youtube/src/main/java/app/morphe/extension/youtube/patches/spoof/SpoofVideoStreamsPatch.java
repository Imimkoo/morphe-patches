package app.morphe.extension.youtube.patches.spoof;

import java.util.List;

import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.shared.spoof.ClientType;
import app.morphe.extension.youtube.settings.Settings;

@SuppressWarnings("unused")
public class SpoofVideoStreamsPatch {

    /**
     * Retained for compatibility with the old stored setting. The AV1 toggle is no longer
     * shown or used; codec selection itself is left to YouTube.
     */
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
     * Injection point.
     *
     * Always start with Morphe's AV1-capable TV SABR client. Morphe's current client enum
     * does not expose a distinct Android TV client; TV_SABR is the available TV profile
     * documented as AV1-capable. The shared request builder also adds TV_SABR_WII_U directly
     * after TV_SABR as its built-in TV fallback.
     *
     * Keep AV1-capable Android XR and visionOS clients ahead of Android Creator in the
     * fallback list. No codec is forced or filtered: YouTube still chooses the returned stream.
     */
    public static void setClientOrderToUse() {
        final ClientType preferredClient = ClientType.TV_SABR;

        final List<ClientType> availableClients = List.of(
                ClientType.ANDROID_XR_EXPERIMENTAL,
                ClientType.VISIONOS_1_06_AV1,
                ClientType.ANDROID_CREATOR
        );

        app.morphe.extension.shared.spoof.SpoofVideoStreamsPatch.setClientsToUse(
                availableClients, preferredClient);
    }
}
