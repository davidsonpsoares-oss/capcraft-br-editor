//! Export-only settings. Never affect a concurrent preview or thumbnail.
use std::cell::Cell;

pub const MEMORY: u32 = 2;
pub const P010: u32 = 4;
pub const READBACK: u32 = 8;
pub const NV12: u32 = 16;
pub const PIPELINE: u32 = 32;
pub const ADAPTIVE: u32 = 64;

thread_local! { static FLAGS: Cell<u32> = const { Cell::new(0) }; }
pub fn flags() -> u32 { FLAGS.get() }
pub fn enabled(flag: u32) -> bool { flags() & flag != 0 }

pub fn scoped<T>(flags: u32, run: impl FnOnce() -> T) -> T {
    struct Reset(u32);
    impl Drop for Reset {
        fn drop(&mut self) { FLAGS.set(self.0); }
    }
    let _reset = Reset(FLAGS.replace(flags));
    run()
}

#[test]
fn astra_scope_does_not_leak() {
    scoped(MEMORY, || {
        assert!(enabled(MEMORY));
        assert_eq!(std::thread::spawn(flags).join().unwrap(), 0);
        scoped(0, || assert!(!enabled(MEMORY)));
        assert!(enabled(MEMORY));
    });
    assert_eq!(flags(), 0);
}

pub const TRIPLE: u32 = 128;
pub fn depth() -> usize {
    if !enabled(READBACK) { 1 } else if enabled(TRIPLE) { 3 } else { 2 }
}

static PRESSURE: std::sync::atomic::AtomicU32 = std::sync::atomic::AtomicU32::new(0);

/// The Android exporter is single-flight. 0 normal, 1 moderate, 2 high.
pub fn pressure(level: u32) {
    PRESSURE.store(level.min(2), std::sync::atomic::Ordering::Release);
}

pub fn budget(maximum: usize) -> usize {
    if !enabled(ADAPTIVE) { return maximum; }
    maximum.saturating_sub(PRESSURE.load(std::sync::atomic::Ordering::Acquire) as usize).max(1)
}

#[test]
fn astra_pressure_never_stops_drain() {
    scoped(ADAPTIVE, || {
        pressure(2);
        assert_eq!(budget(3), 1);
        assert_eq!(budget(1), 1);
        pressure(1);
        assert_eq!(budget(3), 2);
        pressure(0);
        assert_eq!(budget(3), 3);
    });
}

pub const RELEASE: u32 = 1;

/// Whether this binary is the QA build that may take bits away from an
/// export's mask through `debug.capcraft.astra_mask`: set at compile time
/// with `CAPCRAFT_QA_ASTRA=1`. A delivery build ignores the property even
/// when it is set.
pub const QA_BUILD: bool = is_one(option_env!("CAPCRAFT_QA_ASTRA"));

/// Whether a compile-time variable is exactly "1"; `str` is not yet
/// comparable in a constant, its bytes are.
const fn is_one(value: Option<&str>) -> bool {
    match value {
        Some(text) => matches!(text.as_bytes(), [b'1']),
        None => false,
    }
}

/// The QA build's mask from the device property, read when a job is
/// accepted; None in a delivery build, or when the property is unset or not
/// a number. Never stored.
pub fn qa_mask() -> Option<u32> {
    if !QA_BUILD {
        return None;
    }
    read_qa_mask()
}

#[cfg(target_os = "android")]
fn read_qa_mask() -> Option<u32> {
    // Bionic's property reader, as the timing property is read.
    unsafe extern "C" {
        fn __system_property_get(
            name: *const std::ffi::c_char,
            value: *mut std::ffi::c_char,
        ) -> std::ffi::c_int;
    }
    let name = c"debug.capcraft.astra_mask";
    // The longest value Android's property service holds.
    let mut value = [0 as std::ffi::c_char; 92];
    // SAFETY: both pointers are live for the call, and the buffer is the
    // length the property service documents.
    let length = unsafe { __system_property_get(name.as_ptr(), value.as_mut_ptr()) };
    if length <= 0 {
        return None;
    }
    unsafe { std::ffi::CStr::from_ptr(value.as_ptr()) }.to_str().ok()?.trim().parse().ok()
}

#[cfg(not(target_os = "android"))]
fn read_qa_mask() -> Option<u32> {
    std::env::var("CAPCRAFT_ASTRA_MASK").ok()?.trim().parse().ok()
}

/// The mask an export runs with: what the app asked for - already the
/// device profile's, and zero when the user turned the fast mode off - with
/// the QA mask only ever taking bits away, never adding one the profile or
/// the job refused.
pub fn effective(requested: u32, qa: Option<u32>) -> u32 {
    requested & qa.unwrap_or(u32::MAX) & 0xFF
}

/// Whether a failed export with `mask` is tried once more through the
/// classic renderer: only when it ran with some fast bit, was not
/// cancelled, and failed for a reason a slower route can get past. A media
/// that will not read, a full disk or a refused output are not repeated.
pub fn retries_classic(mask: u32, cancelled: bool, error: &str) -> bool {
    if mask == 0 || cancelled {
        return false;
    }
    let error = error.to_ascii_lowercase();
    const FINAL: [&str; 9] = [
        "no space",
        "enospc",
        "disk full",
        "no such file",
        "not found",
        "invalid data",
        "could not open",
        "permission denied",
        "publish",
    ];
    !FINAL.iter().any(|word| error.contains(word))
}

#[test]
fn a_delivery_build_ignores_the_qa_property() {
    if !QA_BUILD {
        assert_eq!(qa_mask(), None);
    }
    // zero stays zero whatever QA says; QA never adds a bit
    assert_eq!(effective(0, Some(255)), 0);
    assert_eq!(effective(0, None), 0);
    assert_eq!(effective(MEMORY | P010, Some(255)), MEMORY | P010);
    assert_eq!(effective(MEMORY | P010, Some(1)), 0);
    assert_eq!(effective(RELEASE | MEMORY, Some(RELEASE)), RELEASE);
    assert_eq!(effective(255, None), 255);
    // every one of the eight bits can be taken away on its own
    for bit in 0..8 {
        let one = 1u32 << bit;
        assert_eq!(effective(255, Some(255 & !one)), 255 & !one);
        assert_eq!(effective(one, Some(one)), one);
    }
}

#[test]
fn only_a_recoverable_fast_failure_is_tried_again_once() {
    assert!(retries_classic(MEMORY, false, "the hardware encoder stopped taking frames"));
    assert!(!retries_classic(0, false, "the hardware encoder stopped taking frames"));
    for _ in 0..3 {
        assert!(!retries_classic(255, true, "cancelled"));
    }
    for error in [
        "write failed: No space left on device",
        "could not open /x.mp4: No such file or directory",
        "Invalid data found when processing input",
        "publish failed",
    ] {
        assert!(!retries_classic(255, false, error), "{error}");
    }
}

#[test]
fn a_scope_is_reset_after_an_error_and_never_reaches_a_child_thread() {
    let result: Result<(), String> = scoped(RELEASE | MEMORY, || {
        assert_eq!(std::thread::spawn(flags).join().unwrap(), 0);
        Err("failed".to_owned())
    });
    assert!(result.is_err());
    assert_eq!(flags(), 0);
    let panicked = std::panic::catch_unwind(|| scoped(MEMORY, || panic!("boom")));
    assert!(panicked.is_err());
    assert_eq!(flags(), 0);
}
