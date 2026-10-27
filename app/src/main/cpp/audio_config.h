#pragma once

#include <algorithm>

namespace sfz {

// Negative: minimum latency (one hardware burst).
// Zero: auto (two bursts, with a 64-frame floor).
// Positive: manual size, never below one burst.
inline int computeBufferTarget(int desiredBufferFrames, int burst, int capacity) {
    if (burst <= 0 || capacity <= 0) return 0;
    const int target = desiredBufferFrames < 0
                           ? burst
                           : (desiredBufferFrames > 0
                                  ? std::max(desiredBufferFrames, burst)
                                  : std::max(64, burst * 2));
    return std::min(target, capacity);
}

} // namespace sfz
