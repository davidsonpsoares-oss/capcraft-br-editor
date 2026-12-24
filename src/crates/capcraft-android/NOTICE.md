# CapCraft for Android: notices

CapCraft is free software: you can redistribute it and/or modify it under the terms of the GNU
Affero General Public License, version 3 or (at your option) any later version, as published by
the Free Software Foundation (`LICENSE`). It is built on the engine of Concat (Jareer and Concat
contributors, AGPL-3.0-or-later); the engine's own third-party notices are in
`THIRD_PARTY_NOTICES.md`.

CapCraft BR is a modified build, made in Brazil, of CapCraft for Android (ArtCraft Team and the CapCraft
contributors, AGPL-3.0-or-later, https://github.com/artcraft-android/capcraft-android), changed from December
2026 on. It is not made or endorsed by them. 27 of its effects and transitions, and some fixes, come from CapCraft
Forge (AGPL-3.0, https://github.com/android-forge/capcraft-forge). Its source is at
https://github.com/davidsonpsoares-oss/capcraft-br-editor.

CapCraft BR is not affiliated with, endorsed by or connected to ByteDance or CapCut.

## In the Android app

| Component | Licence | Use |
|---|---|---|
| Lucide icons (Lucide Contributors, portions Cole Bemis / Feather) | ISC (`LICENSE-lucide.txt`) | the app's icons, as vector paths |
| Material Symbols (Google) | Apache-2.0 (`LICENSE-material-symbols.txt`) | some of the app's icons, as vector paths |
| Material icons' camera glyph (Google) | Apache-2.0 (`LICENSE-material-symbols.txt`) | the launcher icon, redrawn with its body hollow |
| Kotlin standard library and coroutines (JetBrains) | Apache-2.0 | the app's code |
| AndroidX, Jetpack Compose, Material 3 (Google) | Apache-2.0 | the app's interface |
| JNA (Java Native Access) | Apache-2.0 | calling the engine from Kotlin |
| UniFFI (Mozilla) | MPL-2.0 | the engine's Kotlin bindings |
| `gif` and `png` crates (image-rs contributors) | MIT OR Apache-2.0 | writing GIF exports and freeze-frame stills |
| sherpa-onnx (Xiaomi Corporation, k2-fsa) | Apache-2.0 | running the speech-enhancement model for Isolate voice |

Models downloaded on first use (speech recognition, voices, background removal, picture enhancement) come with the
licences listed in `THIRD_PARTY_NOTICES.md`. Isolate voice downloads GTCRN (Xiaobin Rong and contributors, MIT), as
converted and published by the sherpa-onnx project; with the 48 kHz option on, it downloads DPDFNet-2 instead (Ceva,
Apache-2.0, https://github.com/ceva-ip/DPDFNet), published by the same project.

The sounds in `assets/sfx` are 72 of the SFX Kit by Wyzowl (CC0 1.0, https://github.com/wyzowl/sfx-kit, commit
92780e7ab0cdfb557497a988089c47f46e8c7412), converted from WAV to AAC.

The interface is set in Figtree (SIL Open Font License 1.1, Copyright 2022 The Figtree Project Authors,
https://github.com/erikdkennedy/figtree); see `assets/fonts-ui/`.

## SnapPlayer (codec probe)

The start-up codec and memory probe in `engine/DeviceCapabilities.kt`, and the vendor-name test that
accompanies it, are adapted from SnapPlayer (Apache-2.0), Copyright 2026 SnapPlayer contributors.
CapCraft keeps its own Rust/wgpu engine and its software fallback; only the capability probe and the
vendor-name classification were adapted.

SnapPlayer's notice:

> SnapPlayer
> Copyright 2026 SnapPlayer contributors
>
> This product includes software developed for hardware-only Android video
> playback using the public Android MediaCodec, EGL, and OpenGL ES APIs.
>
> Qualcomm vendor parameter names (`vendor.qti-ext-*`) are documented public
> protocol keys from Qualcomm's MediaCodec vendor extensions. SnapPlayer is
> not affiliated with Qualcomm Technologies, Inc.
>
> Snapdragon, Adreno, and Qualcomm are trademarks of Qualcomm Incorporated.
> Android is a trademark of Google LLC.
