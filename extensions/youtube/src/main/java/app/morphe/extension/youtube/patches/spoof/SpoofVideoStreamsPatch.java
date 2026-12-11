package app.morphe.extension.youtube.patches.spoof;

import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.shared.spoof.ClientType;
import app.morphe.extension.youtube.settings.Settings;

@SuppressWarnings("unused")
public class SpoofVideoStreamsPatch {

    /**
     * Retained for compatibility with the stored legacy setting. The separate AV1 switch is
     * removed from the settings UI and no longer participates in client selection.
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
     * The clean-install default remains TV_SABR, whose Morphe client profile supports AV1.
     * TV_SIMPLY is added as an alternate TV client, followed by the existing Android Creator
     * fallback. The user's selected client remains first when changed in settings.
     */
    public static void setClientOrderToUse() {
        ClientType preferredClient = Settings.SPOOF_VIDEO_STREAMS_CLIENT_TYPE.get();

        List<ClientType> availableClients = new ArrayList<>(List.of(
                ClientType.TV_SABR,
                ClientType.TV_SIMPLY,
                ClientType.ANDROID_CREATOR
        ));

        if (!availableClients.contains(preferredClient)) {
            availableClients.add(preferredClient);
        }

        app.morphe.extension.shared.spoof.SpoofVideoStreamsPatch.setClientsToUse(
                availableClients, preferredClient);
    }
}
