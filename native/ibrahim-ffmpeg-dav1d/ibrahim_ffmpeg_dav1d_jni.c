#define _GNU_SOURCE
#include <jni.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <android/log.h>
#include <errno.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <pthread.h>

#include <libavcodec/avcodec.h>
#include <libavcodec/packet.h>
#include <libavutil/error.h>
#include <libavutil/frame.h>
#include <libavutil/pixfmt.h>
#include <libavutil/rational.h>
#include <libswscale/swscale.h>

#define TAG "IbrahimFFmpegDav1d" /* build retry 3: authenticated release asset fetch. */ /* build retry 2: use the GitHub release-asset API for the pinned Build 85 APK. */ /* Bound to Ibrahim Player MPV Build 85 FFmpeg ABI. */
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)

enum { STATUS_ERROR = 0, STATUS_OK = 1, STATUS_DECODE_ONLY = 2, STATUS_EAGAIN = 3 };
#define META_CAPACITY 128

typedef struct {
    int64_t pts_us;
    int flags;
    int decode_only;
    int output_mode;
} FrameMeta;

typedef struct {
    AVFrame *frame;
    int64_t pts_us;
} FrameHandle;

typedef struct {
    AVCodecContext *codec;
    const AVCodec *decoder;
    struct SwsContext *sws;
    pthread_mutex_t lock;
    char error[512];
    int jni_error;
    FrameMeta metadata[META_CAPACITY];
    int metadata_count;
    jmethodID release_input_buffer;
    jclass decoder_class;
} DecoderContext;

static DecoderContext *ctx_from(jlong value) {
    return value == 0 ? NULL : (DecoderContext *)(intptr_t)value;
}

static void set_error(DecoderContext *ctx, const char *operation, int code) {
    char detail[AV_ERROR_MAX_STRING_SIZE] = {0};
    av_strerror(code, detail, sizeof(detail));
    snprintf(ctx->error, sizeof(ctx->error), "%s failed (%d): %s", operation, code, detail);
    ctx->jni_error = code;
    LOGE("%s", ctx->error);
}

static void clear_error(DecoderContext *ctx) {
    ctx->error[0] = '\0';
    ctx->jni_error = 0;
}

static void append_meta(DecoderContext *ctx, int64_t pts, int flags, int decode_only, int mode) {
    if (ctx->metadata_count == META_CAPACITY) {
        memmove(ctx->metadata, ctx->metadata + 1, sizeof(FrameMeta) * (META_CAPACITY - 1));
        ctx->metadata_count--;
    }
    FrameMeta *m = &ctx->metadata[ctx->metadata_count++];
    m->pts_us = pts;
    m->flags = flags;
    m->decode_only = decode_only;
    m->output_mode = mode;
}

static FrameMeta take_meta(DecoderContext *ctx, int64_t pts) {
    FrameMeta fallback = { pts, 0, 0, 2 };
    if (ctx->metadata_count <= 0) return fallback;

    int found = -1;
    if (pts != AV_NOPTS_VALUE) {
        for (int i = 0; i < ctx->metadata_count; i++) {
            if (ctx->metadata[i].pts_us == pts) {
                found = i;
                break;
            }
        }
    }
    if (found < 0) found = 0;
    FrameMeta result = ctx->metadata[found];
    if (found + 1 < ctx->metadata_count) {
        memmove(&ctx->metadata[found], &ctx->metadata[found + 1],
                sizeof(FrameMeta) * (ctx->metadata_count - found - 1));
    }
    ctx->metadata_count--;
    return result;
}

static void release_input(JNIEnv *env, DecoderContext *ctx, jobject decoder, jint index) {
    if (index < 0 || decoder == NULL || ctx->release_input_buffer == NULL) return;
    (*env)->CallVoidMethod(env, decoder, ctx->release_input_buffer, index);
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionDescribe(env);
        (*env)->ExceptionClear(env);
        LOGE("Could not return decoded input buffer %d to Media3", index);
    }
}

