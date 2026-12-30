#include "echo_canceller.h"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace voicecanceller {

using aurio::Bin;

EchoCanceller::EchoCanceller(int, int, int)
    : ring_(kRing, 0.0f), mic_history_(kSearchMic, 0.0f), ref_(kFft, 0.0f),
      x_(kParts, Spectrum(kBins)), used_(kParts, Spectrum(kBins)), learning_(kParts, Spectrum(kBins)),
      power_(kBins, 0.0f), leak_(kBins, 0.1f), keep_(kBins, 1.0f), window_(kFft),
      mic_last_(kBlock, 0.0f), err_last_(kBlock, 0.0f), echo_last_(kBlock, 0.0f), overlap_(kBlock, 0.0f) {
    for (int i = 0; i < kFft; ++i) window_[i] = static_cast<float>(std::sin(M_PI * (i + 0.5) / kFft));
}

void EchoCanceller::ClearFilters() {
    for (auto* f : {&x_, &used_, &learning_})
        for (auto& p : *f) std::fill(p.begin(), p.end(), Bin(0, 0));
    std::fill(power_.begin(), power_.end(), 0.0f);
    std::fill(leak_.begin(), leak_.end(), 0.1f);
    std::fill(ref_.begin(), ref_.end(), 0.0f);
    err_used_ = err_learning_ = err_mic_ = 0;
    better_ = 0;
}

void EchoCanceller::Reset() {
    std::lock_guard<std::mutex> lock(mutex_);
    aligned_ = false;
    candidate_votes_ = 0;
    heard_since_ = captured_;
    next_search_ = captured_;
    ClearFilters();
}

void EchoCanceller::FeedRender(const int16_t* pcm, int count) {
    std::lock_guard<std::mutex> lock(mutex_);
    for (int i = 0; i < count; ++i) ring_[(written_ + i) & (kRing - 1)] = pcm[i] / 32768.0f;
    written_ += count;
}

void EchoCanceller::Align() {
    // Called with the lock held. Compares the microphone's last 0.75 s with the last 2 s of music.
    // "Whitening" makes every frequency count the same, which gives one sharp peak.
    std::vector<Bin> music(kSearch), mic(kSearch);
    const int64_t first = written_ - kSearch;
    double mic_power = 0, music_power = 0;
    for (int i = 0; i < kSearch; ++i) {
        const float v = first + i >= 0 ? ring_[(first + i) & (kRing - 1)] : 0.0f;
        music[i] = Bin(v, 0);
        music_power += v * v;
    }
    for (int i = 0; i < kSearchMic; ++i) {
        const float v = mic_history_[(captured_ + i) % kSearchMic];
        mic[i] = Bin(v, 0);
        mic_power += v * v;
    }
    if (mic_power / kSearchMic < 1e-8 || music_power / kSearch < 1e-7) return;
    search_.forward(music.data());
    search_.forward(mic.data());
    for (int i = 0; i < kSearch; ++i) {
        const Bin c = music[i] * std::conj(mic[i]);
        const int k = std::min(i, kSearch - i);              // 0.49 Hz per step
        const bool speech_band = k > 600 && k < 14000;       // about 290 Hz to 6.8 kHz
        music[i] = speech_band ? c / (std::abs(c) + 1e-9f) : Bin(0, 0);
    }
    search_.inverse(music.data());
    float best = 0, sum = 0;
    int place = 0;
    const int range = kSearch - kSearchMic;
    for (int i = 0; i < range; ++i) {
        const float v = std::fabs(music[i].real());
        sum += v;
        if (v > best) { best = v; place = i; }
    }
    const float clarity = best / (sum / range + 1e-12f);
    // Microphone history starts at captured_ - kSearchMic
    const int64_t found = first + place - (captured_ - kSearchMic);
    if (clarity < 7.0f) return;
    if (candidate_votes_ > 0 && std::llabs(found - candidate_) <= 24) {
        ++candidate_votes_;
    } else {
        candidate_votes_ = 1;
    }
    candidate_ = found;
    // The filter can only look back in time, so its window starts a little after the point that was found
    const int64_t wanted = found + kLead;
    if (!aligned_) {
        if (clarity > 14.0f || candidate_votes_ >= 2) {
            offset_ = wanted;
            aligned_ = true;
            ClearFilters();
        }
    } else if (std::llabs(wanted - offset_) > kLead) {
        // Songs repeat themselves, so a different match only counts when the present one clearly fails
        const bool failing = err_used_ > 0.8f * err_mic_;
        if (failing && candidate_votes_ >= 3) {
            offset_ = wanted;
            ClearFilters();
        }
    }
}

