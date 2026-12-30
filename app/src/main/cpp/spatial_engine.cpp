#include "spatial_engine.h"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace aurio {

namespace {
constexpr float kPi = 3.14159265f;
constexpr int kTapsIn = 128;

float Wrap(float a) { return a - 2 * kPi * std::floor(a / (2 * kPi)); }
}

void SpatialEngine::LowPass::Set(float hz, float rate) {
    const float w = 2 * kPi * hz / rate, c = std::cos(w), alpha = std::sin(w) / 1.41421356f, a0 = 1 + alpha;
    b0 = (1 - c) / 2 / a0; b1 = (1 - c) / a0; b2 = b0;
    a1 = -2 * c / a0; a2 = (1 - alpha) / a0;
}

SpatialEngine::SpatialEngine(int sample_rate, const int16_t* ears) : rate_(sample_rate) {
    // The measurements are 44.1 kHz: stretch them to the song's own rate
    const double ratio = 44100.0 / rate_;
    taps_ = std::min(256, static_cast<int>(kTapsIn / ratio));
    ears_.assign(static_cast<size_t>(kHeights) * kDirections * 2 * taps_, 0.0f);
    for (int h = 0; h < kHeights; ++h) {
        for (int d = 0; d < kDirections; ++d) {
            const bool left_side = d > 36;           // the head is symmetric: swap the ears
            const int source = left_side ? 72 - d : d;
            for (int ear = 0; ear < 2; ++ear) {
                const int16_t* from = ears + ((h * 37 + source) * 2 + (left_side ? 1 - ear : ear)) * kTapsIn;
                float* to = ears_.data() + ((static_cast<size_t>(h) * kDirections + d) * 2 + ear) * taps_;
                for (int i = 0; i < taps_; ++i) {
                    const double p = i * ratio;
                    const int k = static_cast<int>(p);
                    const float f = static_cast<float>(p - k);
                    const auto at = [&](int j) { return j >= 0 && j < kTapsIn ? from[j] / 32768.0f : 0.0f; };
                    const float a = at(k - 1), b = at(k), c = at(k + 1), e = at(k + 2);
                    to[i] = static_cast<float>(ratio) *
                            (b + 0.5f * f * (c - a + f * (2 * a - 5 * b + 4 * c - e + f * (3 * (b - c) + e - a))));
                }
            }
        }
    }
    for (auto& m : movers_) {
        m.past.assign(2 * taps_, 0.0f);
        for (auto* v : {&m.now_l, &m.now_r, &m.next_l, &m.next_r}) v->assign(taps_, 0.0f);
    }
    for (auto* f : {&low_l_, &low_r_, &low_l2_, &low_r2_}) f->Set(130, static_cast<float>(rate_));
    air_a_.Set(5500, static_cast<float>(rate_));
    air_b_.Set(5500, static_cast<float>(rate_));
    thump_.Set(110, static_cast<float>(rate_));
    const float ms[4] = {31.7f, 37.9f, 43.3f, 50.9f};
    for (int i = 0; i < 4; ++i) lines_[i].assign(static_cast<size_t>(ms[i] * rate_ / 1000), 0.0f);
    Reset();
}

void SpatialEngine::Reset() {
    for (auto& m : movers_) {
        std::fill(m.past.begin(), m.past.end(), 0.0f);
        m.fresh = true;
    }
    for (auto& l : lines_) std::fill(l.begin(), l.end(), 0.0f);
    for (auto* f : {&low_l_, &low_r_, &low_l2_, &low_r2_, &air_a_, &air_b_, &thump_}) f->z1 = f->z2 = 0;
    in_power_ = out_power_ = 1e-6f;
    gain_ = 1.0f;
}