JNIEXPORT jlong JNICALL
Java_androidx_media3_decoder_av1_Dav1dDecoder_dav1dInit(
        JNIEnv *env, jobject thiz, jint threads, jint max_frame_delay,
        jboolean use_custom_allocator, jint num_input_buffers) {
    (void)max_frame_delay;
    (void)use_custom_allocator;
    (void)num_input_buffers;

    DecoderContext *ctx = (DecoderContext *)calloc(1, sizeof(DecoderContext));
    if (ctx == NULL) return 0;
    pthread_mutex_init(&ctx->lock, NULL);

    jclass decoder_class = (*env)->GetObjectClass(env, thiz);
    if (decoder_class == NULL) {
        snprintf(ctx->error, sizeof(ctx->error), "Cannot inspect Media3 Dav1dDecoder class");
        return (jlong)(intptr_t)ctx;
    }
    ctx->decoder_class = (jclass)(*env)->NewGlobalRef(env, decoder_class);
    ctx->release_input_buffer = (*env)->GetMethodID(
            env, decoder_class, "releaseInputBuffer", "(I)V");
    if (ctx->release_input_buffer == NULL || (*env)->ExceptionCheck(env)) {
        (*env)->ExceptionClear(env);
        snprintf(ctx->error, sizeof(ctx->error), "Media3 releaseInputBuffer(I)V method not found");
        ctx->jni_error = -1;
        return (jlong)(intptr_t)ctx;
    }

    ctx->decoder = avcodec_find_decoder_by_name("libdav1d");
    if (ctx->decoder == NULL) {
        snprintf(ctx->error, sizeof(ctx->error),
                 "The bundled FFmpeg build does not expose the libdav1d decoder");
        ctx->jni_error = -2;
        return (jlong)(intptr_t)ctx;
    }

    ctx->codec = avcodec_alloc_context3(ctx->decoder);
    if (ctx->codec == NULL) {
        snprintf(ctx->error, sizeof(ctx->error), "avcodec_alloc_context3 returned NULL");
        ctx->jni_error = -3;
        return (jlong)(intptr_t)ctx;
    }
    ctx->codec->pkt_timebase = (AVRational){1, 1000000};
    ctx->codec->time_base = (AVRational){1, 1000000};
    ctx->codec->thread_count = threads > 0 ? threads : 0;
    ctx->codec->thread_type = FF_THREAD_FRAME | FF_THREAD_SLICE;

    int result = avcodec_open2(ctx->codec, ctx->decoder, NULL);
    if (result < 0) {
        set_error(ctx, "avcodec_open2(libdav1d)", result);
        return (jlong)(intptr_t)ctx;
    }

    clear_error(ctx);
    LOGI("Ibrahim Player FFmpeg/libdav1d decoder initialized; threads=%d", ctx->codec->thread_count);
    return (jlong)(intptr_t)ctx;
}

JNIEXPORT void JNICALL
Java_androidx_media3_decoder_av1_Dav1dDecoder_dav1dClose(
        JNIEnv *env, jobject thiz, jlong native_context) {
    (void)thiz;
    DecoderContext *ctx = ctx_from(native_context);
    if (ctx == NULL) return;
    if (ctx->sws != NULL) sws_freeContext(ctx->sws);
    if (ctx->codec != NULL) avcodec_free_context(&ctx->codec);
    if (ctx->decoder_class != NULL) (*env)->DeleteGlobalRef(env, ctx->decoder_class);
    pthread_mutex_destroy(&ctx->lock);
    free(ctx);
}

