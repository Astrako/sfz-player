#include "engine.h"

#include <jni.h>

#include <new>
#include <string>

namespace {

std::string toStdString(JNIEnv* env, jstring value) {
    if (value == nullptr) return {};
    const char* chars = env->GetStringUTFChars(value, nullptr);
    if (chars == nullptr) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}

jstring toJString(JNIEnv* env, const std::string& value) {
    return env->NewStringUTF(value.c_str());
}

sfz::AudioEngine* engineFrom(jlong handle) {
    return reinterpret_cast<sfz::AudioEngine*>(handle);
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeCreate(JNIEnv*, jobject) {
    auto* engine = new (std::nothrow) sfz::AudioEngine();
    return reinterpret_cast<jlong>(engine);
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeDestroy(JNIEnv*, jobject, jlong handle) {
    auto* engine = engineFrom(handle);
    if (engine == nullptr) return;
    engine->stop();
    delete engine;
}

JNIEXPORT jstring JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeStart(JNIEnv* env, jobject, jlong handle,
                                                          jint sampleRate, jint bufferFrames,
                                                          jint maxSampleRate, jint deviceId) {
    auto* engine = engineFrom(handle);
    if (engine == nullptr) return toJString(env, R"({"running":false,"error":"engine not available"})");
    return toJString(env, engine->start(sampleRate, bufferFrames, maxSampleRate, deviceId));
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeStop(JNIEnv*, jobject, jlong handle) {
    if (auto* engine = engineFrom(handle)) engine->stop();
}

JNIEXPORT jstring JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeLoadInstrument(JNIEnv* env, jobject, jlong handle,
                                                                    jstring path, jstring searchRoot,
                                                                    jint slot) {
    auto* engine = engineFrom(handle);
    if (engine == nullptr) return toJString(env, R"({"ok":false,"error":"engine not available"})");
    return toJString(env, engine->loadInstrument(toStdString(env, path),
                                                 toStdString(env, searchRoot), slot));
}

JNIEXPORT jstring JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeLoadInstrumentPreset(
    JNIEnv* env, jobject, jlong handle, jstring path, jint presetIndex, jint slot) {
    auto* engine = engineFrom(handle);
    if (engine == nullptr) return toJString(env, R"({"ok":false,"error":"engine not available"})");
    return toJString(env, engine->loadInstrumentPreset(toStdString(env, path), presetIndex, slot));
}

JNIEXPORT jstring JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeListSf2Presets(JNIEnv* env, jobject, jlong handle,
                                                                    jstring path) {
    auto* engine = engineFrom(handle);
    if (engine == nullptr) return toJString(env, R"({"ok":false,"presets":[],"error":"engine not available"})");
    return toJString(env, engine->listSf2PresetsJson(toStdString(env, path)));
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeUnloadInstrument(JNIEnv*, jobject, jlong handle,
                                                                      jint slot) {
    if (auto* engine = engineFrom(handle)) engine->unloadInstrument(slot);
}

JNIEXPORT jstring JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeGetStatus(JNIEnv* env, jobject, jlong handle) {
    auto* engine = engineFrom(handle);
    if (engine == nullptr) return toJString(env, R"({"running":false,"error":"engine not available"})");
    return toJString(env, engine->statusJson());
}

JNIEXPORT jstring JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeGetLoadReport(JNIEnv* env, jobject, jlong handle) {
    auto* engine = engineFrom(handle);
    if (engine == nullptr) return toJString(env, R"({"ok":false,"error":"engine not available"})");
    return toJString(env, engine->loadReportJson());
}

JNIEXPORT jfloat JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeGetLoadProgress(JNIEnv*, jobject, jlong handle) {
    auto* engine = engineFrom(handle);
    return engine ? engine->loadProgress() : 0.0f;
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeNoteOn(JNIEnv*, jobject, jlong handle, jint note,
                                                            jint velocity, jint channel) {
    if (auto* engine = engineFrom(handle)) engine->noteOn(note, velocity, channel);
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeNoteOff(JNIEnv*, jobject, jlong handle, jint note,
                                                             jint channel) {
    if (auto* engine = engineFrom(handle)) engine->noteOff(note, channel);
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeControlChange(JNIEnv*, jobject, jlong handle,
                                                                   jint channel, jint controller,
                                                                   jint value) {
    if (auto* engine = engineFrom(handle)) engine->controlChange(channel, controller, value);
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativePitchBend(JNIEnv*, jobject, jlong handle,
                                                               jint channel, jint value) {
    if (auto* engine = engineFrom(handle)) engine->pitchBend(channel, value);
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeChannelPressure(
    JNIEnv*, jobject, jlong handle, jint channel, jint value) {
    if (auto* engine = engineFrom(handle)) engine->channelPressure(channel, value);
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativePolyPressure(
    JNIEnv*, jobject, jlong handle, jint note, jint value, jint channel) {
    if (auto* engine = engineFrom(handle)) engine->polyPressure(note, value, channel);
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeAllNotesOff(JNIEnv*, jobject, jlong handle) {
    if (auto* engine = engineFrom(handle)) engine->allNotesOff();
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeAllSoundOff(JNIEnv*, jobject, jlong handle) {
    if (auto* engine = engineFrom(handle)) engine->allSoundOff();
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeSetMasterGain(JNIEnv*, jobject, jlong handle,
                                                                   jfloat db) {
    if (auto* engine = engineFrom(handle)) engine->setMasterGain(db);
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeSetPitchBendRange(JNIEnv*, jobject, jlong handle,
                                                                       jfloat semitones) {
    if (auto* engine = engineFrom(handle)) engine->setPitchBendRange(semitones);
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeSetChannelPitchBendRange(
    JNIEnv*, jobject, jlong handle, jint channel, jfloat semitones) {
    if (auto* engine = engineFrom(handle)) {
        engine->setChannelPitchBendRange(channel, semitones);
    }
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeSetPolyphony(JNIEnv*, jobject, jlong handle,
                                                                  jint voices) {
    if (auto* engine = engineFrom(handle)) engine->setPolyphony(voices);
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeSetMaxLayersPerNote(JNIEnv*, jobject,
                                                                         jlong handle,
                                                                         jint layers) {
    if (auto* engine = engineFrom(handle)) engine->setMaxLayersPerNote(layers);
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeSetPerformanceMode(JNIEnv*, jobject,
                                                                        jlong handle, jint mode) {
    if (auto* engine = engineFrom(handle)) engine->setPerformanceMode(mode);
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeSetSplitNote(JNIEnv*, jobject, jlong handle,
                                                                  jint note) {
    if (auto* engine = engineFrom(handle)) engine->setSplitNote(note);
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeSetSlotVolume(JNIEnv*, jobject, jlong handle,
                                                                   jint slot, jfloat db) {
    if (auto* engine = engineFrom(handle)) engine->setSlotVolume(slot, db);
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeSetSlotTranspose(JNIEnv*, jobject,
                                                                      jlong handle, jint slot,
                                                                      jint semitones) {
    if (auto* engine = engineFrom(handle)) engine->setSlotTranspose(slot, semitones);
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeTrimMemory(JNIEnv*, jobject, jlong handle) {
    if (auto* engine = engineFrom(handle)) engine->trimMemory();
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeResetAudioStats(JNIEnv*, jobject,
                                                                     jlong handle) {
    if (auto* engine = engineFrom(handle)) engine->resetAudioStats();
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeSetEffect(JNIEnv* env, jobject, jlong handle,
                                                               jstring name, jfloat value) {
    if (auto* engine = engineFrom(handle)) {
        engine->setEffect(toStdString(env, name), value);
    }
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeSetMetronomeParam(JNIEnv* env, jobject,
                                                                       jlong handle, jstring name,
                                                                       jfloat value) {
    if (auto* engine = engineFrom(handle)) {
        engine->setMetronomeParam(toStdString(env, name), value);
    }
}

JNIEXPORT jstring JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeStartRecording(JNIEnv* env, jobject,
                                                                    jlong handle, jstring path,
                                                                    jint format) {
    auto* engine = engineFrom(handle);
    if (engine == nullptr) {
        return toJString(env, R"({"ok":false,"error":"engine not available"})");
    }
    const auto recordingFormat = format == 4   ? sfz::RecordingFormat::OggVorbis
                                 : format == 3 ? sfz::RecordingFormat::Flac
                                 : format == 2 ? sfz::RecordingFormat::WavFloat32
                                 : format == 1 ? sfz::RecordingFormat::WavPcm24
                                               : sfz::RecordingFormat::WavPcm16;
    return toJString(env, engine->startRecording(toStdString(env, path), recordingFormat));
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeSetRecordMetronome(JNIEnv*, jobject,
                                                                       jlong handle,
                                                                       jboolean enabled) {
    if (auto* engine = engineFrom(handle)) engine->setRecordMetronome(enabled == JNI_TRUE);
}

JNIEXPORT jstring JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeStopRecording(JNIEnv* env, jobject,
                                                                   jlong handle) {
    auto* engine = engineFrom(handle);
    if (engine == nullptr) {
        return toJString(env, R"({"ok":false,"error":"engine not available"})");
    }
    return toJString(env, engine->stopRecording());
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeGetMeters(JNIEnv* env, jobject, jlong handle,
                                                               jfloatArray out) {
    auto* engine = engineFrom(handle);
    if (engine == nullptr || out == nullptr) return;
    const jsize length = env->GetArrayLength(out);
    if (length < 2) return;
    float values[5] = {0.0f, 0.0f, 0.0f, 0.0f, -70.0f};
    const int count = std::min<int>(length, 5);
    engine->copyMeters(values, count);
    env->SetFloatArrayRegion(out, 0, count, values);
}

JNIEXPORT void JNICALL
Java_com_astrako_sfzplayer_audio_NativeEngine_nativeGetWaveform(JNIEnv* env, jobject, jlong handle,
                                                                 jfloatArray out) {
    auto* engine = engineFrom(handle);
    if (engine == nullptr || out == nullptr) return;
    const jsize length = env->GetArrayLength(out);
    if (length <= 0) return;
    float* values = env->GetFloatArrayElements(out, nullptr);
    if (values == nullptr) return;
    engine->copyWaveform(values, length);
    env->ReleaseFloatArrayElements(out, values, 0);
}

} // extern "C"
