// VoiceCanceller: High-Performance On-Device Acoustic Echo Cancellation (AEC)
#ifndef VOICECANCELLER_ECHO_CANCELLER_H_
#define VOICECANCELLER_ECHO_CANCELLER_H_

#include <vector>
#include <cmath>
#include <algorithm>
#include <cstdint>
#include <cstring>
#include <mutex>

namespace voicecanceller {

class EchoCanceller {
public:
    EchoCanceller(int sample_rate = 16000, int frame_size = 1280, int filter_length_ms = 24);
    ~EchoCanceller();

    // Ingests playback reference PCM (sound coming out of phone speakers)
    void FeedRender(const int16_t* render_pcm, int num_samples);

    // Ingests microphone capture PCM and writes echo-cancelled voice PCM to clean_out
    void ProcessCapture(const int16_t* capture_pcm, int16_t* clean_out, int num_samples);

    void Reset();
    void SetEstimatedDelayMs(int delay_ms);

private:
    static constexpr int RING_SIZE = 32000;   // 2.0 seconds @ 16kHz
    static constexpr int FILTER_TAPS = 384;   // 24ms linear acoustic path model
    static constexpr int NUM_SUBBANDS = 16;

    int sample_rate_;
    int frame_size_;
    int delay_samples_;              // Dynamically estimated playback-to-mic transit delay
    int delay_estimator_counter_;

    int render_idle_samples_;
    int capture_idle_samples_;

    std::mutex render_mutex_;
    std::vector<float> render_ring_;
    int render_write_idx_;

    // Primary Stage: Adaptive NLMS Linear Filter
    std::vector<float> filter_weights_;
    float step_size_;
    float regularization_;
    float filter_energy_;            // Sum of squared weights to detect convergence state

    // Preallocated internal audio buffers (Zero-allocation audio loop)
    std::vector<float> d_buf_;
    std::vector<float> ref_buf_;
    std::vector<float> linear_err_;

    // 2nd-order Butterworth High-Pass Filter (80 Hz @ 16kHz)
    // Strips sub-audible DC, handling thumps, and mechanical subwoofer vibration (<80Hz)
    // while preserving 100% of human voice fundamental frequencies (>85Hz)
    float hpf_x1_;
    float hpf_x2_;
    float hpf_y1_;
    float hpf_y2_;

    // Conservative Secondary Stage: Post-AEC Residual Echo Suppression
    float res_alpha_;
    float res_beta_;

    void EstimateDelay(const float* capture, int num_samples);
};

} // namespace voicecanceller

#endif // VOICECANCELLER_ECHO_CANCELLER_H_
