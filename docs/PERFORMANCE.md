# Performance and profiling

## Host DSP benchmark

The benchmark is dependency-free and runs on Linux:

```bash
gcc -std=c11 -O3 -Iapp/src/main/cpp \
  -c app/src/main/cpp/third_party/stb_vorbis.c \
  -o /tmp/sfz-player-stb-bench.o
g++ -std=c++20 -O3 -DNDEBUG -Iapp/src/main/cpp \
  tests/bench_dsp.cpp \
  app/src/main/cpp/effects.cpp \
  app/src/main/cpp/voice.cpp \
  app/src/main/cpp/sample.cpp \
  app/src/main/cpp/path_utils.cpp \
  /tmp/sfz-player-stb-bench.o -lm -o /tmp/sfz-player-bench
/tmp/sfz-player-bench
```

CI enforces conservative realtime thresholds for the fast voice path and the
filtered voice path.

## Perfetto on a device

The native callback emits these ATrace slices:

- `sfz.audio.callback`
- `sfz.audio.events`
- `sfz.audio.voices`
- `sfz.audio.dc`
- `sfz.audio.effects`
- `sfz.audio.record`
- `sfz.audio.meters`

It also emits `sfz.audio.active_voices` and `sfz.audio.dsp_load_permille`
counters on API 29+.

Capture a trace while playing a demanding SF2 preset with effects and recording
enabled:

```bash
./tools/capture_perfetto.sh /tmp/sfz-player.perfetto-trace
```

Open the result at <https://ui.perfetto.dev>.

What to inspect:

1. `sfz.audio.callback` duration versus the audio deadline
   (`numFrames / sampleRate`).
2. Whether `sfz.audio.voices`, `sfz.audio.effects`, or `sfz.audio.record`
   dominates the callback.
3. `sfz.audio.dsp_load_permille` and the xRun counter in Settings.
4. Long `sched` blocking gaps caused by page faults or storage.
5. Whether the sample streamer is keeping up: compare `sfz.audio.voices`
   spikes with missing or late pages.

## Baseline profile

The `baselineprofile` module scaffolds startup profile generation. With a
connected device or emulator:

```bash
./gradlew :app:generateReleaseBaselineProfile
```

Commit the generated profile under `app/src/main/baselineProfiles/` and rebuild
the release. The profile is packaged by `androidx.profileinstaller`.

## AAB and ABI splits

```bash
./gradlew :app:bundleRelease
./gradlew :app:assembleRelease -PabiSplits=true
```

The universal APK remains the default for `dist/`; the AAB and per-ABI APKs are
for store distribution and smaller installs.

## Load-time checks

The instrument dialog reports:

- load time,
- mapped sample bytes,
- sample bytes resident in owned buffers.

Changing presets within the same `.sf2` should reuse the parsed font and the
same sample views. If load time spikes again, check that the file was not
modified and that the LRU cache was not evicted by loading two other fonts.

## Regression policy

- Keep the fast voice path above the CI threshold.
- Treat a callback p99 increase of more than 20% on the same device as a
  regression.
- Re-run the benchmark and Perfetto after changes to `voice.cpp`, `sample.*`,
  `effects.cpp`, or the sample streamer.
