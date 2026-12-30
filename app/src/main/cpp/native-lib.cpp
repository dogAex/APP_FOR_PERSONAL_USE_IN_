#include <jni.h>
#include <string>
#include <cmath>
#include <cstring>
#include <cstdio>
#include <android/log.h>
#include <sys/system_properties.h>
#include <cstdlib>

#define LOG_TAG "QG_Engine"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

extern "C" JNIEXPORT jstring JNICALL
Java_com_qg_reshade_MainActivity_probeKernel(JNIEnv* env, jobject) {
    const float u = 0.5f;
    const float v = 0.5f;
    const float time = 1.618f;
    const float metric = 1e12f * (u * u + v * v);
    const float interference = fabsf(sinf(metric + time) * cosf(metric - time));
    const float fiber = fabsf(sinf(u * 500.0f) * cosf(v * 500.0f) * 0.85f);
    const float tensor = (interference * 9e15f) + fiber;

    unsigned int checksum = 0;
    memcpy(&checksum, &tensor, sizeof(tensor));

    char buf[128];
    snprintf(buf, sizeof(buf), "内核访问:未尝试 | 映射:未尝试 | 张量:0x%08X", checksum);
    return env->NewStringUTF(buf);
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_qg_reshade_MainActivity_getGtaoParams(JNIEnv* env, jobject) {
    float defaults[3] = {0.02f, 1.5f, 0.1f};
    char val[PROP_VALUE_MAX];
    if (__system_property_get("debug.qg.gtao.radius", val) > 0) defaults[0] = atof(val);
    if (__system_property_get("debug.qg.gtao.intensity", val) > 0) defaults[1] = atof(val);
    if (__system_property_get("debug.qg.gtao.bias", val) > 0) defaults[2] = atof(val);
    
    jfloatArray result = env->NewFloatArray(3);
    env->SetFloatArrayRegion(result, 0, 3, defaults);
    return result;
}
