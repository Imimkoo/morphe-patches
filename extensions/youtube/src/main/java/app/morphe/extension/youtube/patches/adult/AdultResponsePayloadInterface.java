package app.morphe.extension.youtube.patches.adult;

import com.google.protobuf.MessageLite;

/** Interface patched onto native Browse/Search response parcel wrappers. */
public interface AdultResponsePayloadInterface {
    MessageLite patch_getAdultResponsePayload();
    void patch_setAdultResponsePayload(MessageLite payload);
}
