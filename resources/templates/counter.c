#include <stdint.h>
#include "james_runtime.h"
int64_t starting_amount(void) { return 42; }
int64_t read_counter(JNIEnv *env,jobject counter) {
    jlong result=0;
    return james_counter_get(env,counter,&result)?result:0;
}
