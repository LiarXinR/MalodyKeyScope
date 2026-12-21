// Etterna MinaCalc 515 (86c0a98133b6c6ce278ce6afd5f9bdbb0fbc4396).
// Use the actual key count for JackSpeed. The Companella model remains 4K.
#include <jni.h>
#include <cmath>
#include <memory>
#include "etterna/src/Etterna/MinaCalc/MinaCalc.h"
extern "C" JNIEXPORT jfloatArray JNICALL
Java_app_keyscope_rhythm_Mixed_mina(JNIEnv* env,jclass,jintArray t,jintArray masks,jfloat rate,jint keys) {
    if(!t || !masks || keys<4 || keys>10 || !(rate>=.05f && rate<=10.f)) return nullptr;
    auto count=env->GetArrayLength(t);
    if(count<2 || count>60000 || env->GetArrayLength(masks)!=count) return nullptr;
    try {
        std::vector<jint> times(count),bits(count);
        env->GetIntArrayRegion(t,0,count,times.data());
        env->GetIntArrayRegion(masks,0,count,bits.data());
        if(env->ExceptionCheck()) return nullptr;
        std::vector<NoteInfo> notes; notes.reserve(count);
        for(int i=0;i<count;i++) {
            // MinaCalc truncates to 500 ms intervals. A small negative MC
            // audio offset is valid when it still lands in interval zero.
            if(bits[i]<1 || bits[i]>=(1<<keys) || times[i]/rate<=-500 || times[i]/rate>3600000 ||
                    (i && times[i]<=times[i-1])) return nullptr;
            notes.push_back({static_cast<unsigned>(bits[i]),static_cast<float>(times[i]/1000.)});
        }
        auto calc=std::make_unique<Calc>();
        auto values=MinaSDCalc(notes,rate,.93f,static_cast<unsigned>(keys),calc.get());
        if(values.size()!=8) return nullptr;
        for(float v:values) if(!std::isfinite(v) || v<0) return nullptr;
        auto out=env->NewFloatArray(8);
        if(out) env->SetFloatArrayRegion(out,0,8,values.data());
        return out;
    } catch(...) {return nullptr;}
}
