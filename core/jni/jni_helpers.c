#include "jni_helpers.h"
#include <stdlib.h>

void *copy_bytes(JNIEnv *env, jbyteArray input, jint *length) {
    *length = (*env)->GetArrayLength(env, input);
    void *buf = malloc((size_t)*length + 1);
    if (buf) (*env)->GetByteArrayRegion(env, input, 0, *length, (jbyte *)buf);
    return buf;
}

jbyteArray result_bytes(JNIEnv *env, void *buf, jint length) {
    jbyteArray out = (*env)->NewByteArray(env, length);
    if (out) (*env)->SetByteArrayRegion(env, out, 0, length, (const jbyte *)buf);
    return out;
}
