#include <jni.h>
#include <stddef.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

#ifdef __ANDROID__
#include <android/log.h>
#if defined(__arm__)
#include <asm/hwcap.h>
#include <sys/auxv.h>
#endif
static void log_warn(const char *msg) {
    __android_log_print(ANDROID_LOG_WARN, "TinyAsrJni", "%s", msg);
}
#else
#include <stdio.h>
static void log_warn(const char *msg) {
    fprintf(stderr, "TinyAsrJni: %s\n", msg);
}
#endif

typedef struct DpModels DpModels;
typedef struct DpSession DpSession;

extern uint32_t dp_tinyasr_version(void);
extern DpModels *dp_tinyasr_load(
    const uint8_t *asr,
    size_t asr_len,
    const uint8_t *vad,
    size_t vad_len,
    char *err,
    size_t err_len
);
extern DpModels *dp_tinyasr_load_file(
    const char *asr_path,
    const char *vad_path,
    char *err,
    size_t err_len
);
extern void dp_tinyasr_free(DpModels *m);
extern DpSession *dp_tinyasr_session_new(
    const DpModels *m,
    const char *lang,
    uint32_t beam,
    int32_t low_cpu,
    char *err,
    size_t err_len
);
extern const char *dp_tinyasr_session_push(DpSession *s, const float *pcm, size_t n);
extern const char *dp_tinyasr_session_finish(DpSession *s);
extern void dp_tinyasr_session_free(DpSession *s);

static void *handle_to_ptr(jlong handle) {
    if (handle == 0 || (uint64_t)handle > (uint64_t)UINTPTR_MAX) {
        return NULL;
    }
    return (void *)(uintptr_t)handle;
}

static jlong ptr_to_handle(const void *ptr) {
    return (jlong)(uintptr_t)ptr;
}

static size_t decode_utf8_to_utf16(const uint8_t *src, size_t src_len, jchar *dst) {
    size_t i = 0;
    size_t out = 0;
    while (i < src_len) {
        uint32_t cp;
        uint8_t b0 = src[i];
        if (b0 < 0x80) {
            cp = b0;
            i += 1;
        } else if ((b0 & 0xE0) == 0xC0 && i + 1 < src_len) {
            uint8_t b1 = src[i + 1];
            if ((b1 & 0xC0) == 0x80) {
                cp = ((uint32_t)(b0 & 0x1F) << 6) | (uint32_t)(b1 & 0x3F);
                if (cp < 0x80) cp = 0xFFFD;
                i += 2;
            } else {
                cp = 0xFFFD;
                i += 1;
            }
        } else if ((b0 & 0xF0) == 0xE0 && i + 2 < src_len) {
            uint8_t b1 = src[i + 1];
            uint8_t b2 = src[i + 2];
            if ((b1 & 0xC0) == 0x80 && (b2 & 0xC0) == 0x80) {
                cp = ((uint32_t)(b0 & 0x0F) << 12) | ((uint32_t)(b1 & 0x3F) << 6) | (uint32_t)(b2 & 0x3F);
                if (cp < 0x800 || (cp >= 0xD800 && cp <= 0xDFFF)) cp = 0xFFFD;
                i += 3;
            } else {
                cp = 0xFFFD;
                i += 1;
            }
        } else if ((b0 & 0xF8) == 0xF0 && i + 3 < src_len) {
            uint8_t b1 = src[i + 1];
            uint8_t b2 = src[i + 2];
            uint8_t b3 = src[i + 3];
            if ((b1 & 0xC0) == 0x80 && (b2 & 0xC0) == 0x80 && (b3 & 0xC0) == 0x80) {
                cp = ((uint32_t)(b0 & 0x07) << 18) | ((uint32_t)(b1 & 0x3F) << 12) |
                     ((uint32_t)(b2 & 0x3F) << 6) | (uint32_t)(b3 & 0x3F);
                if (cp < 0x10000 || cp > 0x10FFFF) cp = 0xFFFD;
                i += 4;
            } else {
                cp = 0xFFFD;
                i += 1;
            }
        } else {
            cp = 0xFFFD;
            i += 1;
        }
        if (cp <= 0xFFFF) {
            if (dst != NULL) dst[out] = (jchar)cp;
            out += 1;
        } else {
            cp -= 0x10000;
            if (dst != NULL) {
                dst[out] = (jchar)(0xD800 + (cp >> 10));
                dst[out + 1] = (jchar)(0xDC00 + (cp & 0x3FF));
            }
            out += 2;
        }
    }
    return out;
}

