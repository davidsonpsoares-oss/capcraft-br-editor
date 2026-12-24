// SPDX-License-Identifier: AGPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 Jareer Abdullah and Concat contributors

//! The Fase 0 export timing lines: what each step of a frame cost, summed
//! and written to the log every [`REPORT_EVERY`] frames and at the end.
//!
//! Nothing here changes what the export does. The lines are off unless the
//! log flag asks for them: `debug.capcraft.export_timing` reads `1` on a
//! phone (`adb shell setprop debug.capcraft.export_timing 1`), and the
//! environment variable `CAPCRAFT_EXPORT_TIMING` is set on a desktop. The
//! flag is read once, so a measurement run is either all measured or not
//! at all.

use std::sync::OnceLock;
use std::time::Duration;

/// How many frames between one report and the next.
pub(crate) const REPORT_EVERY: i64 = 300;

/// Whether the timing lines were asked for.
pub(crate) fn enabled() -> bool {
    static ENABLED: OnceLock<bool> = OnceLock::new();
    *ENABLED.get_or_init(read_flag)
}

#[cfg(target_os = "android")]
fn read_flag() -> bool {
    // Bionic's property reader; every Android process links it, so the
    // crate needs no dependency of its own for one lookup.
    unsafe extern "C" {
        fn __system_property_get(
            name: *const std::ffi::c_char,
            value: *mut std::ffi::c_char,
        ) -> std::ffi::c_int;
    }
    let name = c"debug.capcraft.export_timing";
    // The longest value Android's property service holds.
    let mut value = [0 as std::ffi::c_char; 92];
    // SAFETY: both pointers are live for the call, and the buffer is the
    // length the property service documents.
    let length = unsafe { __system_property_get(name.as_ptr(), value.as_mut_ptr()) };
    length > 0 && unsafe { std::ffi::CStr::from_ptr(value.as_ptr()) } == c"1"
}

#[cfg(not(target_os = "android"))]
fn read_flag() -> bool {
    std::env::var("CAPCRAFT_EXPORT_TIMING").is_ok_and(|value| !value.is_empty() && value != "0")
}

/// What each step of an export cost so far, summed over its frames.
#[derive(Clone, Copy, Default)]
pub(crate) struct FrameTimes {
    /// Reading the source picture out of the decoder.
    pub(crate) decode: Duration,
    /// Drawing the frame, the GPU readback included.
    pub(crate) compose: Duration,
    /// Copying the drawn frame into the encoder's AVFrame.
    pub(crate) copy: Duration,
    /// swscale converting that AVFrame to the encoder's pixel format.
    pub(crate) sws: Duration,
    /// Sending the frame to the encoder and writing what it had ready.
    pub(crate) encode: Duration,
    /// How many frames are in the sums.
    pub(crate) frames: i64,
}

impl FrameTimes {
    /// The line a report writes, exactly as Fase 0 asks for it.
    pub(crate) fn line(&self) -> String {
        format!(
            "export-timing decode={}ms compose={}ms copy={}ms sws={}ms encode={}ms frames={}",
            self.decode.as_millis(),
            self.compose.as_millis(),
            self.copy.as_millis(),
            self.sws.as_millis(),
            self.encode.as_millis(),
            self.frames,
        )
    }
}

/// A clock, taken only when the flag asked for one.
pub(crate) fn clock(on: bool) -> Option<std::time::Instant> {
    on.then(std::time::Instant::now)
}

/// Adds what `clock` has measured to `slot`, if there was a clock.
pub(crate) fn add(slot: &mut Duration, clock: Option<std::time::Instant>) {
    if let Some(clock) = clock {
        *slot += clock.elapsed();
    }
}

/// Says the flag was seen, so a run's logs prove the measurement was on.
pub(crate) fn announce(total_frames: i64) {
    log::info!(
        "export-timing: on, {total_frames} frames to draw, reporting every {REPORT_EVERY}"
    );
}

/// Writes the sums and the GPU wait a compositor has seen so far.
pub(crate) fn report(times: &FrameTimes, read_back_wait: Duration) {
    log::info!("{}", times.line());
    log::info!(
        "export-timing gpu-readback-wait={}ms frames={}",
        read_back_wait.as_millis(),
        times.frames,
    );
}

/// Writes how long each stage of the export took, once it has finished.
pub(crate) fn report_stages(
    rendering: Duration,
    mixing: Duration,
    muxing: Duration,
    total: Duration,
) {
    log::info!("export-stage rendering={}ms", rendering.as_millis());
    log::info!("export-stage mixing={}ms", mixing.as_millis());
    log::info!("export-stage muxing={}ms", muxing.as_millis());
    log::info!("export-stage total={}ms", total.as_millis());
}