void EchoCanceller::ProcessCapture(const int16_t* capture, int16_t* clean, int count) {
    for (int i = 0; i < count; ++i) {
        // 80 Hz high-pass: removes handling thumps, keeps every voice
        const float x = capture[i] / 32768.0f;
        const float y = 0.9780305f * x - 1.9560610f * hp_x1_ + 0.9780305f * hp_x2_ + 1.9555780f * hp_y1_ - 0.9565436f * hp_y2_;
        hp_x2_ = hp_x1_; hp_x1_ = x; hp_y2_ = hp_y1_; hp_y1_ = y;
        in_.push_back(y);
    }
    size_t used = 0;
    float block[kBlock];
    while (in_.size() - used >= static_cast<size_t>(kBlock)) {
        Block(in_.data() + used, block);
        out_.insert(out_.end(), block, block + kBlock);
        used += kBlock;
    }
    in_.erase(in_.begin(), in_.begin() + static_cast<long>(used));
    const int ready = std::min<int>(count, static_cast<int>(out_.size()));
    const int missing = count - ready;                       // only before the very first block
    std::memset(clean, 0, sizeof(int16_t) * missing);
    for (int i = 0; i < ready; ++i)
        clean[missing + i] = static_cast<int16_t>(std::lround(std::clamp(out_[i], -1.0f, 1.0f) * 32767.0f));
    out_.erase(out_.begin(), out_.begin() + ready);
}