static jstring utf8_to_jstring(JNIEnv *env, const char *utf8) {
    if (utf8 == NULL) {
        return NULL;
    }
    size_t len = strlen(utf8);
    if (len == 0) {
        return (*env)->NewStringUTF(env, "");
    }
    jchar stack_buf[512];
    if (len <= 256) {
        size_t u16_len = decode_utf8_to_utf16((const uint8_t *)utf8, len, stack_buf);
        return (*env)->NewString(env, stack_buf, (jsize)u16_len);
    }
    size_t u16_len = decode_utf8_to_utf16((const uint8_t *)utf8, len, NULL);
    if (u16_len > (size_t)INT32_MAX || u16_len > SIZE_MAX / sizeof(jchar)) {
        return NULL;
    }
    jchar *heap_buf = (jchar *)malloc(u16_len * sizeof(jchar));
    if (heap_buf == NULL) {
        return NULL;
    }
    decode_utf8_to_utf16((const uint8_t *)utf8, len, heap_buf);
    jstring result = (*env)->NewString(env, heap_buf, (jsize)u16_len);
    free(heap_buf);
    return result;
}

static char *jstring_to_utf8(JNIEnv *env, jstring jstr) {
    if (jstr == NULL) {
        return NULL;
    }
    jsize u16_len = (*env)->GetStringLength(env, jstr);
    if (u16_len < 0) {
        return NULL;
    }
    if (u16_len == 0) {
        char *empty = (char *)malloc(1);
        if (empty != NULL) empty[0] = '\0';
        return empty;
    }
    size_t n = (size_t)u16_len;
    if (n > (SIZE_MAX - 1) / 3) {
        return NULL;
    }
    const jchar *chars = (*env)->GetStringChars(env, jstr, NULL);
    if (chars == NULL) {
        return NULL;
    }
    char *out = (char *)malloc(n * 3 + 1);
    if (out == NULL) {
        (*env)->ReleaseStringChars(env, jstr, chars);
        return NULL;
    }
    size_t pos = 0;
    for (size_t i = 0; i < n; i++) {
        jchar c = chars[i];
        if (c == 0) {
            free(out);
            (*env)->ReleaseStringChars(env, jstr, chars);
            return NULL;
        }
        if (c >= 0xD800 && c <= 0xDBFF) {
            if (i + 1 >= n || chars[i + 1] < 0xDC00 || chars[i + 1] > 0xDFFF) {
                free(out);
                (*env)->ReleaseStringChars(env, jstr, chars);
                return NULL;
            }
            uint32_t cp = 0x10000u + (((uint32_t)(c - 0xD800u) << 10) | (uint32_t)(chars[i + 1] - 0xDC00u));
            i++;
            out[pos++] = (char)(0xF0u | (cp >> 18));
            out[pos++] = (char)(0x80u | ((cp >> 12) & 0x3Fu));
            out[pos++] = (char)(0x80u | ((cp >> 6) & 0x3Fu));
            out[pos++] = (char)(0x80u | (cp & 0x3Fu));
        } else if (c >= 0xDC00 && c <= 0xDFFF) {
            free(out);
            (*env)->ReleaseStringChars(env, jstr, chars);
            return NULL;
        } else if (c < 0x80) {
            out[pos++] = (char)c;
        } else if (c < 0x800) {
            out[pos++] = (char)(0xC0u | (c >> 6));
            out[pos++] = (char)(0x80u | (c & 0x3Fu));
        } else {
            out[pos++] = (char)(0xE0u | (c >> 12));
            out[pos++] = (char)(0x80u | ((c >> 6) & 0x3Fu));
            out[pos++] = (char)(0x80u | (c & 0x3Fu));
        }
    }
    out[pos] = '\0';
    (*env)->ReleaseStringChars(env, jstr, chars);
    return out;
}

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *reserved) {
    (void)vm;
    (void)reserved;
#if defined(__ANDROID__) && defined(__arm__)
    if ((getauxval(AT_HWCAP) & HWCAP_NEON) == 0) {
        log_warn("ARMv7 CPU lacks NEON; disabling TinyASR JNI");
        return JNI_ERR;
    }
#endif
    return JNI_VERSION_1_6;
}

JNIEXPORT jint JNICALL
Java_com_deutschpath_core_speech_TinyAsrJniBridge_nativeVersion(JNIEnv *env, jobject thiz) {
    (void)env;
    (void)thiz;
    return (jint)dp_tinyasr_version();
}

JNIEXPORT jlong JNICALL
Java_com_deutschpath_core_speech_TinyAsrJniBridge_nativeLoadModels(
    JNIEnv *env,
    jobject thiz,
    jbyteArray asr_bytes,
    jbyteArray vad_bytes
) {
    (void)thiz;
    if (asr_bytes == NULL || vad_bytes == NULL) {
        return 0;
    }
    jsize asr_len = (*env)->GetArrayLength(env, asr_bytes);
    jsize vad_len = (*env)->GetArrayLength(env, vad_bytes);
    if (asr_len <= 0 || vad_len <= 0) {
        return 0;
    }
    jbyte *asr_ptr = (*env)->GetByteArrayElements(env, asr_bytes, NULL);
    if (asr_ptr == NULL) {
        return 0;
    }
    jbyte *vad_ptr = (*env)->GetByteArrayElements(env, vad_bytes, NULL);
    if (vad_ptr == NULL) {
        (*env)->ReleaseByteArrayElements(env, asr_bytes, asr_ptr, JNI_ABORT);
        return 0;
    }
    char err[512];
    err[0] = '\0';
    DpModels *models = dp_tinyasr_load(
        (const uint8_t *)asr_ptr,
        (size_t)asr_len,
        (const uint8_t *)vad_ptr,
        (size_t)vad_len,
        err,
        sizeof(err)
    );
    (*env)->ReleaseByteArrayElements(env, vad_bytes, vad_ptr, JNI_ABORT);
    (*env)->ReleaseByteArrayElements(env, asr_bytes, asr_ptr, JNI_ABORT);
    if (models == NULL && err[0] != '\0') {
        log_warn(err);
    }
    return ptr_to_handle(models);
}

