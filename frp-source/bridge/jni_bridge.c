/**
 * frpmate JNI 桥（多内核 + 多实例版）
 *
 * 同一个 C 源文件可分别为不同 frp 内核生成独立 .so：
 *   - frpc_abi.h      由 build.ps1 生成，`#include "libfrpc_core_<tag>.h"`（Go 导出的 C ABI）
 *   - frpc_jni_cfg.h  由 build.ps1 生成，`#define JNI_PREFIX com_w2018_frpmate_core_FrpcNativeV<tag>`
 * 这样每个内核有自己的 JNI 类名、自己的 C 符号，两个内核的 .so 可以同时被加载。
 *
 * Java 对应类：com.w2018.frpmate.core.FrpcNativeV72 / FrpcNativeV53
 *   static native String nativeStart(String id, String name, String configPath, String logDir);
 *   static native String nativeStop(String id);
 *   static native String nativeStopAll();
 *   static native String nativeStatus(String id);
 *   static native String nativeReload(String id, String configPath);
 *   static native String nativeValidate(String configPath);
 *   static native String nativeParse(String configPath);
 *   static native String nativeVersion();
 */
#include <jni.h>
#include <stdlib.h>
#include <string.h>

#include "frpc_abi.h"
#include "frpc_jni_cfg.h"

#define FRP_CAT2(a, b) a##b
#define FRP_CAT(a, b) FRP_CAT2(a, b)
#define FRP_FN(method) FRP_CAT(Java_, FRP_CAT(JNI_PREFIX, FRP_CAT(_, method)))

/* jstring -> char*（调用方 free） */
static char *jstr_dup(JNIEnv *env, jstring s)
{
    if (s == NULL) {
        return strdup("");
    }
    const char *u = (*env)->GetStringUTFChars(env, s, NULL);
    if (u == NULL) {
        return strdup("");
    }
    char *copy = strdup(u);
    (*env)->ReleaseStringUTFChars(env, s, u);
    return copy != NULL ? copy : strdup("");
}

/* char* -> jstring，并释放 C 侧内存 */
static jstring jstr_take(JNIEnv *env, char *c)
{
    if (c == NULL) {
        return (*env)->NewStringUTF(env, "");
    }
    jstring out = (*env)->NewStringUTF(env, c);
    FrpcFree(c);
    return out;
}

JNIEXPORT jstring JNICALL
FRP_FN(nativeStart)(JNIEnv *env, jclass cls, jstring id, jstring name, jstring cfg, jstring logDir)
{
    (void)cls;
    char *i = jstr_dup(env, id);
    char *n = jstr_dup(env, name);
    char *c = jstr_dup(env, cfg);
    char *l = jstr_dup(env, logDir);
    char *r = FrpcStart(i, n, c, l);
    free(i);
    free(n);
    free(c);
    free(l);
    return jstr_take(env, r);
}

JNIEXPORT jstring JNICALL
FRP_FN(nativeStop)(JNIEnv *env, jclass cls, jstring id)
{
    (void)cls;
    char *i = jstr_dup(env, id);
    char *r = FrpcStop(i);
    free(i);
    return jstr_take(env, r);
}

JNIEXPORT jstring JNICALL
FRP_FN(nativeStopAll)(JNIEnv *env, jclass cls)
{
    (void)cls;
    return jstr_take(env, FrpcStopAll());
}

JNIEXPORT jstring JNICALL
FRP_FN(nativeStatus)(JNIEnv *env, jclass cls, jstring id)
{
    (void)cls;
    char *i = jstr_dup(env, id);
    char *r = FrpcStatus(i);
    free(i);
    return jstr_take(env, r);
}

JNIEXPORT jstring JNICALL
FRP_FN(nativeReload)(JNIEnv *env, jclass cls, jstring id, jstring cfg)
{
    (void)cls;
    char *i = jstr_dup(env, id);
    char *c = jstr_dup(env, cfg);
    char *r = FrpcReload(i, c);
    free(i);
    free(c);
    return jstr_take(env, r);
}

JNIEXPORT jstring JNICALL
FRP_FN(nativeValidate)(JNIEnv *env, jclass cls, jstring cfg)
{
    (void)cls;
    char *c = jstr_dup(env, cfg);
    char *r = FrpcValidate(c);
    free(c);
    return jstr_take(env, r);
}

JNIEXPORT jstring JNICALL
FRP_FN(nativeParse)(JNIEnv *env, jclass cls, jstring cfg)
{
    (void)cls;
    char *c = jstr_dup(env, cfg);
    char *r = FrpcParse(c);
    free(c);
    return jstr_take(env, r);
}

JNIEXPORT jstring JNICALL
FRP_FN(nativeVersion)(JNIEnv *env, jclass cls)
{
    (void)cls;
    return jstr_take(env, FrpcVersion());
}
