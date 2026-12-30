#include <jni.h>
#include <cstdint>
#include "echo_canceller.h"
#include "spatial_engine.h"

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
Java_com_samhith_aurio_data_voice_MobileEchoCanceller_nativeSetPlaybackGain(
    JNIEnv*, jobject, jlong handle, jfloat gain) {
    auto* canceller = reinterpret_cast<EchoCanceller*>(static_cast<intptr_t>(handle));
    if (canceller) canceller->SetPlaybackGain(gain);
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

// ---- 8D / 16D sound

using aurio::SpatialEngine;

extern "C"
JNIEXPORT jlong JNICALL
Java_com_samhith_aurio_data_player_SpatialAudioProcessor_nativeCreate(
    JNIEnv* env, jobject, jint sample_rate, jshortArray ears) {
    if (env->GetArrayLength(ears) != 3 * 37 * 2 * 128) return 0;
    jshort* data = env->GetShortArrayElements(ears, nullptr);
    if (!data) return 0;
    auto* engine = new SpatialEngine(sample_rate, reinterpret_cast<const int16_t*>(data));
    env->ReleaseShortArrayElements(ears, data, JNI_ABORT);
    return static_cast<jlong>(reinterpret_cast<intptr_t>(engine));
}

// Both buffers must be direct. "live" receives the three angles and 1 when a beat was heard.
extern "C"
JNIEXPORT void JNICALL
Java_com_samhith_aurio_data_player_SpatialAudioProcessor_nativeProcess(
    JNIEnv* env, jobject, jlong handle, jobject in, jint in_offset, jint channels, jint frames,
    jobject out, jint mode, jfloat seconds, jfloat depth, jfloatArray live) {
    auto* engine = reinterpret_cast<SpatialEngine*>(static_cast<intptr_t>(handle));
    auto* from = static_cast<uint8_t*>(env->GetDirectBufferAddress(in));
    auto* to = static_cast<uint8_t*>(env->GetDirectBufferAddress(out));
    if (!engine || !from || !to) return;
    engine->Process(reinterpret_cast<const int16_t*>(from + in_offset), channels, frames,
                    reinterpret_cast<int16_t*>(to), mode, seconds, depth);
    const jfloat values[4] = {engine->vocal_angle, engine->counter_angle, engine->air_angle, engine->beat ? 1.0f : 0.0f};
    engine->beat = false;
    env->SetFloatArrayRegion(live, 0, 4, values);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_samhith_aurio_data_player_SpatialAudioProcessor_nativeReset(JNIEnv*, jobject, jlong handle) {
    auto* engine = reinterpret_cast<SpatialEngine*>(static_cast<intptr_t>(handle));
    if (engine) engine->Reset();
}

extern "C"
JNIEXPORT void JNICALL
Java_com_samhith_aurio_data_player_SpatialAudioProcessor_nativeRelease(JNIEnv*, jobject, jlong handle) {
    delete reinterpret_cast<SpatialEngine*>(static_cast<intptr_t>(handle));
}