void EchoCanceller::Block(const float* mic, float* out) {
    bool active = false;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        for (int i = 0; i < kBlock; ++i) mic_history_[(captured_ + i) % kSearchMic] = mic[i];
        captured_ += kBlock;
        if (written_ != written_at_last_capture_) {
            written_at_last_capture_ = written_;
            still_since_ = captured_;
        }
        const bool music_flowing = written_ > 0 && captured_ - still_since_ < 24000;
        if (!music_flowing) {                                // paused: the distance changes on resume
            aligned_ = false;
            candidate_votes_ = 0;
            heard_since_ = captured_;
        }
        if (music_flowing && captured_ - heard_since_ >= kSearchMic && captured_ >= next_search_) {
            Align();
            next_search_ = captured_ + (aligned_ && err_used_ < 0.8f * err_mic_ ? 32000 : 5120);
        }
        if (aligned_) {
            const int64_t from = captured_ - kBlock + offset_;
            if (from + kBlock <= written_ && from >= written_ - kRing && from >= 0) {
                std::memmove(ref_.data(), ref_.data() + kBlock, sizeof(float) * kBlock);
                const float target = gain_target_.load();
                for (int i = 0; i < kBlock; ++i) {
                    gain_ += (target - gain_) * 0.004f;
                    ref_[kBlock + i] = ring_[(from + i) & (kRing - 1)] * gain_;
                }
                active = true;
            } else {
                aligned_ = false;
            }
        }
    }

    float error[kBlock], echo[kBlock] = {0};
    if (!active) {
        std::memcpy(error, mic, sizeof(error));
    } else {
        std::vector<Bin> work(kFft);
        for (int i = 0; i < kFft; ++i) work[i] = Bin(ref_[i], 0);
        fft_.forward(work.data());
        x_pos_ = (x_pos_ + kParts - 1) % kParts;
        std::copy(work.begin(), work.begin() + kBins, x_[x_pos_].begin());
        for (int k = 0; k < kBins; ++k) power_[k] += 0.15f * (std::norm(x_[x_pos_][k]) - power_[k]);

        auto run = [&](const std::vector<Spectrum>& w, float* y) {
            std::fill(work.begin(), work.end(), Bin(0, 0));
            for (int p = 0; p < kParts; ++p) {
                const Bin* x = x_[(x_pos_ + p) % kParts].data();
                const Bin* h = w[p].data();
                for (int k = 0; k < kBins; ++k)
                    work[k] += Bin(x[k].real() * h[k].real() - x[k].imag() * h[k].imag(),
                                   x[k].real() * h[k].imag() + x[k].imag() * h[k].real());
            }
            for (int k = 1; k < kFft / 2; ++k) work[kFft - k] = std::conj(work[k]);
            fft_.inverse(work.data());
            for (int i = 0; i < kBlock; ++i) y[i] = work[kBlock + i].real();
        };

        float y_learning[kBlock], e_learning[kBlock];
        run(used_, echo);
        run(learning_, y_learning);
        float eu = 0, el = 0, em = 0;
        for (int i = 0; i < kBlock; ++i) {
            error[i] = mic[i] - echo[i];
            e_learning[i] = mic[i] - y_learning[i];
            eu += error[i] * error[i];
            el += e_learning[i] * e_learning[i];
            em += mic[i] * mic[i];
        }
        err_used_ += 0.2f * (eu - err_used_);
        err_learning_ += 0.2f * (el - err_learning_);
        err_mic_ += 0.2f * (em - err_mic_);
        better_ = (err_learning_ < 0.9f * err_used_ && err_learning_ < err_mic_) ? better_ + 1 : 0;
        if (better_ >= 3) {
            used_ = learning_;
            err_used_ = err_learning_;
            better_ = 0;
        } else if (err_learning_ > 4.0f * err_used_ + 1e-6f) {
            learning_ = used_;                               // a voice pushed it away: start again from the good one
            err_learning_ = err_used_;
        }
        if (err_used_ > 1.5f * err_mic_ + 1e-6f) {           // worse than doing nothing: the room changed
            for (auto& p : used_) std::fill(p.begin(), p.end(), Bin(0, 0));
            err_used_ = err_mic_;
        }

        // Learn from this block
        std::fill(work.begin(), work.end(), Bin(0, 0));
        for (int i = 0; i < kBlock; ++i) work[kBlock + i] = Bin(e_learning[i], 0);
        fft_.forward(work.data());
        std::vector<Bin> step(kBins);
        for (int k = 0; k < kBins; ++k) step[k] = work[k] * (0.5f / (power_[k] * kParts + 0.02f));
        for (int p = 0; p < kParts; ++p) {
            const Bin* x = x_[(x_pos_ + p) % kParts].data();
            for (int k = 0; k < kBins; ++k) work[k] = std::conj(x[k]) * step[k];
            for (int k = 1; k < kFft / 2; ++k) work[kFft - k] = std::conj(work[k]);
            fft_.inverse(work.data());
            for (int i = 0; i < kBlock; ++i) { work[i] = Bin(work[i].real(), 0); work[kBlock + i] = Bin(0, 0); }
            fft_.forward(work.data());
            for (int k = 0; k < kBins; ++k) learning_[p][k] += work[k];
        }
    }

    // Turn down what is left of the music, frequency by frequency
    std::vector<Bin> e(kFft), y(kFft);
    for (int i = 0; i < kBlock; ++i) {
        e[i] = Bin(err_last_[i] * window_[i], 0);
        e[kBlock + i] = Bin(error[i] * window_[kBlock + i], 0);
        y[i] = Bin(echo_last_[i] * window_[i], 0);
        y[kBlock + i] = Bin(echo[i] * window_[kBlock + i], 0);
    }
    std::copy(error, error + kBlock, err_last_.begin());
    std::copy(echo, echo + kBlock, echo_last_.begin());
    fft_.forward(e.data());
    fft_.forward(y.data());
    for (int k = 0; k < kBins; ++k) {
        const float pe = std::norm(e[k]) + 1e-9f, py = std::norm(y[k]);
        float want = 1.0f;
        if (active) {
            // The leftover share follows down quickly and up slowly, so a voice does not raise it
            const float share = std::min(1.0f, pe / (py + 1e-9f));
            leak_[k] += (share < leak_[k] ? 0.08f : 0.004f) * (share - leak_[k]);
            want = std::clamp(1.0f - 1.6f * leak_[k] * py / pe, 0.12f, 1.0f);
        }
        keep_[k] += (want > keep_[k] ? 0.7f : 0.45f) * (want - keep_[k]);
        e[k] *= keep_[k];
    }
    for (int k = 1; k < kFft / 2; ++k) e[kFft - k] = std::conj(e[k]);
    fft_.inverse(e.data());
    for (int i = 0; i < kBlock; ++i) {
        out[i] = overlap_[i] + e[i].real() * window_[i];
        overlap_[i] = e[kBlock + i].real() * window_[kBlock + i];
    }
}

}  // namespace voicecanceller