JNIEXPORT jlong JNICALL
Java_com_deutschpath_core_speech_TinyAsrJniBridge_nativeLoadModelsFromFiles(
    JNIEnv *env,
    jobject thiz,
    jstring asr_path,
    jstring vad_path
) {
    (void)thiz;
    if (asr_path == NULL || vad_path == NULL) {
        return 0;
    }
    char *asr_utf = jstring_to_utf8(env, asr_path);
    if (asr_utf == NULL) {
        return 0;
    }
    char *vad_utf = jstring_to_utf8(env, vad_path);
    if (vad_utf == NULL) {
        free(asr_utf);
        return 0;
    }
    char err[512];
    err[0] = '\0';
    DpModels *models = dp_tinyasr_load_file(asr_utf, vad_utf, err, sizeof(err));
    free(vad_utf);
    free(asr_utf);
    if (models == NULL && err[0] != '\0') {
        log_warn(err);
    }
    return ptr_to_handle(models);
}

JNIEXPORT void JNICALL
Java_com_deutschpath_core_speech_TinyAsrJniBridge_nativeFreeModels(
    JNIEnv *env,
    jobject thiz,
    jlong models_ptr
) {
    (void)env;
    (void)thiz;
    DpModels *models = (DpModels *)handle_to_ptr(models_ptr);
    if (models != NULL) {
        dp_tinyasr_free(models);
    }
}

JNIEXPORT jlong JNICALL
Java_com_deutschpath_core_speech_TinyAsrJniBridge_nativeCreateSession(
    JNIEnv *env,
    jobject thiz,
    jlong models_ptr,
    jstring langs,
    jint beam,
    jint low_cpu
) {
    (void)thiz;
    DpModels *models = (DpModels *)handle_to_ptr(models_ptr);
    if (models == NULL || langs == NULL) {
        return 0;
    }
    char *lang_utf = jstring_to_utf8(env, langs);
    if (lang_utf == NULL) {
        return 0;
    }
    uint32_t safe_beam = beam < 0 ? 0u : (uint32_t)beam;
    char err[512];
    err[0] = '\0';
    DpSession *session = dp_tinyasr_session_new(models, lang_utf, safe_beam, (int32_t)low_cpu, err, sizeof(err));
    free(lang_utf);
    if (session == NULL && err[0] != '\0') {
        log_warn(err);
    }
    return ptr_to_handle(session);
}

JNIEXPORT jstring JNICALL
Java_com_deutschpath_core_speech_TinyAsrJniBridge_nativePushAudio(
    JNIEnv *env,
    jobject thiz,
    jlong session_ptr,
    jfloatArray pcm_float32,
    jint sample_count
) {
    (void)thiz;
    DpSession *session = (DpSession *)handle_to_ptr(session_ptr);
    if (session == NULL || pcm_float32 == NULL || sample_count <= 0) {
        return NULL;
    }
    jsize arr_len = (*env)->GetArrayLength(env, pcm_float32);
    if (sample_count > arr_len) {
        return NULL;
    }
    jfloat *pcm_ptr = (*env)->GetFloatArrayElements(env, pcm_float32, NULL);
    if (pcm_ptr == NULL) {
        return NULL;
    }
    const char *json = dp_tinyasr_session_push(session, (const float *)pcm_ptr, (size_t)sample_count);
    (*env)->ReleaseFloatArrayElements(env, pcm_float32, pcm_ptr, JNI_ABORT);
    return utf8_to_jstring(env, json);
}

JNIEXPORT jstring JNICALL
Java_com_deutschpath_core_speech_TinyAsrJniBridge_nativeFinishSession(
    JNIEnv *env,
    jobject thiz,
    jlong session_ptr
) {
    (void)thiz;
    DpSession *session = (DpSession *)handle_to_ptr(session_ptr);
    if (session == NULL) {
        return NULL;
    }
    const char *json = dp_tinyasr_session_finish(session);
    return utf8_to_jstring(env, json);
}

JNIEXPORT void JNICALL
Java_com_deutschpath_core_speech_TinyAsrJniBridge_nativeFreeSession(
    JNIEnv *env,
    jobject thiz,
    jlong session_ptr
) {
    (void)env;
    (void)thiz;
    DpSession *session = (DpSession *)handle_to_ptr(session_ptr);
    if (session != NULL) {
        dp_tinyasr_session_free(session);
    }
}