void SpatialEngine::Aim(Mover& m, float angle, float height, float depth) {
    const float place = Wrap(angle) / (2 * kPi) * kDirections;
    const int d0 = static_cast<int>(place) % kDirections, d1 = (d0 + 1) % kDirections;
    const float fd = place - std::floor(place);
    const float level = std::clamp(height, 0.0f, 2.0f);
    const int h0 = std::min(1, static_cast<int>(level)), h1 = h0 + 1;
    const float fh = level - h0;
    const auto ear = [&](int h, int d, int e) {
        return ears_.data() + ((static_cast<size_t>(h) * kDirections + d) * 2 + e) * taps_;
    };
    // The far ear is also made a little quieter than in real life: that is the "8D" feeling
    const float side = std::sin(angle);
    const float near_far = 0.62f * depth;
    const float gl = 1 - near_far * std::max(0.0f, side), gr = 1 - near_far * std::max(0.0f, -side);
    const float w00 = (1 - fh) * (1 - fd), w01 = (1 - fh) * fd, w10 = fh * (1 - fd), w11 = fh * fd;
    for (int e = 0; e < 2; ++e) {
        const float *a = ear(h0, d0, e), *b = ear(h0, d1, e), *c = ear(h1, d0, e), *f = ear(h1, d1, e);
        float* to = (e ? m.next_r : m.next_l).data();
        const float g = e ? gr : gl;
        for (int i = 0; i < taps_; ++i) to[i] = g * (w00 * a[i] + w01 * b[i] + w10 * c[i] + w11 * f[i]);
    }
    if (m.fresh) {
        m.now_l = m.next_l;
        m.now_r = m.next_r;
        m.fresh = false;
    }
}

void SpatialEngine::Move(Mover& m, const float* in, int n, float* left, float* right) {
    for (int i = 0; i < n; ++i) {
        m.pos = (m.pos + taps_ - 1) % taps_;
        m.past[m.pos] = m.past[m.pos + taps_] = in[i];
        const float* x = m.past.data() + m.pos;
        float l0 = 0, r0 = 0, l1 = 0, r1 = 0;
        const float *nl = m.now_l.data(), *nr = m.now_r.data(), *tl = m.next_l.data(), *tr = m.next_r.data();
        for (int k = 0; k < taps_; ++k) {
            l0 += x[k] * nl[k];
            r0 += x[k] * nr[k];
            l1 += x[k] * tl[k];
            r1 += x[k] * tr[k];
        }
        const float f = (i + 1.0f) / n;              // glide from the old direction to the new one
        left[i] += l0 + (l1 - l0) * f;
        right[i] += r0 + (r1 - r0) * f;
    }
    m.now_l.swap(m.next_l);
    m.now_r.swap(m.next_r);
}

void SpatialEngine::Room(const float* in_l, const float* in_r, int n, float* left, float* right, float amount) {
    // A small hall that does not move. Hearing the song move against a still room puts it outside the head.
    for (int i = 0; i < n; ++i) {
        float v[4];
        for (int k = 0; k < 4; ++k) {
            const float raw = lines_[k][line_pos_[k]];
            line_soft_[k] += 0.45f * (raw - line_soft_[k]);
            v[k] = line_soft_[k] * 0.78f;
        }
        const float half = 0.5f * (v[0] + v[1] + v[2] + v[3]);
        const float feed[4] = {in_l[i], in_r[i], -in_r[i], in_l[i]};
        for (int k = 0; k < 4; ++k) {
            lines_[k][line_pos_[k]] = feed[k] * 0.5f + v[k] - half;
            line_pos_[k] = (line_pos_[k] + 1) % static_cast<int>(lines_[k].size());
        }
        left[i] += amount * (v[0] + v[2]);
        right[i] += amount * (v[1] - v[3]);
    }
}

