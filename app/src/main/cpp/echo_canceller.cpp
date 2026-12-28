#include "echo_canceller.h"
#include <android/log.h>

#define AEC_LOG_TAG "AurioAEC_Native"

namespace voicecanceller {

EchoCanceller::EchoCanceller(int sample_rate, int frame_size, int /*filter_length_ms*/)
    : sample_rate_(sample_rate),
      frame_size_(frame_size),
      delay_estimator_counter_(0),
      render_idle_samples_(100000), // Initially idle until ExoPlayer feeds audio
      capture_idle_samples_(0),
      render_write_idx_(0),
      step_size_(0.06f),
      regularization_(1e-4f),
      filter_energy_(0.0f),
      hpf_x1_(0.0f),
      hpf_x2_(0.0f),
      hpf_y1_(0.0f),
      hpf_y2_(0.0f),
      res_alpha_(0.40f), // Very gentle residual factor (will never squash speech)
      res_beta_(0.20f)   // Conservative floor (-14 dB max residual attenuation)
{
    render_ring_.assign(RING_SIZE, 0.0f);
    filter_weights_.assign(FILTER_TAPS, 0.0f);

    // Preallocate internal buffers to guarantee ZERO heap allocations in audio loop
    d_buf_.assign(frame_size, 0.0f);
    ref_buf_.assign(frame_size + FILTER_TAPS, 0.0f);
    linear_err_.assign(frame_size, 0.0f);

    // Initial estimated transit delay: 50ms across AudioTrack DAC + acoustic flight + AudioRecord ADC
    delay_samples_ = (sample_rate * 50) / 1000;
}

EchoCanceller::~EchoCanceller() = default;

void EchoCanceller::SetEstimatedDelayMs(int delay_ms) {
    std::lock_guard<std::mutex> lock(render_mutex_);
    delay_samples_ = (sample_rate_ * delay_ms) / 1000;
}

void EchoCanceller::Reset() {
    std::lock_guard<std::mutex> lock(render_mutex_);
    std::fill(render_ring_.begin(), render_ring_.end(), 0.0f);
    std::fill(filter_weights_.begin(), filter_weights_.end(), 0.0f);
    render_write_idx_ = 0;
    render_idle_samples_ = 100000;
    capture_idle_samples_ = 0;
    delay_estimator_counter_ = 0;
    filter_energy_ = 0.0f;
    hpf_x1_ = hpf_x2_ = hpf_y1_ = hpf_y2_ = 0.0f;
}

void EchoCanceller::FeedRender(const int16_t* render_pcm, int num_samples) {
    std::lock_guard<std::mutex> lock(render_mutex_);
    if (!render_pcm || num_samples <= 0) return;

    // Reset render idle counter: music playback is active!
    render_idle_samples_ = 0;

    // Fast memory copy into the circular ring buffer
    for (int i = 0; i < num_samples; ++i) {
        render_ring_[render_write_idx_] = render_pcm[i] / 32768.0f;
        render_write_idx_ = (render_write_idx_ + 1) % RING_SIZE;
    }
}

void EchoCanceller::EstimateDelay(const float* capture, int num_samples) {
    // Search window for physical hardware delay: 20ms (320 samples) to 300ms (4800 samples)
    // Covers standard Android AudioTrack latency buffers + acoustic transit time
    constexpr int MIN_DELAY = 320;
    constexpr int MAX_DELAY = 4800;
    constexpr int SUBSAMPLE = 4;
    constexpr int SEARCH_LEN = 256; // 64ms window for correlation

    if (num_samples < SEARCH_LEN * SUBSAMPLE) return;

    float best_corr = -1.0f;
    int best_delay = delay_samples_;

    // Calculate capture power
    float p_cap = 1e-9f;
    for (int i = 0; i < SEARCH_LEN; ++i) {
        float s = capture[i * SUBSAMPLE];
        p_cap += s * s;
    }
    if (p_cap < 0.0001f) return; // Mic audio too quiet to reliably estimate cross-correlation

    for (int d = MIN_DELAY; d <= MAX_DELAY; d += (SUBSAMPLE * 4)) {
        float corr = 0.0f;
        float p_ref = 1e-9f;
        int read_start = (render_write_idx_ - d - num_samples + RING_SIZE * 2) % RING_SIZE;

        for (int i = 0; i < SEARCH_LEN; ++i) {
            int ref_idx = (read_start + i * SUBSAMPLE) % RING_SIZE;
            float r = render_ring_[ref_idx];
            float c = capture[i * SUBSAMPLE];
            corr += r * c;
            p_ref += r * r;
        }

        float norm_corr = corr / (std::sqrt(p_cap * p_ref) + 1e-6f);
        if (norm_corr > best_corr) {
            best_corr = norm_corr;
            best_delay = d;
        }
    }

    // Only adapt delay if correlation clearly identifies physical acoustic coupling (>0.20)
    if (best_corr > 0.20f) {
        int old_delay = delay_samples_;
        delay_samples_ = static_cast<int>(0.85f * delay_samples_ + 0.15f * best_delay);
        if (std::abs(delay_samples_ - old_delay) > 16 || (delay_estimator_counter_ % 15 == 0)) {
            __android_log_print(ANDROID_LOG_INFO, AEC_LOG_TAG,
                                "AEC delay adapted: %d ms (best candidate: %d ms, corr: %.3f)",
                                (delay_samples_ * 1000) / sample_rate_,
                                (best_delay * 1000) / sample_rate_,
                                best_corr);
        }
    }
}

void EchoCanceller::ProcessCapture(const int16_t* capture_pcm, int16_t* clean_out, int num_samples) {
    if (!capture_pcm || !clean_out || num_samples <= 0) return;

    // Resize internal buffers only if chunk size dynamically changed (normally never happens)
    if (static_cast<int>(d_buf_.size()) < num_samples) {
        d_buf_.resize(num_samples);
        linear_err_.resize(num_samples);
        ref_buf_.resize(num_samples + FILTER_TAPS);
    }

    // 1. Apply 2nd-order Butterworth High-Pass Filter @ 80 Hz to microphone capture
    // b = [0.9780305, -1.9560610, 0.9780305], a = [1.0, -1.9555780, 0.9565436]
    // Strips sub-audible mechanical rumble, frame thumps, and handling noise (<80Hz)
    // while keeping 100% of human voice fundamental frequencies (>85Hz)
    for (int i = 0; i < num_samples; ++i) {
        float raw_d = capture_pcm[i] / 32768.0f;
        float d = 0.9780305f * raw_d - 1.9560610f * hpf_x1_ + 0.9780305f * hpf_x2_
                  - (-1.9555780f * hpf_y1_ + 0.9565436f * hpf_y2_);
        hpf_x2_ = hpf_x1_;
        hpf_x1_ = raw_d;
        hpf_y2_ = hpf_y1_;
        hpf_y1_ = d;
        d_buf_[i] = d;
    }

    // 2. Short critical section: Extract reference slice from ring buffer, then unlock immediately!
    bool is_render_active = false;
    {
        std::lock_guard<std::mutex> lock(render_mutex_);
        capture_idle_samples_ = 0;
        render_idle_samples_ += num_samples;

        if (render_idle_samples_ <= (sample_rate_ / 4)) {
            is_render_active = true;

            // Extract aligned reference slice
            int read_start = (render_write_idx_ - delay_samples_ - num_samples - FILTER_TAPS + RING_SIZE * 3) % RING_SIZE;
            for (int i = 0; i < num_samples + FILTER_TAPS; ++i) {
                int idx = (read_start + i) % RING_SIZE;
                ref_buf_[i] = render_ring_[idx];
            }
        }
    } // Mutex unlocked here! ExoPlayer's FeedRender callback is NEVER blocked by delay estimation or NLMS.

    // Fast-path: When music is NOT playing (no render frames fed for > 250ms):
    // Pass through high-passed microphone audio with zero processing and zero distortion.
    if (!is_render_active) {
        for (int i = 0; i < num_samples; ++i) {
            float clamped = std::max(-1.0f, std::min(1.0f, d_buf_[i]));
            clean_out[i] = static_cast<int16_t>(clamped * 32767.0f);
        }
        return;
    }

    // Periodically estimate transit delay OUTSIDE the mutex (every 3 frames ~ 240ms)
    delay_estimator_counter_++;
    if (delay_estimator_counter_ % 3 == 0) {
        EstimateDelay(d_buf_.data(), num_samples);
    }

    // 3. Primary Stage: Adaptive NLMS Linear Filter with Geigel-Style Double-Talk Protection
    float total_mic_energy = 1e-9f;
    float total_ref_energy = 1e-9f;

    for (int i = 0; i < num_samples; ++i) {
        total_mic_energy += d_buf_[i] * d_buf_[i];
        total_ref_energy += ref_buf_[i + FILTER_TAPS] * ref_buf_[i + FILTER_TAPS];
    }
    total_mic_energy /= static_cast<float>(num_samples);
    total_ref_energy /= static_cast<float>(num_samples);

    // Double-talk detection:
    // At startup when filter_energy_ < 0.0005, the filter has not yet converged.
    // We NEVER declare double-talk during startup, allowing NLMS to adapt and learn the echo path!
    // Once converged (filter_energy_ >= 0.0005), if mic energy strongly exceeds reference energy,
    // near-end speech is present! Freeze adaptation to prevent voice distortion.
    bool is_double_talk = false;
    if (filter_energy_ >= 0.0005f) {
        if (total_mic_energy > total_ref_energy * 3.0f && total_mic_energy > 0.0015f) {
            is_double_talk = true;
        }
    }

    float new_filter_energy = 0.0f;
    for (int i = 0; i < num_samples; ++i) {
        const float* x = &ref_buf_[i]; // FILTER_TAPS samples of reference history

        float y = 0.0f;
        float norm_x = regularization_;
        for (int k = 0; k < FILTER_TAPS; ++k) {
            float x_k = x[FILTER_TAPS - 1 - k];
            y += filter_weights_[k] * x_k;
            norm_x += x_k * x_k;
        }

        float d = d_buf_[i];
        float e = d - y;
        linear_err_[i] = e;

        // Adapt filter when not in double-talk and reference has valid energy
        if (!is_double_talk && norm_x > 0.001f) {
            float mu = step_size_ / norm_x;
            for (int k = 0; k < FILTER_TAPS; ++k) {
                float x_k = x[FILTER_TAPS - 1 - k];
                filter_weights_[k] += mu * e * x_k;
            }
        }
    }

    for (int k = 0; k < FILTER_TAPS; ++k) {
        new_filter_energy += filter_weights_[k] * filter_weights_[k];
    }
    // Safety clamp: Acoustic coupling in mobile handset never exceeds 0 dB (energy > 1.0)
    if (new_filter_energy > 1.0f) {
        float scale = 1.0f / std::sqrt(new_filter_energy);
        for (int k = 0; k < FILTER_TAPS; ++k) {
            filter_weights_[k] *= scale;
        }
        new_filter_energy = 1.0f;
    }
    filter_energy_ = new_filter_energy;

    // 4. Output linear NLMS error directly (bypassing residual suppression to preserve quiet speech)
    for (int i = 0; i < num_samples; ++i) {
        float clamped = std::max(-1.0f, std::min(1.0f, linear_err_[i]));
        clean_out[i] = static_cast<int16_t>(clamped * 32767.0f);
    }
}

} // namespace voicecanceller
