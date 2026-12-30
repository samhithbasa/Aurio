// Small in-place radix-2 FFT, so the app needs no extra library.
#pragma once
#include <cmath>
#include <complex>
#include <vector>

namespace aurio {

using Bin = std::complex<float>;

class Fft {
public:
    explicit Fft(int size) : n_(size), turn_(size / 2), swap_(size) {
        for (int i = 0; i < n_ / 2; ++i) {
            const double a = -2.0 * M_PI * i / n_;
            turn_[i] = Bin(static_cast<float>(std::cos(a)), static_cast<float>(std::sin(a)));
        }
        int bits = 0;
        while ((1 << bits) < n_) ++bits;
        for (int i = 0; i < n_; ++i) {
            int r = 0;
            for (int b = 0; b < bits; ++b) if (i >> b & 1) r |= 1 << (bits - 1 - b);
            swap_[i] = r;
        }
    }

    void forward(Bin* x) const { run<false>(x); }

    // Includes the 1/n scaling
    void inverse(Bin* x) const {
        run<true>(x);
        const float s = 1.0f / static_cast<float>(n_);
        for (int i = 0; i < n_; ++i) x[i] *= s;
    }

private:
    template <bool kInverse>
    void run(Bin* x) const {
        for (int i = 0; i < n_; ++i) if (i < swap_[i]) std::swap(x[i], x[swap_[i]]);
        for (int len = 2; len <= n_; len <<= 1) {
            const int half = len / 2, step = n_ / len;
            for (int i = 0; i < n_; i += len) {
                for (int k = 0; k < half; ++k) {
                    const Bin t = turn_[k * step];
                    const float tr = t.real(), ti = kInverse ? -t.imag() : t.imag();
                    const Bin b = x[i + k + half];
                    const Bin m(b.real() * tr - b.imag() * ti, b.real() * ti + b.imag() * tr);
                    x[i + k + half] = x[i + k] - m;
                    x[i + k] += m;
                }
            }
        }
    }

    int n_;
    std::vector<Bin> turn_;
    std::vector<int> swap_;
};

}  // namespace aurio
