// SPDX-License-Identifier: AGPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 Jareer Abdullah and Concat contributors

//! The performance log: which decoder each reader opened, on what, and how
//! long it took.
//!
//! Off unless asked. `DEBUG_PERF` is the switch: on a phone the system
//! property `debug.capcraft.perf` reads `1` (`adb shell setprop
//! debug.capcraft.perf 1`), and on a desktop the environment variable
//! `CAPCRAFT_PERF` is set and not `0`. It is read once per process, so it
//! is set before the app starts, like the export's timing flag. Every line
//! goes to logcat under the tag [`PERF_TAG`] on a phone, so a session
//! filters with `adb logcat -s CCBR_PERF`, and through the ordinary log
//! elsewhere. On a phone the lines do not reach the engine's log file -
//! they are written straight to logcat, which is where a session takes
//! them from.
//!
//! Nothing here changes what the engine does, only what it says: the lines
//! are written where a decoder opens or a stage runs, never on a path that
//! decides anything.

use ffmpeg_the_third as ffmpeg;

/// The logcat tag every performance line carries.
pub const PERF_TAG: &str = "CCBR_PERF";

#[cfg(target_os = "android")]
use std::ffi::c_char;

#[cfg(target_os = "android")]
unsafe extern "C" {
    fn __system_property_get(name: *const c_char, value: *mut c_char) -> std::ffi::c_int;
}

#[cfg(target_os = "android")]
#[link(name = "log")]
unsafe extern "C" {
    fn __android_log_write(
        priority: std::ffi::c_int,
        tag: *const c_char,
        text: *const c_char,
    ) -> std::ffi::c_int;
}

/// Whether the performance log was asked for; see the module doc. Read once
/// per process: a property set later does not turn it on.
pub fn debug_perf() -> bool {
    static ON: std::sync::OnceLock<bool> = std::sync::OnceLock::new();
    *ON.get_or_init(read_debug_perf)
}

#[cfg(target_os = "android")]
fn read_debug_perf() -> bool {
    let name = c"debug.capcraft.perf";
    // The longest value Android's property service holds.
    let mut value = [0 as c_char; 92];
    // SAFETY: both pointers are live for the call, and the buffer is the
    // length the property service documents.
    let length = unsafe { __system_property_get(name.as_ptr(), value.as_mut_ptr()) };
    length > 0 && unsafe { std::ffi::CStr::from_ptr(value.as_ptr()) } == c"1"
}

#[cfg(not(target_os = "android"))]
fn read_debug_perf() -> bool {
    std::env::var("CAPCRAFT_PERF").is_ok_and(|value| !value.is_empty() && value != "0")
}

/// Writes one performance line; see the module doc. Not for a real-time
/// thread: it formats and, on a phone, allocates and takes liblog's lock -
/// callers on the audio callback amortise it to a line a second.
pub fn record(line: &str) {
    #[cfg(target_os = "android")]
    {
        use std::ffi::CString;
        /// Android's `ANDROID_LOG_INFO`.
        const INFO: std::ffi::c_int = 4;
        let (Ok(tag), Ok(text)) = (CString::new(PERF_TAG), CString::new(line)) else {
            return;
        };
        // SAFETY: both strings are live for the call, and liblog copies
        // them before it returns.
        unsafe { __android_log_write(INFO, tag.as_ptr(), text.as_ptr()) };
    }
    #[cfg(not(target_os = "android"))]
    log::info!(target: "concat_media::trace", "{line}");
}

/// The MIME type Android's codec list names `codec` by, or the codec's own
/// short name where Android has none.
pub fn mime(codec: ffmpeg::codec::Id) -> &'static str {
    use ffmpeg::codec::Id;
    match codec {
        Id::H264 => "video/avc",
        Id::HEVC => "video/hevc",
        Id::VP8 => "video/x-vp8",
        Id::VP9 => "video/x-vp9",
        Id::AV1 => "video/av01",
        Id::MPEG2VIDEO => "video/mpeg2",
        Id::MPEG4 => "video/mp4v-es",
        other => other.name(),
    }
}

/// The sample depth of `format`, as libavutil's descriptor says it: the
/// bit depth a codec profile is named after. 8 where the format has no
/// descriptor.
pub fn depth(format: ffmpeg::format::Pixel) -> u8 {
    // SAFETY: a plain format enum; the descriptor libavutil answers for it
    // is static data, or null for a format it does not know.
    unsafe {
        let descriptor = ffmpeg::sys::av_pix_fmt_desc_get(format.into());
        if descriptor.is_null() {
            8
        } else {
            // The first component carries the depth every plane's samples
            // are stored at.
            u8::try_from((*descriptor).comp[0].depth).unwrap_or(8)
        }
    }
}

/// Samples one window keeps at most; past it only the count, the maximum
/// and `over` stay exact, and p50/p95 describe the first samples of the
/// window.
const SUMMARY_SAMPLES: usize = 512;

/// How long a window collects before it writes its line.
const SUMMARY_WINDOW: std::time::Duration = std::time::Duration::from_secs(1);