JNIEXPORT jint JNICALL
Java_androidx_media3_decoder_av1_Dav1dDecoder_dav1dDecode(
        JNIEnv *env, jobject thiz, jlong native_context, jobject input_buffer,
        jint buffer_index, jint input_offset, jint input_size, jboolean decode_only,
        jint flags, jlong time_us, jint output_mode) {
    DecoderContext *ctx = ctx_from(native_context);
    if (ctx == NULL || input_buffer == NULL || input_offset < 0 || input_size <= 0) return STATUS_ERROR;

    jclass input_class = (*env)->GetObjectClass(env, input_buffer);
    jfieldID data_field = (*env)->GetFieldID(env, input_class, "data", "Ljava/nio/ByteBuffer;");
    if (data_field == NULL || (*env)->ExceptionCheck(env)) {
        (*env)->ExceptionClear(env);
        snprintf(ctx->error, sizeof(ctx->error), "DecoderInputBuffer.data field not found");
        return STATUS_ERROR;
    }
    jobject byte_buffer = (*env)->GetObjectField(env, input_buffer, data_field);
    if (byte_buffer == NULL) {
        snprintf(ctx->error, sizeof(ctx->error), "Media3 input buffer has no ByteBuffer");
        return STATUS_ERROR;
    }
    uint8_t *base = (uint8_t *)(*env)->GetDirectBufferAddress(env, byte_buffer);
    jlong capacity = (*env)->GetDirectBufferCapacity(env, byte_buffer);
    if (base == NULL || capacity < (jlong)input_offset + input_size) {
        snprintf(ctx->error, sizeof(ctx->error), "Media3 input is not a sufficiently large direct ByteBuffer");
        return STATUS_ERROR;
    }

    AVPacket *packet = av_packet_alloc();
    if (packet == NULL) {
        snprintf(ctx->error, sizeof(ctx->error), "av_packet_alloc returned NULL");
        release_input(env, ctx, thiz, buffer_index);
        return STATUS_ERROR;
    }
    int result = av_new_packet(packet, input_size);
    if (result < 0) {
        set_error(ctx, "av_new_packet", result);
        av_packet_free(&packet);
        release_input(env, ctx, thiz, buffer_index);
        return STATUS_ERROR;
    }
    memcpy(packet->data, base + input_offset, (size_t)input_size);
    packet->pts = (int64_t)time_us;
    packet->dts = (int64_t)time_us;
    packet->time_base = (AVRational){1, 1000000};

    result = avcodec_send_packet(ctx->codec, packet);
    av_packet_free(&packet);
    if (result == AVERROR(EAGAIN)) {
        return STATUS_EAGAIN;
    }
    if (result < 0) {
        set_error(ctx, "avcodec_send_packet", result);
        release_input(env, ctx, thiz, buffer_index);
        return STATUS_ERROR;
    }

    append_meta(ctx, (int64_t)time_us, flags, decode_only ? 1 : 0, output_mode);
    clear_error(ctx);
    // FFmpeg owns a copied AVPacket now; Media3 may safely reuse its direct input buffer.
    release_input(env, ctx, thiz, buffer_index);
    return STATUS_OK;
}

JNIEXPORT jint JNICALL
Java_androidx_media3_decoder_av1_Dav1dDecoder_dav1dGetFrame(
        JNIEnv *env, jobject thiz, jlong native_context, jobject output_buffer) {
    (void)thiz;
    DecoderContext *ctx = ctx_from(native_context);
    if (ctx == NULL || output_buffer == NULL) return STATUS_ERROR;

    AVFrame *frame = av_frame_alloc();
    if (frame == NULL) {
        snprintf(ctx->error, sizeof(ctx->error), "av_frame_alloc returned NULL");
        return STATUS_ERROR;
    }
    int result = avcodec_receive_frame(ctx->codec, frame);
    if (result == AVERROR(EAGAIN) || result == AVERROR_EOF) {
        av_frame_free(&frame);
        return STATUS_EAGAIN;
    }
    if (result < 0) {
        set_error(ctx, "avcodec_receive_frame", result);
        av_frame_free(&frame);
        return STATUS_ERROR;
    }
    if (frame->width <= 0 || frame->height <= 0 || frame->width > 16384 || frame->height > 16384) {
        snprintf(ctx->error, sizeof(ctx->error), "Decoder returned invalid frame dimensions");
        av_frame_free(&frame);
        return STATUS_ERROR;
    }

    int64_t frame_pts = frame->best_effort_timestamp != AV_NOPTS_VALUE
            ? frame->best_effort_timestamp : frame->pts;
    FrameMeta meta = take_meta(ctx, frame_pts);
    int64_t output_pts = frame_pts != AV_NOPTS_VALUE ? frame_pts : meta.pts_us;

    jclass output_class = (*env)->GetObjectClass(env, output_buffer);
    jmethodID set_flags = (*env)->GetMethodID(env, output_class, "setFlags", "(I)V");
    jmethodID init = (*env)->GetMethodID(env, output_class, "init", "(JILjava/nio/ByteBuffer;)V");
    jmethodID init_private = (*env)->GetMethodID(env, output_class, "initForPrivateFrame", "(II)V");
    jfieldID private_field = (*env)->GetFieldID(env, output_class, "decoderPrivate", "J");
    if (set_flags == NULL || init == NULL || init_private == NULL || private_field == NULL ||
        (*env)->ExceptionCheck(env)) {
        (*env)->ExceptionClear(env);
        snprintf(ctx->error, sizeof(ctx->error), "Media3 VideoDecoderOutputBuffer JNI ABI mismatch");
        av_frame_free(&frame);
        return STATUS_ERROR;
    }

    FrameHandle *handle = (FrameHandle *)calloc(1, sizeof(FrameHandle));
    if (handle == NULL) {
        snprintf(ctx->error, sizeof(ctx->error), "Could not allocate output frame handle");
        av_frame_free(&frame);
        return STATUS_ERROR;
    }
    handle->frame = frame;
    handle->pts_us = output_pts;

    (*env)->CallVoidMethod(env, output_buffer, set_flags, (jint)meta.flags);
    (*env)->CallVoidMethod(env, output_buffer, init, (jlong)output_pts,
                           (jint)meta.output_mode, NULL);
    (*env)->CallVoidMethod(env, output_buffer, init_private, (jint)frame->width, (jint)frame->height);
    (*env)->SetLongField(env, output_buffer, private_field, (jlong)(intptr_t)handle);
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionDescribe(env);
        (*env)->ExceptionClear(env);
        (*env)->SetLongField(env, output_buffer, private_field, 0);
        av_frame_free(&handle->frame);
        free(handle);
        snprintf(ctx->error, sizeof(ctx->error), "Could not initialize Media3 output buffer");
        return STATUS_ERROR;
    }

    clear_error(ctx);
    return meta.decode_only ? STATUS_DECODE_ONLY : STATUS_OK;
}

