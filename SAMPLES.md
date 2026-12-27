# ViolinMate — offline instrument samples

The WAV files in `app/src/main/assets/instruments/` are adaptations of **Versilian Studios Chamber Orchestra 2, Community Edition** (VSCO 2 CE), not synthesizer-generated tones. The recordings are distributed under [CC0 1.0 Universal](https://creativecommons.org/publicdomain/zero/1.0/), including permission for modification and redistribution. These sample assets remain under CC0, independently of the app's code license.

- [Pinned original distribution](https://github.com/sgossner/VSCO-2-CE/tree/52ceb8232052f43e60090dbdccc6eff7d0252ac2) · [CC0 dedication](https://github.com/sgossner/VSCO-2-CE/blob/52ceb8232052f43e60090dbdccc6eff7d0252ac2/LICENSE) · [credits](https://github.com/sgossner/VSCO-2-CE/blob/52ceb8232052f43e60090dbdccc6eff7d0252ac2/README.md). Recorded by Sam Gossner and Simon Dalzell. Sample cutting: Elan Hickler / Soundemote. Upright piano: Simon Dalzell of Ivy Audio, Winter 2015–16 ([piano redistribution notice](https://github.com/sgossner/VSCO-2-CE/blob/52ceb8232052f43e60090dbdccc6eff7d0252ac2/Keys/Upright%20Piano/Info.txt)).
- [Solo violin, Arco Vib](https://github.com/sgossner/VSCO-2-CE/tree/52ceb8232052f43e60090dbdccc6eff7d0252ac2/Strings/Solo%20Violin/Arco%20Vib): `LLVln_ArcoVib_<note>_f.wav`, notes G3 A3 C4 E4 G4 A4 C5 E5 G5 A5 C6 E6 G6 A6 C7 → `v<midi>.wav`, keys 55 57 60 64 67 69 72 76 79 81 84 88 91 93 96. 3 s each. Approximate center pitch offsets (cents, subtracted when resampling): −1, +1, −4, +3, −5, +12, +1, +2, +2, −7, −19, +14, +7, +5, +1. Natural vibrato is retained.
- [Upright piano](https://github.com/sgossner/VSCO-2-CE/tree/52ceb8232052f43e60090dbdccc6eff7d0252ac2/Keys/Upright%20Piano): `Player_dyn2_rr1_NNN.wav` for even NNN = 016, 018, …, 038 → `p<midi>.wav` where MIDI = 21 + 2 × NNN per [MappingChart](https://github.com/sgossner/VSCO-2-CE/blob/52ceb8232052f43e60090dbdccc6eff7d0252ac2/Keys/Upright%20Piano/MappingChart.txt). 4.25 s each. Pitch offsets (cents): −3, −2, 0, 0, 0, +4, +3, +6, +12, +13, +16, +13.

## Processing and playback

Original stereo WAVs at 44.1 kHz were averaged to mono, cropped from first frame, center-pitch adjusted against equal temperament (A4 = 440 Hz), Fourier resampled, faded in/out and gain limited. Each output is a 44-byte RIFF/WAVE header followed by signed 16-bit little-endian mono PCM at 22,050 Hz. Total: 27 files, 4,234,776 bytes. No network, native plugins or external runtime codecs required. `SampleBank` loads the required notes before playback, interpolates from the closest recorded key, and crossfades the sustain for long bowed notes. Missing/unreadable samples use the additive synthesizer. The tuning reference is a steady oscillator rather than a vibrato recording.

Local JVM check from repo root with JDK 17:

```sh
mkdir -p build/player-test
javac --release 8 -d build/player-test app/src/main/java/org/violinmate/{Playback,SampleBank}.java tests/PlayerTest.java
java -ea -cp build/player-test org.violinmate.PlayerTest
```
