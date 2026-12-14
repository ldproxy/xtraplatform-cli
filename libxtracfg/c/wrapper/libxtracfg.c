#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <jni.h>
#include "../include/libxtracfg.h"

JavaVM *jvm = NULL;
progress_callback progress_cb = NULL;

static char* copy_string(const char* source) {
  size_t size = strlen(source) + 1;
  char* copy = malloc(size);

  if (copy != NULL) {
    memcpy(copy, source, size);
  }

  return copy;
}

static int clear_exception(JNIEnv *env) {
  if (!(*env)->ExceptionCheck(env)) {
    return 0;
  }

  (*env)->ExceptionDescribe(env);
  (*env)->ExceptionClear(env);

  return 1;
}

// called from java with progress, pass to callback
JNIEXPORT void JNICALL Java_de_ii_xtraplatform_cli_Cli_00024NativeProgress_update
  (JNIEnv *env2, jobject obj, jstring update) {
    if (progress_cb == NULL || update == NULL) {
      return;
    }

    const char* msg = (*env2)->GetStringUTFChars(env2, update, NULL);

    if (msg == NULL) {
      return;
    }

    progress_cb(msg);

    (*env2)->ReleaseStringUTFChars(env2, update, msg);
  }

int xtracfg_init() {
  JNIEnv *env;
  JavaVMInitArgs vm_args;
  JavaVMOption options[1];
  vm_args.version = JNI_VERSION_10;
  vm_args.nOptions = 0;
  vm_args.options = options;
  vm_args.ignoreUnrecognized = 0;

  jint res = JNI_CreateJavaVM(&jvm, (void**)&env, &vm_args);

  if (JNI_OK != res) {
    jvm = NULL;
    fprintf(stderr, "Could not create Java VM: %d\n", res);
    return 1;
  }

  return 0;
}

void xtracfg_cleanup() {
  if (jvm != NULL) {
    (*jvm)->DestroyJavaVM(jvm);
  }
}

void xtracfg_progress_subscribe(progress_callback callback) {
  progress_cb = callback;
}

static char* call_execute(JNIEnv *env, const char* command, int* err) {
  jclass cls = (*env)->FindClass(env, "de/ii/xtraplatform/cli/XtraCfg");

  if (cls == NULL) {
    clear_exception(env);
    return copy_string("Could not find class XtraCfg");
  }

  jmethodID mid = (*env)->GetStaticMethodID(env, cls, "execute", "(Ljava/lang/String;)Ljava/lang/String;");

  if (mid == NULL) {
    clear_exception(env);
    return copy_string("Could not find method XtraCfg.execute");
  }

  jstring command2 = (*env)->NewStringUTF(env, command);

  if (command2 == NULL) {
    clear_exception(env);
    return copy_string("Could not convert command to a Java string");
  }

  jstring result2 = (jstring)(*env)->CallStaticObjectMethod(env, cls, mid, command2);

  (*env)->DeleteLocalRef(env, command2);

  if (clear_exception(env)) {
    return copy_string("XtraCfg.execute threw an exception");
  }

  if (result2 == NULL) {
    return copy_string("XtraCfg.execute returned null");
  }

  const char* result = (*env)->GetStringUTFChars(env, result2, NULL);

  if (result == NULL) {
    clear_exception(env);
    (*env)->DeleteLocalRef(env, result2);
    return copy_string("Could not read the result of XtraCfg.execute");
  }

  char* result3 = copy_string(result);

  (*env)->ReleaseStringUTFChars(env, result2, result);
  (*env)->DeleteLocalRef(env, result2);

  if (result3 != NULL) {
    *err = 0;
  }

  return result3;
}

char* xtracfg_execute(const char* command, int* err) {
  *err = 1;

  if (jvm == NULL) {
    return copy_string("Not initialized");
  }

  JNIEnv *env;
  jint res = (*jvm)->AttachCurrentThread(jvm, (void**)&env, NULL);

  if (JNI_OK != res) {
    return copy_string("Could not attach thread");
  }

  char* result = call_execute(env, command, err);

  (*jvm)->DetachCurrentThread(jvm);

  return result;
 }