JNIEXPORT jint JNICALL
Java_androidx_media3_decoder_av1_Dav1dDecoder_dav1dRenderFrame(
        JNIEnv *env, jobject thiz, jlong native_context, jobject surface, jobject output_buffer) {
    (void)thiz;
    DecoderContext *ctx = ctx_from(native_context);
    if (ctx == NULL || surface == NULL || output_buffer == NULL) return STATUS_ERROR;

    jclass output_class = (*env)->GetObjectClass(env, output_buffer);
    jfieldID private_field = (*env)->GetFieldID(env, output_class, "decoderPrivate", "J");
    jfieldID width_field = (*env)->GetFieldID(env, output_class, "width", "I");
    jfieldID height_field = (*env)->GetFieldID(env, output_class, "height", "I");
    if (private_field == NULL || width_field == NULL || height_field == NULL ||
        (*env)->ExceptionCheck(env)) {
        (*env)->ExceptionClear(env);
        snprintf(ctx->error, sizeof(ctx->error), "Media3 output frame fields not found");
        return STATUS_ERROR;
    }

    FrameHandle *handle = (FrameHandle *)(intptr_t)(*env)->GetLongField(env, output_buffer, private_field);
    if (handle == NULL || handle->frame == NULL) {
        snprintf(ctx->error, sizeof(ctx->error), "Media3 output has no FFmpeg AVFrame");
        return STATUS_ERROR;
    }
    AVFrame *frame = handle->frame;
    int width = (*env)->GetIntField(env, output_buffer, width_field);
    int height = (*env)->GetIntField(env, output_buffer, height_field);
    if (width <= 0 || height <= 0) {
        width = frame->width;
        height = frame->height;
    }

    ANativeWindow *window = ANativeWindow_fromSurface(env, surface);
    if (window == NULL) {
        snprintf(ctx->error, sizeof(ctx->error), "ANativeWindow_fromSurface failed");
        return STATUS_ERROR;
    }

    int result = ANativeWindow_setBuffersGeometry(window, width, height, WINDOW_FORMAT_YV12);
    if (result != 0) {
        snprintf(ctx->error, sizeof(ctx->error), "ANativeWindow_setBuffersGeometry(YV12) failed: %d", result);
        ANativeWindow_release(window);
        return STATUS_ERROR;
    }

    ANativeWindow_Buffer buffer;
    if (ANativeWindow_lock(window, &buffer, NULL) != 0 || buffer.bits == NULL) {
        snprintf(ctx->error, sizeof(ctx->error), "ANativeWindow_lock failed");
        ANativeWindow_release(window);
        return STATUS_ERROR;
    }

    int y_stride = buffer.stride;
    int chroma_stride = ((y_stride / 2) + 15) & ~15;
    int chroma_height = (buffer.height + 1) / 2;
    uint8_t *base = (uint8_t *)buffer.bits;
    uint8_t *v_plane = base + (size_t)y_stride * buffer.height;
    uint8_t *u_plane = v_plane + (size_t)chroma_stride * chroma_height;
    uint8_t *dst_data[4] = { base, u_plane, v_plane, NULL };
    int dst_stride[4] = { y_stride, chroma_stride, chroma_stride, 0 };

    pthread_mutex_lock(&ctx->lock);
    ctx->sws = sws_getCachedContext(
            ctx->sws, frame->width, frame->height, (enum AVPixelFormat)frame->format,
            width, height, AV_PIX_FMT_YUV420P, SWS_BILINEAR, NULL, NULL, NULL);
    if (ctx->sws == NULL) {
        pthread_mutex_unlock(&ctx->lock);
        ANativeWindow_unlockAndPost(window);
        ANativeWindow_release(window);
        snprintf(ctx->error, sizeof(ctx->error), "sws_getCachedContext could not convert decoded frame to YUV420P");
        return STATUS_ERROR;
    }
    int rows = sws_scale(ctx->sws, (const uint8_t * const *)frame->data, frame->linesize,
                         0, frame->height, dst_data, dst_stride);
    pthread_mutex_unlock(&ctx->lock);

    if (rows <= 0) {
        ANativeWindow_unlockAndPost(window);
        ANativeWindow_release(window);
        snprintf(ctx->error, sizeof(ctx->error), "sws_scale returned no video lines");
        return STATUS_ERROR;
    }
    result = ANativeWindow_unlockAndPost(window);
    ANativeWindow_release(window);
    if (result != 0) {
        snprintf(ctx->error, sizeof(ctx->error), "ANativeWindow_unlockAndPost failed: %d", result);
        return STATUS_ERROR;
    }

    clear_error(ctx);
    return STATUS_OK;
}

