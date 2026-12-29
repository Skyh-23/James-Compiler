#ifndef JAMES_RUNTIME_H
#define JAMES_RUNTIME_H
/*
 * Public C / C++ JNI helpers. Use on a thread already attached to the JVM.
 * References returned by these functions are local. Check for Java exceptions
 * before continuing or return them to the Java/Kotlin caller.
 */
#include <jni.h>
#ifdef __cplusplus
#define JAMES_JNI(e, name, ...) ((e)->name(__VA_ARGS__))
#define JAMES_EXCEPTION(e) ((e)->ExceptionCheck())
#else
#define JAMES_JNI(e, name, ...) ((*(e))->name((e),__VA_ARGS__))
#define JAMES_EXCEPTION(e) ((*(e))->ExceptionCheck((e)))
#endif

static inline jboolean james_verified(JNIEnv *env) {
    jclass type=JAMES_JNI(env,FindClass,"io/james/runtime/JamesIntegrity");
    if(!type)return JNI_FALSE;
    jmethodID method=JAMES_JNI(env,GetStaticMethodID,type,"isVerified","()Z");
    jboolean result=method?JAMES_JNI(env,CallStaticBooleanMethod,type,method):JNI_FALSE;
    JAMES_JNI(env,DeleteLocalRef,type);
    return JAMES_EXCEPTION(env)?JNI_FALSE:result;
}
static inline jbyteArray james_read_asset(JNIEnv *env,jobject context,jstring path) {
    jclass type=JAMES_JNI(env,FindClass,"io/james/runtime/JamesAssets");
    if(!type)return NULL;
    jmethodID method=JAMES_JNI(env,GetStaticMethodID,type,"read","(Landroid/content/Context;Ljava/lang/String;)[B");
    jobject result=method?JAMES_JNI(env,CallStaticObjectMethod,type,method,context,path):NULL;
    JAMES_JNI(env,DeleteLocalRef,type);
    return (jbyteArray)result;
}
static inline jobject james_counter_new(JNIEnv *env,jlong initial,jlong low,jlong high) {
    jclass type=JAMES_JNI(env,FindClass,"io/james/runtime/GuardedLong");
    if(!type)return NULL;
    jmethodID init=JAMES_JNI(env,GetMethodID,type,"<init>","(JJJ)V");
    jobject result=init?JAMES_JNI(env,NewObject,type,init,initial,low,high):NULL;
    JAMES_JNI(env,DeleteLocalRef,type);
    return result;
}
static inline jboolean james_counter_get(JNIEnv *env,jobject counter,jlong *value) {
    if(!counter||!value)return JNI_FALSE;
    jclass type=JAMES_JNI(env,GetObjectClass,counter);
    if(!type)return JNI_FALSE;
    jmethodID method=JAMES_JNI(env,GetMethodID,type,"get","()J");
    jlong result=method?JAMES_JNI(env,CallLongMethod,counter,method):0;
    JAMES_JNI(env,DeleteLocalRef,type);
    if(!method||JAMES_EXCEPTION(env))return JNI_FALSE;
    *value=result;return JNI_TRUE;
}
static inline jboolean james_counter_add(JNIEnv *env,jobject counter,jlong delta,jlong *value) {
    if(!counter||!value)return JNI_FALSE;
    jclass type=JAMES_JNI(env,GetObjectClass,counter);
    if(!type)return JNI_FALSE;
    jmethodID method=JAMES_JNI(env,GetMethodID,type,"add","(J)J");
    jlong result=method?JAMES_JNI(env,CallLongMethod,counter,method,delta):0;
    JAMES_JNI(env,DeleteLocalRef,type);
    if(!method||JAMES_EXCEPTION(env))return JNI_FALSE;
    *value=result;return JNI_TRUE;
}
#undef JAMES_JNI
#undef JAMES_EXCEPTION
#endif
