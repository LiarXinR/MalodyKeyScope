// Minimal, offline QuickJS host. No modules, file I/O, timers or networking.
#include <jni.h>
#include <time.h>
#include <android/log.h>
#include "quickjs/quickjs.h"

__asm__(".pushsection .rodata\n"
        ".balign 8\n"
        "mma_source:\n.incbin \"analysis.js\"\n"
        "mma_end:\n.byte 0\n.popsection\n");
extern const char mma_source[], mma_end[];

static int64_t millis(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return ts.tv_sec * 1000LL + ts.tv_nsec / 1000000;
}
static int timeout(JSRuntime *rt, void *deadline) {
    return millis() >= *(int64_t *)deadline;
}
static JSValue string_arg(JNIEnv *env, JSContext *ctx, jstring s) {
    const char *p = (*env)->GetStringUTFChars(env,s,NULL);
    if (!p) return JS_EXCEPTION;
    JSValue v = JS_NewString(ctx,p);
    (*env)->ReleaseStringUTFChars(env,s,p);
    return v;
}

JNIEXPORT jstring JNICALL Java_app_keyscope_rhythm_Analyser_run(
        JNIEnv *env, jclass cls, jstring chart, jstring model, jdouble rate, jstring features, jboolean patterns) {
    int64_t deadline = millis()+6000;
    JSRuntime *rt = JS_NewRuntime();
    if (!rt) return NULL;
    JS_SetMemoryLimit(rt, 96u*1024*1024);
    JS_SetMaxStackSize(rt, 384u*1024);
    JS_SetInterruptHandler(rt, timeout, &deadline);
    JSContext *ctx = JS_NewContext(rt);
    if (!ctx) { JS_FreeRuntime(rt); return NULL; }
    jstring out = NULL;
    JSValue result = JS_Eval(ctx,mma_source,(size_t)(mma_end-mma_source),"analysis.js",JS_EVAL_TYPE_GLOBAL);
    if (!JS_IsException(result)) {
        JS_FreeValue(ctx,result);
        JSValue obj = JS_GetGlobalObject(ctx);
        JSValue fn = JS_GetPropertyStr(ctx,obj,"insight");
        JSValue args[] = {string_arg(env,ctx,chart),string_arg(env,ctx,model),JS_NewFloat64(ctx,rate),
                          string_arg(env,ctx,features),JS_NewBool(ctx,patterns)};
        result = JS_Call(ctx,fn,JS_UNDEFINED,5,args);
        for (int i=0;i<5;i++) JS_FreeValue(ctx,args[i]);
        JS_FreeValue(ctx,fn);
        JS_FreeValue(ctx,obj);
    }
    if (JS_IsException(result)) {
        JSValue err = JS_GetException(ctx);
        const char *msg = JS_ToCString(ctx,err);
        __android_log_print(ANDROID_LOG_WARN,"InsightCard","Analysis failed: %.120s",msg?msg:"unavailable");
        JS_FreeCString(ctx,msg);
        JS_FreeValue(ctx,err);
    } else {
        const char *s = JS_ToCString(ctx,result);
        if (s) out = (*env)->NewStringUTF(env,s);
        JS_FreeCString(ctx,s);
    }
    JS_FreeValue(ctx,result);
    JS_FreeContext(ctx);
    JS_FreeRuntime(rt);
    return out;
}
