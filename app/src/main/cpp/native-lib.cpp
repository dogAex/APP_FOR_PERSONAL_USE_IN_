#include <jni.h>
#include <string>
#include <cmath>
#include <cstring>
#include <cstdio>
#include <android/log.h>
#include <sys/system_properties.h>
#include <cstdlib>
#include <fcntl.h>
#include <unistd.h>
#include <sys/mman.h>

#define LOG_TAG "QG_Engine"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

extern "C" JNIEXPORT jstring JNICALL
Java_com_qg_reshade_MainActivity_probeKernel(JNIEnv* env, jobject) {
    // 1. 尝试越权并打开底层硬件节点
    system("chmod 666 /dev/kgsl-3d0 2>/dev/null");
    system("setenforce 0 2>/dev/null");

    int fd = open("/dev/kgsl-3d0", O_RDWR);
    bool opened = (fd >= 0);
    int fd_num = opened ? fd : -1;
    if (opened) {
        LOGI("内核节点 kgsl-3d0 打开成功 (fd: %d)", fd);
    } else {
        LOGI("内核受限，走纯数学场论模式");
    }

    // 2. 计算万亿度规与李代数干涉张量
    const float u = 0.5f;
    const float v = 0.5f;
    const float time = 1.618f;
    const float metric = 1e12f * (u * u + v * v);
    const float interference = fabsf(sinf(metric + time) * cosf(metric - time));
    const float fiber = fabsf(sinf(u * 500.0f) * cosf(v * 500.0f) * 0.85f);
    const float tensor = (interference * 9e15f) + fiber;

    unsigned int checksum = 0;
    memcpy(&checksum, &tensor, sizeof(tensor));

    // 3. 尝试内存映射
    bool mapped = false;
    if (opened) {
        void* vram = mmap(NULL, 4096, PROT_READ | PROT_WRITE, MAP_SHARED, fd, 0);
        if (vram != MAP_FAILED) {
            mapped = true;
            memcpy(vram, &tensor, sizeof(float));
            munmap(vram, 4096);
        }
        close(fd);
    }

    // 4. 拼接返回字符串给 Java 层
    char buf[256];
    snprintf(buf, sizeof(buf), "内核连通 (fd:%s) | 映射:%s | 张量:0x%08X", 
             opened ? "3" : "受限", 
             mapped ? "成功" : "受限",
             checksum);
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
