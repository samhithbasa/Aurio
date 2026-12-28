#include <jni.h>
#include <cstdint>
#include "echo_canceller.h"

using namespace voicecanceller;

extern "C"
JNIEXPORT jlong JNICALL
Java_com_samhith_aurio_data_voice_MobileEchoCanceller_nativeCreate(
    JNIEnv* env, jobject thiz, jint sample_rate, jint frame_size, jint filter_length_ms) {
    auto* canceller = new EchoCanceller(sample_rate, frame_size, filter_length_ms);
    return static_cast<jlong>(reinterpret_cast<intptr_t>(canceller));
}

extern "C"
JNIEXPORT void JNICALL
Java_com_samhith_aurio_data_voice_MobileEchoCanceller_nativeFeedRender(
    JNIEnv* env, jobject thiz, jlong handle, jshortArray render_pcm, jint offset, jint length) {
    auto* canceller = reinterpret_cast<EchoCanceller*>(static_cast<intptr_t>(handle));
    if (!canceller || !render_pcm) return;

    jshort* pcm_data = env->GetShortArrayElements(render_pcm, nullptr);
    if (pcm_data) {
        canceller->FeedRender(reinterpret_cast<const int16_t*>(pcm_data + offset), length);
        env->ReleaseShortArrayElements(render_pcm, pcm_data, JNI_ABORT);
    }
}

extern "C"
JNIEXPORT void JNICALL
Java_com_samhith_aurio_data_voice_MobileEchoCanceller_nativeProcessCapture(
    JNIEnv* env, jobject thiz, jlong handle,
    jshortArray capture_pcm, jint cap_offset,
    jshortArray clean_out, jint out_offset,
    jint length) {
    auto* canceller = reinterpret_cast<EchoCanceller*>(static_cast<intptr_t>(handle));
    if (!canceller || !capture_pcm || !clean_out) return;

    jshort* cap_data = env->GetShortArrayElements(capture_pcm, nullptr);
    jshort* out_data = env->GetShortArrayElements(clean_out, nullptr);

    if (cap_data && out_data) {
        canceller->ProcessCapture(
            reinterpret_cast<const int16_t*>(cap_data + cap_offset),
            reinterpret_cast<int16_t*>(out_data + out_offset),
            length
        );
        env->ReleaseShortArrayElements(clean_out, out_data, 0); // Commit changes back to Java array
        env->ReleaseShortArrayElements(capture_pcm, cap_data, JNI_ABORT);
    }
}

extern "C"
JNIEXPORT void JNICALL
Java_com_samhith_aurio_data_voice_MobileEchoCanceller_nativeSetDelayMs(
    JNIEnv* env, jobject thiz, jlong handle, jint delay_ms) {
    auto* canceller = reinterpret_cast<EchoCanceller*>(static_cast<intptr_t>(handle));
    if (canceller) canceller->SetEstimatedDelayMs(delay_ms);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_samhith_aurio_data_voice_MobileEchoCanceller_nativeReset(
    JNIEnv* env, jobject thiz, jlong handle) {
    auto* canceller = reinterpret_cast<EchoCanceller*>(static_cast<intptr_t>(handle));
    if (canceller) canceller->Reset();
}

extern "C"
JNIEXPORT void JNICALL
Java_com_samhith_aurio_data_voice_MobileEchoCanceller_nativeRelease(
    JNIEnv* env, jobject thiz, jlong handle) {
    auto* canceller = reinterpret_cast<EchoCanceller*>(static_cast<intptr_t>(handle));
    delete canceller;
}
