# MiniDAW Studio (native)

Tulis ulang native Android (Kotlin, tanpa WebView) dari MiniDAW Studio.
Package `com.vinzzbeatz.studio` — sama seperti versi WebView, jadi bisa
install sebagai update aplikasi yang sama.

> Catatan: project lama dari versi WebView tidak ikut pindah — format
> simpanannya beda total, versi native mulai dari kosong.

## Tahap 1 — sudah jadi

- Track (tambah, instrumen, volume, mute) + playlist/timeline + clip + garis bar
- Piano roll: tap tambah not, geser not (nada/waktu), hapus not, preview not
- Synth nyata: oscillator sine/saw/square + ADSR lewat AudioTrack
- Transport Play/Stop, metronome + BPM + tap tempo
- Simpan/buka project (JSON), lagu contoh (BPM 128, 8 bar)
- Export WAV (PCM render) dan MIDI (.mid SMF format 1)
- Tampilan gelap MiniDAW (#17181C, oranye/hijau lembut)

## Roadmap tahap 2 — belum masuk

Synth vokal formant, Audio-to-MIDI, MPCS pitch corrector (pYIN + TD-PSOLA),
harmoni acapella, Sample Vault / import sample, efek (reverb/delay),
master pitch.

## Build

- GitHub Actions: workflow `.github/workflows/build.yml` ("Build MiniDAW
  Native APK") jalan di tiap push ke `main`, APK ada di Artifacts
  (`MiniDAW-Native-APK`).
- Lokal: `./gradlew assembleDebug` (butuh JDK 17 + Android SDK 34).
  APK hasil: `app/build/outputs/apk/debug/app-debug.apk`.

## Stack

Kotlin 1.9.22, AGP 8.5.2, Gradle 8.7, compileSdk/targetSdk 34, minSdk 24,
AndroidX (appcompat, recyclerview, core-ktx).
