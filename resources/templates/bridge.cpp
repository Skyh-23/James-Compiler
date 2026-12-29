#include <cstdint>
#include <jni.h>
#include "james_runtime.h"
extern "C" std::int64_t starting_amount(void);
extern "C" std::int64_t read_counter(JNIEnv *,jobject);
extern "C" JNIEXPORT jlong JNICALL Java_dev_james_example_ndk_MainActivity_initialValue(JNIEnv *env, jclass) {
    jobject counter=james_counter_new(env,starting_amount()-1,0,9999);
    if(!counter||env->ExceptionCheck())return 0;
    jlong updated=0;
    if(!james_counter_add(env,counter,1,&updated))return 0;
    return read_counter(env,counter);
}
