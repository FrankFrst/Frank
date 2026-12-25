#ifndef FRANK_JNI_HELPERS_H
#define FRANK_JNI_HELPERS_H

#include <jni.h>
#include <stdint.h>

void *copy_bytes(JNIEnv *env, jbyteArray input, jint *length);
jbyteArray result_bytes(JNIEnv *env, void *buf, jint length);

#endif
