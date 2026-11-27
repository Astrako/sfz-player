#pragma once

#if defined(__ANDROID__) || __has_include(<android/trace.h>)
#include <android/trace.h>
#define SFZ_HAS_ATRACE 1
#else
#define SFZ_HAS_ATRACE 0
#endif

#include <cstdint>
#include <dlfcn.h>

namespace sfz {

// Lightweight RAII wrapper around Android systrace/Perfetto sections. When
// tracing is disabled the constructor only reads one flag and the instance is
// a no-op, so it can stay in the audio callback permanently.
class TraceSection {
public:
    TraceSection(const char* name, bool enabled) : enabled_(enabled) {
#if SFZ_HAS_ATRACE
        if (enabled_) ATrace_beginSection(name);
#else
        (void)name;
#endif
    }

    ~TraceSection() {
#if SFZ_HAS_ATRACE
        if (enabled_) ATrace_endSection();
#endif
    }

    TraceSection(const TraceSection&) = delete;
    TraceSection& operator=(const TraceSection&) = delete;

private:
    bool enabled_;
};

inline bool tracingEnabled() {
#if SFZ_HAS_ATRACE
    return ATrace_isEnabled();
#else
    return false;
#endif
}

inline void traceCounter(const char* name, int64_t value) {
#if SFZ_HAS_ATRACE
    using SetCounter = void (*)(const char*, int64_t);
    static const SetCounter setCounter = reinterpret_cast<SetCounter>(
        ::dlsym(RTLD_DEFAULT, "ATrace_setCounter"));
    if (setCounter != nullptr) setCounter(name, value);
#else
    (void)name;
    (void)value;
#endif
}

} // namespace sfz
