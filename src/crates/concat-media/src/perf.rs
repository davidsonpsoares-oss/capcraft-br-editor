// SPDX-License-Identifier: AGPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 CapCraft contributors

//! Runtime switches for editor performance changes.

use std::sync::atomic::{AtomicU32, Ordering};

/// Pre-open the source at an upcoming playback cut.
pub const EARLY_OPEN: u32 = 1;
/// Restore the per-format decoder seat limit after successful opens.
pub const SEAT_RECOVER: u32 = 2;
/// Use active timeline videos to calculate blocking preparation.
pub const PREP_TIMELINE: u32 = 4;
/// Retry thumbnails after a transient failure or proxy adoption.
pub const THUMB_RETRY: u32 = 8;
/// Include performance diagnostics in the app log.
pub const PERF_LOG: u32 = 16;

// Bits 32 through 512 are reserved for R1–R4.

/// Resolve a ten-bit HDR picture to SDR straight from its planes, on several
/// threads, with no library scaler in between.
pub const HDR_DIRECT: u32 = 1024;
/// Decode HDR HEVC on the chip once its P010 has matched the CPU's picture.
/// Needs [`HDR_DIRECT`], the only reader of that P010.
pub const HDR_CHIP: u32 = 2048;
/// Write an SDR file's proxy with the chip's encoder too, as an HDR one's is.
pub const PROXY_CHIP: u32 = 4096;
/// Hand a ten-bit HDR picture to the compositor in its own signal, fitted and
/// no more, for the GPU to resolve. Needs [`HDR_DIRECT`]; only where the
/// caller asks for deep frames.
pub const HDR_GPU: u32 = 8192;
/// Convert the next HDR pictures while the chip decodes the ones after, for
/// a reader that asks ([`crate::DecodeOptions::ahead`]) on a phone with the
/// memory for a few 4K pictures more.
pub const HDR_AHEAD: u32 = 16384;
/// Get everything a play needs ready before it starts: the preview's second
/// compositor made while the picture is still, never inside a play, and the
/// first moving picture decoded before the sound. `setprop
/// debug.capcraft.play_warm 0` before the app starts turns it off.
pub const PLAY_WARM: u32 = 32768;
/// Let go while playing of what the play does not read again: its own frames
/// the playhead has passed, the paused picture's readers and most of the
/// compositors' textures. `setprop debug.capcraft.play_lean 0` turns it off.
pub const PLAY_LEAN: u32 = 65536;
/// Two callers wanting the same reader open it once: the second waits for
/// the first's instead of opening a decoder to throw away. `setprop
/// debug.capcraft.open_once 0` turns it off.
pub const OPEN_ONCE: u32 = 131072;
/// Isolate voice through the 48 kHz network where the phone has the memory
/// for it. Off until it has been heard and timed on phones; `setprop
/// debug.capcraft.voice_wide 1` before the app starts turns it on.
pub const VOICE_WIDE: u32 = 262144;
static FLAGS: AtomicU32 = AtomicU32::new(0);

/// Turns one bit on or off and leaves the rest: for a switch the user has.
pub fn switch(bit: u32, on: bool) {
    if on {
        FLAGS.fetch_or(bit, Ordering::Relaxed);
    } else {
        FLAGS.fetch_and(!bit, Ordering::Relaxed);
    }
}

/// Apply the app's complete mask for this process, less the bits a system
/// property turns off, so that one build can be measured both ways.
pub fn set(mask: u32) {
    #[cfg(target_os = "android")]
    let mask = [
        (c"debug.capcraft.play_warm", PLAY_WARM),
        (c"debug.capcraft.play_lean", PLAY_LEAN),
        (c"debug.capcraft.open_once", OPEN_ONCE),
    ]
    .into_iter()
    .filter(|(name, _)| crate::decode::android_color_flag(name, c"0"))
    .fold(mask, |mask, (_, bit)| mask & !bit);
    #[cfg(target_os = "android")]
    let mask = if crate::decode::android_color_flag(c"debug.capcraft.voice_wide", c"1") {
        mask | VOICE_WIDE
    } else {
        mask
    };
    FLAGS.store(mask, Ordering::Relaxed);
}

/// Return the current mask.
pub fn mask() -> u32 {
    FLAGS.load(Ordering::Relaxed)
}

/// Whether the given bit is active.
pub fn enabled(bit: u32) -> bool {
    mask() & bit != 0
}

/// Existing playback probe, read once per process.
pub fn timing_enabled() -> bool {
    static ENABLED: std::sync::OnceLock<bool> = std::sync::OnceLock::new();
    *ENABLED.get_or_init(|| {
        #[cfg(target_os = "android")]
        { crate::decode::android_color_flag(c"debug.capcraft.playback_timing", c"1") }
        #[cfg(not(target_os = "android"))]
        std::env::var("CAPCRAFT_PLAYBACK_TIMING").is_ok_and(|value| !value.is_empty() && value != "0")
    })
}

/// Whether to emit the reader and preview events to the shared app log.
pub fn logging() -> bool { enabled(PERF_LOG) || timing_enabled() }

pub(crate) fn opaque(value: impl std::hash::Hash) -> u64 {
    use std::hash::{BuildHasher, BuildHasherDefault, DefaultHasher};
    BuildHasherDefault::<DefaultHasher>::default().hash_one(value)
}

#[cfg(test)]
pub(crate) static TEST_MASK: std::sync::Mutex<()> = std::sync::Mutex::new(());

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn flags_start_off_and_respect_the_mask() {
        let _guard = TEST_MASK.lock().unwrap();
        assert_eq!(mask(), 0);
        set(EARLY_OPEN | THUMB_RETRY);
        let enabled_flags = [EARLY_OPEN, SEAT_RECOVER, PREP_TIMELINE, THUMB_RETRY, PERF_LOG].map(enabled);
        switch(PERF_LOG, true);
        switch(THUMB_RETRY, false);
        assert_eq!(mask(), EARLY_OPEN | PERF_LOG);
        set(0);
        assert_eq!(enabled_flags, [true, false, false, true, false]);
        assert!(!enabled(EARLY_OPEN));
    }
}
