# sfz-player

Android sampler for **SFZ** and **SoundFont2 (SF2)** instruments, built with a native C++/Oboe low-latency engine and Jetpack Compose.

## Deliverable

- Signed release APK: [`dist/sfz-player-1.13.0.apk`](dist/sfz-player-1.13.0.apk)
- SHA-256: [`dist/sfz-player-1.13.0.apk.sha256`](dist/sfz-player-1.13.0.apk.sha256)
- Signature report: [`dist/APK-SIGNATURE.txt`](dist/APK-SIGNATURE.txt)
- APK metadata: [`dist/APK-INFO.txt`](dist/APK-INFO.txt)
- Full documentation: [`dist/README.md`](dist/README.md)
- Performance and profiling: [`docs/PERFORMANCE.md`](docs/PERFORMANCE.md)

Package: `com.astrako.sfzplayer` · version 1.13.0 · minSdk 26 · targetSdk 35.

## Highlights

- Native low-latency audio via Oboe/AAudio, with a lock-free audio event queue, atomic instrument snapshot and Android performance hints.
- Large-instrument optimizations: per-note region index, sample prefaulting, click-free voice stealing, same-note retrigger choking, per-note layer cap and adaptive polyphony.
- SFZ v1/v2 parser with an extended opcode set, loop crossfade, multimode voice filters, LFOs, unsupported-opcode reporting and a detailed loaded-file dialog; SoundFont2 loader with preset picker, `sm24` support, LFO generators and a note-on modulation engine for pmod/imod records.
- Dual-instrument **Layer/Split** performance mode, with per-slot volume and transpose.
- MIDI Learn for mapping hardware knobs and faders to effect parameters, plus favorites, an ordered setlist and Program Change instrument switching.
- WAV, AIFF, FLAC, OGG and MP3 samples.
- USB/Bluetooth MIDI with automatic reconnection to the last recognized device (by ID or name), standard CC performance controls (volume, pan, expression, modulation, sustain, soft pedal, brightness, resonance and pitch-bend RPN), channel/poly aftertouch, **MPE** note-per-channel expression and on-screen key feedback.
- **MIDI Clock sync:** follows incoming 24-PPQN clock and updates the metronome tempo with smoothing and a live BPM readout.
- Audio output capability detection: the sample-rate choices follow the current Android route (built-in jack, USB interface or Bluetooth), so a 48 kHz phone cannot be forced to 96 kHz but a connected 96 kHz USB interface can be selected.
- Configurable polyphony from 8 to 128 voices and a low-latency buffer setting with Auto, Minimum (one burst) and 64/128/256-frame options; the minimum mode falls back to Auto if the device reports dropouts.
- Audio focus with graceful note stopping during calls and interruptions.
- Per-instrument effects/polyphony/velocity/transpose profiles, 16/24-bit and 32-bit-float WAV, FLAC and OGG Vorbis recording with correct extension/MIME handling, optional metronome in the recording, count-in and local diagnostics export.
- Ten-band master equalizer, block-detected stereo compressor, configurable output limiter with optional lookahead, resonant low-pass/high-pass/band-pass filter, drive, phaser, tremolo, chorus, delay and reverb, plus effect presets.
- Preset import/export, undo for effect changes, quick effect toggles for dynamics and Lo-Fi, and MIDI Learn targets for compressor and limiter.
- Arpeggiator with rate, pattern, gate and latch; setlist previous/next; live MIDI monitor; full local backup/restore of settings, effects, presets, themes and profiles.
- **Chord recognition** above the piano with English note names, common triads/sevenths and slash-chord inversions.
- Dynamic SF2 modulation from live CC/pitch-wheel changes, revision-gated so unchanged voices skip the modulator pass; cached 88-key geometry and a Lo-Fi bit-depth/sample-rate effect.
- Perfetto/ATrace sections around the native audio callback stages plus a host DSP benchmark that runs in CI.
- Sample streaming: a per-slot low-priority thread follows active voice positions and prefetches the next two seconds, with bounded idle warming.
- Keyboard rendering split into a cached static key layer and a lightweight active-note overlay.
- Instrumented Compose tests for the chord bar and keyboard touch path; recording and MIDI input extracted into `RecorderController` and `MidiInputController`.
- Parsed SoundFont cache: changing SF2 presets reuses the mapping, tables and sample views instead of reparsing the whole font.
- Key/scale estimation with Roman-numeral chord progression above the keyboard; arpeggiator swing, probability and pattern length.
- Searchable Settings, sample-memory diagnostics in the load dialog, SF2 fuzzing and native golden audio tests.
- Resource filtering for the two supported locales and a low-priority recording writer thread.
- Voice fast path plus storage-specific sample readers; 64 unfiltered voices improved from ~203 µs to ~115–130 µs per block in the host benchmark.
- Perfetto capture script and performance guide, Macrobenchmark startup module, emulator CI for instrumented tests and benchmark regression thresholds.
- MIDI Clock Out with Start/Stop/Continue transport, true-peak and approximate LUFS metering.
- Library tags with search, per-key TalkBack actions, `EffectsController`/`ThemeController` extraction and a split Settings screen.
- Persistent **ARP** button on the keyboard with a bottom sheet for enable, rate, pattern, gate, swing, probability, pattern length and latch, shared with the Settings card.
- Filtered voice fast path, arm64 NEON stereo filter, block-filled envelopes, adaptive streaming windows, lazy sample mapping, debounced library writes, immutable Compose models, AAB/ABI distribution and baseline-profile scaffolding.
- Streaming resumes automatically after `trimMemory`, Settings uses a `LazyColumn`, the library loads asynchronously, duplicate sample files can be hard-linked to save storage, and MIDI playback uses a nanosecond scheduler.
- Configurable metronome with seven sounds (including a mechanical tick-tock), tap tempo, beats per bar, subdivisions and accent; the metronome auto-enabled by recording count-in stops again when the recording ends.
- Optional maximum recording duration, accessible knobs/faders with TalkBack actions and haptic feedback.
- Optional WAV + MIDI recorder with storage-location picker (app storage or any SAF folder), recording browser, sharing and deletion.
- In-app MIDI playback using the loaded instrument, plus audio playback through the device's default media player.
- Resizable on-screen keyboard with horizontal width/zoom, Classic, Ivory, Wood, Neon and Minimal skins, optional 88-key scrolling mode, note labels, seven MIDI velocity curves and user-defined accent/background/surface colors.
- **UI 2.0:** Studio and Live modes, configurable Perform dashboard, compact/comfortable/spacious density, adjustable font size and Sans/Serif/Mono typography, TalkBack and haptics.
- 22 theme options including **Material You**, light/dark variants, OLED Black, High Contrast, Vintage Amp, Studio Console, Synthwave and Paper Score.
- Saved custom themes with live preview and JSON import/export.
- Multi-touch keyboard with haptic key feedback, effects chain, effect presets.
- Foreground service + partial wake lock keeps audio/MIDI running with the screen off.
- Adaptive portrait/landscape Compose UI in English and Spanish.

## Build

```bash
export JAVA_HOME=/home/astrako/android-dev/jdk-17.0.21+9
export ANDROID_HOME=/home/astrako/android-dev/sdk
./gradlew :app:assembleRelease --no-daemon
```

The release build reads the local `keystore.properties` and `keystore/sfz-player-release.jks`. They are intentionally excluded from Git; use your own delivery key and keep the credentials out of the repository. `./gradlew :app:assembleRelease -PabiSplits=true` produces smaller per-ABI APKs.

See [`dist/README.md`](dist/README.md) for features, limitations, testing notes and credits.
