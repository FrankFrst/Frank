//go:build android

package main

/*
#include <stdlib.h>
#include "jni_helpers.h"
*/
import "C"

import (
	"unsafe"

	frank "frank.local/core"
)

func main() {}

// Use byte arrays instead of JNI strings: node labels may contain any Unicode.
func bytes(env *C.JNIEnv, input C.jbyteArray) []byte {
	var n C.jint
	p := C.copy_bytes(env, input, &n)
	if p == nil {
		return nil
	}
	defer C.free(p)
	return C.GoBytes(p, C.int(n))
}

//export Java_app_frank_vpn_Core_parse
func Java_app_frank_vpn_Core_parse(env *C.JNIEnv, obj C.jobject, input C.jbyteArray) (result C.jbyteArray) {
	defer func() { _ = recover() }()
	data, err := frank.Import(bytes(env, input))
	if err == nil && len(data) > 0 {
		result = C.result_bytes(env, unsafe.Pointer(&data[0]), C.jint(len(data)))
	}
	return
}

//export Java_app_frank_vpn_Core_probe
func Java_app_frank_vpn_Core_probe(env *C.JNIEnv, obj C.jobject, home, input C.jbyteArray) (result C.jbyteArray) {
	defer func() { _ = recover() }()
	data, err := frank.Probe(string(bytes(env, home)), bytes(env, input))
	if err == nil && len(data) > 0 {
		result = C.result_bytes(env, unsafe.Pointer(&data[0]), C.jint(len(data)))
	}
	return
}

//export Java_app_frank_vpn_Core_start
func Java_app_frank_vpn_Core_start(env *C.JNIEnv, obj C.jobject, home, node C.jbyteArray, fd C.jint) (result C.jboolean) {
	defer func() { _ = recover() }()
	if frank.Start(string(bytes(env, home)), bytes(env, node), int(fd)) == nil {
		return 1
	}
	return 0
}

//export Java_app_frank_vpn_Core_verify
func Java_app_frank_vpn_Core_verify(env *C.JNIEnv, obj C.jobject) (result C.jboolean) {
	defer func() { _ = recover() }()
	if frank.Verify() {
		return 1
	}
	return 0
}

//export Java_app_frank_vpn_Core_interrupt
func Java_app_frank_vpn_Core_interrupt(env *C.JNIEnv, obj C.jobject) {
	frank.Interrupt()
}

//export Java_app_frank_vpn_Core_stop
func Java_app_frank_vpn_Core_stop(env *C.JNIEnv, obj C.jobject) {
	frank.Stop()
}