JNIEXPORT void JNICALL
Java_androidx_media3_decoder_av1_Dav1dDecoder_dav1dReleaseFrame(
        JNIEnv *env, jobject thiz, jlong native_context, jobject output_buffer) {
    (void)thiz;
    (void)native_context;
    if (output_buffer == NULL) return;
    jclass cls = (*env)->GetObjectClass(env, output_buffer);
    jfieldID fid = (*env)->GetFieldID(env, cls, "decoderPrivate", "J");
    if (fid == NULL || (*env)->ExceptionCheck(env)) {
        (*env)->ExceptionClear(env);
        return;
    }
    FrameHandle *handle = (FrameHandle *)(intptr_t)(*env)->GetLongField(env, output_buffer, fid);
    (*env)->SetLongField(env, output_buffer, fid, 0);
    if (handle != NULL) {
        if (handle->frame != NULL) av_frame_free(&handle->frame);
        free(handle);
    }
}

JNIEXPORT jstring JNICALL
Java_androidx_media3_decoder_av1_Dav1dDecoder_dav1dGetErrorMessage(
        JNIEnv *env, jobject thiz, jlong native_context) {
    (void)thiz;
    DecoderContext *ctx = ctx_from(native_context);
    return (*env)->NewStringUTF(env, ctx == NULL ? "Decoder context is unavailable." :
            (ctx->error[0] != '\0' ? ctx->error : "None."));
}

JNIEXPORT jint JNICALL
Java_androidx_media3_decoder_av1_Dav1dDecoder_dav1dGetLastErrorJniStatusCode(
        JNIEnv *env, jobject thiz, jlong native_context) {
    (void)env; (void)thiz;
    DecoderContext *ctx = ctx_from(native_context);
    return ctx == NULL ? -1 : ctx->jni_error;
}

JNIEXPORT jint JNICALL
Java_androidx_media3_decoder_av1_Dav1dDecoder_dav1dCheckError(
        JNIEnv *env, jobject thiz, jlong native_context) {
    (void)env; (void)thiz;
    DecoderContext *ctx = ctx_from(native_context);
    return ctx == NULL || ctx->error[0] != '\0' ? STATUS_ERROR : STATUS_OK;
}

JNIEXPORT void JNICALL
Java_androidx_media3_decoder_av1_Dav1dDecoder_dav1dFlush(
        JNIEnv *env, jobject thiz, jlong native_context) {
    (void)env; (void)thiz;
    DecoderContext *ctx = ctx_from(native_context);
    if (ctx == NULL || ctx->codec == NULL) return;
    avcodec_flush_buffers(ctx->codec);
    ctx->metadata_count = 0;
    clear_error(ctx);
}

JNIEXPORT void JNICALL
Java_androidx_media3_decoder_av1_Dav1dDecoder_releaseUnusedInputBuffers(
        JNIEnv *env, jobject thiz, jlong native_context, jobject decoder) {
    (void)env; (void)thiz; (void)native_context; (void)decoder;
    // Inputs are copied into AVPackets and returned immediately after avcodec_send_packet succeeds.
}
