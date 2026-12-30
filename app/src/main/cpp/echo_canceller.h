// Removes the phone's own music from the microphone, so a voice can be heard over it.
#ifndef VOICECANCELLER_ECHO_CANCELLER_H_
#define VOICECANCELLER_ECHO_CANCELLER_H_

#include <atomic>
#include <cstdint>
#include <mutex>
#include <vector>

#include "fft.h"

namespace voicecanceller {

// Works at 16 kHz in blocks of 256 samples (16 ms).
//
// 1. Alignment. The player hands over sound long before it is heard and in uneven bursts, so "how long ago
//    was this written" is useless. Speaker and microphone share one clock though, so the distance between
//    "sample number written" and "sample number recorded" stays fixed while music plays. It is found by
//    comparing one second of microphone with the last seconds of music.
// 2. Two adaptive filters learn the path speaker -> room -> microphone. One always learns; the other, which
//    is the one used, takes over its values only when they are proven better. A voice can therefore never
//    spoil the filter in use.
// 3. What is still left of the music is turned down per frequency.
class EchoCanceller {
public:
    explicit EchoCanceller(int sample_rate = 16000, int frame_size = 1280, int filter_length_ms = 0);

    void FeedRender(const int16_t* pcm, int count);
    void ProcessCapture(const int16_t* capture, int16_t* clean, int count);
    void SetPlaybackGain(float gain) { gain_target_.store(gain); }
    void Reset();

    // For tests and logs: distance found, or -1 while still searching
    int AlignmentAgeMs() const { return aligned_ ? static_cast<int>((written_ - captured_ - offset_) / 16) : -1; }

private:
    static constexpr int kBlock = 256;
    static constexpr int kFft = 512;
    static constexpr int kBins = kFft / 2 + 1;
    static constexpr int kParts = 7;                 // 112 ms of room
    static constexpr int64_t kRing = 1 << 16;        // 4 s of music
    static constexpr int kSearch = 1 << 15;          // 2 s per search
    static constexpr int kSearchMic = 12000;         // 0.75 s of microphone
    static constexpr int kLead = 64;                 // the echo may start this much earlier than found

    using Spectrum = std::vector<aurio::Bin>;

    void Block(const float* mic, float* out);
    void Align();
    void ClearFilters();

    aurio::Fft fft_{kFft};
    aurio::Fft search_{kSearch};

    std::mutex mutex_;                               // guards ring_ and written_
    std::vector<float> ring_;
    int64_t written_ = 0;
    int64_t written_at_last_capture_ = 0;
    int64_t still_since_ = 0;
    std::atomic<float> gain_target_{1.0f};
    float gain_ = 1.0f;

    std::vector<float> mic_history_;
    int64_t captured_ = 0;
    int64_t next_search_ = 0;
    int64_t heard_since_ = 0;                        // music has been flowing since this microphone sample
    int64_t offset_ = 0;                             // music sample = microphone sample + offset_
    int64_t candidate_ = 0;
    int candidate_votes_ = 0;
    bool aligned_ = false;

    std::vector<float> in_, out_;                    // turns any chunk size into blocks
    float hp_x1_ = 0, hp_x2_ = 0, hp_y1_ = 0, hp_y2_ = 0;

    std::vector<float> ref_;                         // last 512 music samples
    std::vector<Spectrum> x_;                        // music spectra, newest at x_pos_
    int x_pos_ = 0;
    std::vector<Spectrum> used_, learning_;
    std::vector<float> power_;
    float err_used_ = 0, err_learning_ = 0, err_mic_ = 0;
    int better_ = 0;

    std::vector<float> leak_, keep_;                 // leftover music per frequency, smoothed gain
    std::vector<float> window_, mic_last_, err_last_, echo_last_, overlap_;
};

}  // namespace voicecanceller

#endif  // VOICECANCELLER_ECHO_CANCELLER_H_
