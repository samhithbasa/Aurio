// 8D and 16D sound: parts of the song travel around the listener's head.
#pragma once
#include <cstdint>
#include <vector>

namespace aurio {

// Every moving part is filtered with real ear measurements (MIT KEMAR: how a sound from each direction
// arrives at the left and right ear), so the brain places it in the room instead of "in the left channel".
//
// HRTF data: Bill Gardner and Keith Martin, MIT Media Lab, 1994. Free to use when the authors are cited.
class SpatialEngine {
public:
    // ears: [3 heights][37 directions, 0..180 degrees][left, right][128] at 44.1 kHz
    SpatialEngine(int sample_rate, const int16_t* ears);

    // mode: 1 = 8D, 2 = 16D. Output is always stereo.
    void Process(const int16_t* in, int channels, int frames, int16_t* out, int mode, float seconds_per_turn, float depth);
    void Reset();

    float vocal_angle = 0, counter_angle = 0, air_angle = 0;
    bool beat = false;                               // a kick drum was heard since the caller last cleared it

private:
    static constexpr int kStep = 64;                 // directions are updated this often
    static constexpr int kDirections = 72;           // every 5 degrees
    static constexpr int kHeights = 3;

    struct Mover {
        std::vector<float> past;                     // input history, stored twice for straight reading
        std::vector<float> now_l, now_r, next_l, next_r;
        int pos = 0;
        bool fresh = true;
    };
    struct LowPass {                                 // 2nd order
        float b0 = 0, b1 = 0, b2 = 0, a1 = 0, a2 = 0, z1 = 0, z2 = 0;
        void Set(float hz, float rate);
        float Run(float x) {
            const float y = b0 * x + z1;
            z1 = b1 * x - a1 * y + z2;
            z2 = b2 * x - a2 * y;
            return y;
        }
    };

    void Aim(Mover& m, float angle, float height, float depth);
    void Move(Mover& m, const float* in, int n, float* left, float* right);
    void Room(const float* in_l, const float* in_r, int n, float* left, float* right, float amount);

    int rate_;
    int taps_;
    std::vector<float> ears_;                        // [height][direction][ear][taps]
    Mover movers_[5];
    LowPass low_l_, low_r_, low_l2_, low_r2_, air_a_, air_b_, thump_;
    std::vector<float> lines_[4];
    int line_pos_[4] = {0, 0, 0, 0};
    float line_soft_[4] = {0, 0, 0, 0};
    float in_power_ = 1e-6f, out_power_ = 1e-6f, gain_ = 1.0f;
    float thump_now_ = 0, thump_usual_ = 0;
    int since_beat_ = 0;
};

}  // namespace aurio