void SpatialEngine::Process(const int16_t* in, int channels, int frames, int16_t* out, int mode,
                            float seconds_per_turn, float depth) {
    depth = std::clamp(depth, 0.0f, 1.0f);
    const float turn = 2 * kPi / (std::max(2.0f, seconds_per_turn) * rate_);
    const float settle = 1 - std::exp(-static_cast<float>(kStep) / (0.4f * rate_));
    float part[5][kStep], bass[kStep], l[kStep], r[kStep], dl[kStep], dr[kStep];

    for (int start = 0; start < frames; start += kStep) {
        const int n = std::min(kStep, frames - start);
        float in_sum = 0, thump = 0;
        for (int i = 0; i < n; ++i) {
            const int16_t* s = in + static_cast<size_t>(start + i) * channels;
            const float a = s[0] / 32768.0f, b = channels > 1 ? s[1] / 32768.0f : a;
            in_sum += a * a + b * b;
            const float la = low_l2_.Run(low_l_.Run(a)), lb = low_r2_.Run(low_r_.Run(b));
            const float ha = a - la, hb = b - lb;
            bass[i] = 0.5f * (la + lb);
            const float t = thump_.Run(0.5f * (a + b));
            thump += t * t;
            if (mode == 1) {                         // 8D: the whole song circles, keeping its own width
                part[0][i] = ha;
                part[1][i] = hb;
            } else {                                 // 16D: voice, instruments and sparkle travel apart
                const float mid = 0.5f * (ha + hb), side = 0.5f * (ha - hb);
                const float body = air_b_.Run(air_a_.Run(mid));
                part[0][i] = body * 1.25f;
                part[1][i] = side * 1.35f + 0.18f * body;
                part[2][i] = -side * 1.35f + 0.18f * body;
                part[3][i] = (mid - body) * 1.2f;
            }
        }

        // Kick drum, for the pulse in the player's picture
        thump /= n;
        thump_now_ += 0.35f * (thump - thump_now_);
        since_beat_ += n;
        if (thump_now_ > 1.7f * thump_usual_ && thump_now_ > 4e-5f && since_beat_ > rate_ / 4) {
            beat = true;
            since_beat_ = 0;
        }
        thump_usual_ += 0.012f * (thump_now_ - thump_usual_);

        std::fill(l, l + n, 0.0f);
        std::fill(r, r + n, 0.0f);
        vocal_angle = Wrap(vocal_angle + turn * n);
        if (mode == 1) {
            counter_angle = vocal_angle;
            air_angle = vocal_angle;
            const float half_width = 0.42f;          // the two speakers of the song, 48 degrees apart
            Aim(movers_[0], vocal_angle - half_width, 1.0f, depth);
            Aim(movers_[1], vocal_angle + half_width, 1.0f, depth);
            Move(movers_[0], part[0], n, l, r);
            Move(movers_[1], part[1], n, l, r);
        } else {
            counter_angle = Wrap(counter_angle - turn * 1.0f * n);
            air_angle = Wrap(air_angle + turn * 1.6f * n);
            Aim(movers_[0], vocal_angle, 1.0f + 0.35f * std::sin(vocal_angle * 2), depth);
            Aim(movers_[1], counter_angle + kPi * 0.5f, 0.7f, depth);
            Aim(movers_[2], counter_angle + kPi * 1.5f, 0.7f, depth);
            Aim(movers_[3], air_angle, 1.0f + std::sin(air_angle * 0.5f), depth);
            for (int k = 0; k < 4; ++k) Move(movers_[k], part[k], n, l, r);
        }

        std::copy(l, l + n, dl);
        std::copy(r, r + n, dr);
        Room(dl, dr, n, l, r, (mode == 1 ? 0.20f : 0.26f) * (0.5f + 0.5f * depth));

        // Deep bass has no direction. It leans gently with the song, so one ear is never left empty.
        const float lean = 0.30f * depth * std::sin(vocal_angle);
        const float ear_level = 1.0f;
        float out_sum = 0;
        for (int i = 0; i < n; ++i) {
            l[i] = l[i] * ear_level + bass[i] * (1 - lean);
            r[i] = r[i] * ear_level + bass[i] * (1 + lean);
            out_sum += l[i] * l[i] + r[i] * r[i];
        }

        // Same loudness as the original song
        const float share = settle * n / kStep;
        in_power_ += share * (in_sum / n - in_power_);
        out_power_ += share * (out_sum / n - out_power_);
        const float want = std::clamp(std::sqrt((in_power_ + 1e-7f) / (out_power_ + 1e-7f)), 0.3f, 3.0f);
        const float before = gain_;
        gain_ += share * (want - gain_);
        for (int i = 0; i < n; ++i) {
            const float g = before + (gain_ - before) * (i + 1) / n;
            for (int e = 0; e < 2; ++e) {
                float v = (e ? r[i] : l[i]) * g;
                const float m = std::fabs(v);
                if (m > 0.85f) v = std::copysign(0.85f + 0.15f * std::tanh((m - 0.85f) / 0.15f), v);
                out[2 * static_cast<size_t>(start + i) + e] = static_cast<int16_t>(std::lround(v * 32767.0f));
            }
        }
    }
}

}  // namespace aurio
