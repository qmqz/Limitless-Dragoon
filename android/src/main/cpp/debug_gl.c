// KHR_debug bridge: android.opengl.GLES32.glDebugMessageCallback is an
// unimplemented framework stub on many devices, so register the callback
// directly through eglGetProcAddress.
#include <jni.h>
#include <pthread.h>
#include <string.h>
#include <GLES3/gl32.h>
#include <stdint.h>
#include <android/log.h>

#define TAG "SC-GLDBG"

static pthread_mutex_t gMutex = PTHREAD_MUTEX_INITIALIZER;
static JavaVM* gJvm;
static jclass gCls;
static jmethodID gOnMessage;

static void GL_APIENTRY onGlDebugMessage(const GLenum source, const GLenum type, const GLuint id, const GLenum severity, const GLsizei length, const GLchar* message, const void* userParam) {
  (void)length;
  (void)userParam;

  pthread_mutex_lock(&gMutex);
  JavaVM* jvm = gJvm;
  jclass cls = gCls;
  jmethodID onMessage = gOnMessage;
  pthread_mutex_unlock(&gMutex);

  if(jvm == NULL || cls == NULL || onMessage == NULL) {
    return;
  }

  JNIEnv* env;
  if((*jvm)->GetEnv(jvm, (void**)&env, JNI_VERSION_1_6) != JNI_OK) {
    return;
  }

  jstring str = (*env)->NewStringUTF(env, message != NULL ? message : "");
  if(str == NULL) {
    if((*env)->ExceptionCheck(env)) {
      (*env)->ExceptionClear(env);
    }
    return;
  }

  (*env)->CallStaticVoidMethod(env, cls, onMessage, (jint)source, (jint)type, (jint)id, (jint)severity, str);
  (*env)->DeleteLocalRef(env, str);
  if((*env)->ExceptionCheck(env)) {
    (*env)->ExceptionClear(env);
  }
}

// callbackFn/enableFn are resolved by GlNative against whichever backend lib
// owns the context (system GLES or bundled ANGLE), so debug output works under
// either backend without this .so binding a specific EGL/GLES at link time.
JNIEXPORT jboolean JNICALL Java_legend_game_android_DebugGl_install(JNIEnv* env, const jclass cls, const jlong callbackFn, const jlong enableFn) {
  JavaVM* jvm = NULL;
  if((*env)->GetJavaVM(env, &jvm) != JNI_OK || jvm == NULL) {
    return JNI_FALSE;
  }

  jmethodID onMessage = (*env)->GetStaticMethodID(env, cls, "onMessage", "(IIIILjava/lang/String;)V");
  if(onMessage == NULL) {
    return JNI_FALSE;
  }

  jclass newCls = (*env)->NewGlobalRef(env, cls);
  if(newCls == NULL) {
    return JNI_FALSE;
  }

  typedef void (GL_APIENTRY *DebugCallbackFn)(GLDEBUGPROC callback, const void* userParam);
  typedef void (GL_APIENTRY *EnableFn)(GLenum cap);
  const DebugCallbackFn pfn = (DebugCallbackFn)(uintptr_t)callbackFn;
  const EnableFn enable = (EnableFn)(uintptr_t)enableFn;
  if(pfn == NULL || enable == NULL) {
    (*env)->DeleteGlobalRef(env, newCls);
    __android_log_write(ANDROID_LOG_WARN, TAG, "no glDebugMessageCallback entry point");
    return JNI_FALSE;
  }

  pthread_mutex_lock(&gMutex);
  jclass oldCls = gCls;
  gJvm = jvm;
  gCls = newCls;
  gOnMessage = onMessage;
  pthread_mutex_unlock(&gMutex);

  if(oldCls != NULL) {
    (*env)->DeleteGlobalRef(env, oldCls);
  }

  pfn(onGlDebugMessage, NULL);

  // Synchronous delivery keeps the callback on the GL thread, where the JVM
  // is already attached.
  enable(GL_DEBUG_OUTPUT);
  enable(GL_DEBUG_OUTPUT_SYNCHRONOUS);
  return JNI_TRUE;
}
