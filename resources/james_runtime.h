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
/* Game VM handles returned by open and protect are local JNI references.
 * Call on an attached worker thread after james_verified. Caller handles exceptions.
 * Keep a JNI global reference when retaining a handle across native invocations. */
static inline jobject james_vm_open(JNIEnv *env, const char *module) {
    if(!module || !james_verified(env))return NULL;
    jclass type=JAMES_JNI(env,FindClass,"io/james/runtime/JamesVM");
    if(!type)return NULL;
    jmethodID open=JAMES_JNI(env,GetStaticMethodID,type,"open","(Ljava/lang/String;)Lio/james/runtime/JamesVM;");
    jstring name=open?JAMES_JNI(env,NewStringUTF,module):NULL;
    jobject result=name?JAMES_JNI(env,CallStaticObjectMethod,type,open,name):NULL;
    if(name)JAMES_JNI(env,DeleteLocalRef,name);
    JAMES_JNI(env,DeleteLocalRef,type);
    return result;
}
static inline jobject james_vm_protect(JNIEnv *env,jobject vm,jlong initial,jlong low,jlong high){
    if(!vm)return NULL;
    jclass type=JAMES_JNI(env,GetObjectClass,vm);
    if(!type)return NULL;
    jmethodID protect=JAMES_JNI(env,GetMethodID,type,"protect","(JJJ)Lio/james/runtime/JamesVM$Balance;");
    jobject value=protect?JAMES_JNI(env,CallObjectMethod,vm,protect,initial,low,high):NULL;
    JAMES_JNI(env,DeleteLocalRef,type);return value;
}
static inline jboolean james_vm_rule_call(JNIEnv *env,jobject target,jboolean updating,const char *rule,const jlong *args,jsize count,jlong *out) {
    if(!target||!rule||!out||count<0||count>(updating?15:16)||(count>0&&!args))return JNI_FALSE;
    jclass type=JAMES_JNI(env,GetObjectClass,target);
    if(!type)return JNI_FALSE;
    jmethodID fn=JAMES_JNI(env,GetMethodID,type,updating?"apply":"run","(Ljava/lang/String;[J)J");
    jstring id=fn?JAMES_JNI(env,NewStringUTF,rule):NULL;
    jlongArray input=id?JAMES_JNI(env,NewLongArray,count):NULL;
    if(input&&count)JAMES_JNI(env,SetLongArrayRegion,input,0,count,args);
    jboolean ready=input&&!JAMES_EXCEPTION(env);
    jlong value=ready?JAMES_JNI(env,CallLongMethod,target,fn,id,input):0;
    if(input)JAMES_JNI(env,DeleteLocalRef,input);
    if(id)JAMES_JNI(env,DeleteLocalRef,id);
    JAMES_JNI(env,DeleteLocalRef,type);
    if(!ready||JAMES_EXCEPTION(env))return JNI_FALSE;
    *out=value;return JNI_TRUE;
}
static inline jboolean james_vm_run(JNIEnv *env,jobject vm,const char *rule,const jlong *args,jsize count,jlong *out) {
    return james_vm_rule_call(env,vm,JNI_FALSE,rule,args,count,out);
}
static inline jboolean james_balance_apply(JNIEnv *env,jobject balance,const char *rule,const jlong *args,jsize count,jlong *out) {
    return james_vm_rule_call(env,balance,JNI_TRUE,rule,args,count,out);
}
static inline void james_balance_close(JNIEnv *env,jobject balance) {
    if(!balance)return;
    jclass type=JAMES_JNI(env,GetObjectClass,balance);
    if(!type)return;
    jmethodID close=JAMES_JNI(env,GetMethodID,type,"close","()V");
    if(close)JAMES_JNI(env,CallVoidMethod,balance,close);
    JAMES_JNI(env,DeleteLocalRef,type);
}
#undef JAMES_JNI
#undef JAMES_EXCEPTION
#endif