/// One named stream of samples on this thread, written once a second as
/// p50/p95/max; see [`sample`].
struct Window {
    samples: [u32; SUMMARY_SAMPLES],
    len: usize,
    count: u32,
    over: u32,
    max: u32,
    started: std::time::Instant,
}

impl Default for Window {
    fn default() -> Self {
        Self::new()
    }
}

impl Window {
    fn new() -> Self {
        Self {
            samples: [0; SUMMARY_SAMPLES],
            len: 0,
            count: 0,
            over: 0,
            max: 0,
            started: std::time::Instant::now(),
        }
    }

    /// One sample in microseconds: no allocation, no lock. Past
    /// [`SUMMARY_SAMPLES`] the sample is counted in `over` only.
    fn add(&mut self, took: std::time::Duration) {
        let us = took.as_micros().min(u128::from(u32::MAX)) as u32;
        self.count += 1;
        self.max = self.max.max(us);
        match self.samples.get_mut(self.len) {
            Some(slot) => {
                *slot = us;
                self.len += 1;
            }
            None => self.over += 1,
        }
    }

    fn due(&self) -> bool {
        self.count > 0 && self.started.elapsed() >= SUMMARY_WINDOW
    }

    fn report(&mut self, label: &str, extra: &str) {
        let sorted = &mut self.samples[..self.len];
        sorted.sort_unstable();
        let (p50, p95) = (percentile(sorted, 50), percentile(sorted, 95));
        record(&format!(
            "{label} n={} p50_us={p50} p95_us={p95} max_us={} over={} {extra}",
            self.count, self.max, self.over,
        ));
        *self = Self::new();
    }
}

/// The `p`th percentile of `sorted`, nearest rank.
fn percentile(sorted: &[u32], p: usize) -> u32 {
    if sorted.is_empty() {
        return 0;
    }
    let rank = (p * sorted.len()).div_ceil(100).max(1) - 1;
    sorted[rank.min(sorted.len() - 1)]
}

/// This thread's windows, and whether the flag was on when it first asked.
struct Registry {
    on: bool,
    windows: Vec<(&'static str, Window)>,
}

thread_local! {
    /// The windows of this thread: every stage sampled here is reported here,
    /// so no lock is shared between decoding threads.
    static REGISTRY: std::cell::RefCell<Option<Registry>> =
        const { std::cell::RefCell::new(None) };
}

/// Whether the performance log is on, as this thread first read it.
fn enabled() -> bool {
    REGISTRY.with(|cell| {
        let mut borrowed = cell.borrow_mut();
        borrowed
            .get_or_insert_with(|| Registry {
                on: debug_perf(),
                windows: Vec::new(),
            })
            .on
    })
}

/// An instant to measure from, or `None` when the performance log is off:
/// the `if` that costs nothing when it is.
pub fn clock() -> Option<std::time::Instant> {
    enabled().then(std::time::Instant::now)
}

/// Adds one sample to the named window; when its second is up, the window
/// writes `label n=.. p50_us=.. p95_us=.. max_us=.. over=.. <extra>` under
/// [`PERF_TAG`] and starts over. `extra` is only called then, and must not
/// call back into this module.
pub fn sample(label: &'static str, took: std::time::Duration, extra: impl FnOnce() -> String) {
    let closed = REGISTRY.with(|cell| {
        let mut borrowed = cell.borrow_mut();
        let registry = borrowed.get_or_insert_with(|| Registry {
            on: debug_perf(),
            windows: Vec::new(),
        });
        if !registry.on {
            return None;
        }
        let index = match registry.windows.iter().position(|(name, _)| *name == label) {
            Some(index) => index,
            None => {
                registry.windows.push((label, Window::default()));
                registry.windows.len() - 1
            }
        };
        let window = &mut registry.windows[index].1;
        window.add(took);
        // Out of the borrow before the caller's work: `extra` may format,
        // and a window that closed is taken out whole.
        window.due().then(|| std::mem::take(window))
    });
    if let Some(mut window) = closed {
        let extra = extra();
        window.report(label, &extra);
    }
}

#[cfg(test)]
mod tests {
    use super::{SUMMARY_SAMPLES, Window, percentile};

    /// Nearest rank, checked on the cases the summary lines rely on.
    #[test]
    fn percentiles_are_nearest_rank() {
        assert_eq!(percentile(&[], 50), 0);
        assert_eq!(percentile(&[7], 95), 7);
        let twenty: Vec<u32> = (1..=20).collect();
        assert_eq!(percentile(&twenty, 50), 10);
        let twenty_one: Vec<u32> = (1..=21).collect();
        assert_eq!(percentile(&twenty_one, 50), 11);
        assert_eq!(percentile(&twenty, 100), 20);
    }

    /// A window past its cap counts the rest and keeps the maximum exact.
    #[test]
    fn a_window_past_its_samples_keeps_the_max_exact() {
        let mut window = Window::default();
        for value in 0..=SUMMARY_SAMPLES as u32 {
            window.add(std::time::Duration::from_micros(u64::from(value)));
        }
        assert_eq!(window.len, SUMMARY_SAMPLES);
        assert_eq!(window.over, 1);
        assert_eq!(window.max, SUMMARY_SAMPLES as u32);
    }
}
