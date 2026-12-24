// SPDX-License-Identifier: AGPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 CapCraft contributors

//! The screen's own work - playback, a playhead dragged, a transcription -
//! outranks the copies the background writes. A scrub copy or a proxy in
//! progress steps aside while the screen holds the machine's cores, and
//! goes on from where it stood when the screen lets go.

use std::sync::{Condvar, Mutex, OnceLock};
use std::time::{Duration, Instant};

// A first proxy may run during playback, never while exporting. A sleeping
// decoder still owns its frame pool, so copies must unwind before parking.
static EXPORT: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);
static COPIES: Mutex<usize> = Mutex::new(0);
static CHANGED: Condvar = Condvar::new();
const PARKED: &str = "copy interrupted for export";

pub struct ExportHold;
impl ExportHold {
    pub fn acquire() -> Self {
        let active = COPIES.lock().unwrap_or_else(|p| p.into_inner());
        EXPORT.store(true, std::sync::atomic::Ordering::Release);
        at_rest();
        // Never hang an export behind an unresponsive platform codec.
        let _wait = CHANGED.wait_timeout_while(active, Duration::from_secs(3), |n| *n != 0);
        Self
    }
}
impl Drop for ExportHold {
    fn drop(&mut self) {
        let _lock = COPIES.lock().unwrap_or_else(|p| p.into_inner());
        EXPORT.store(false, std::sync::atomic::Ordering::Release);
        CHANGED.notify_all();
    }
}

pub(crate) fn checkpoint() -> Result<(), String> {
    if EXPORT.load(std::sync::atomic::Ordering::Acquire) {
        return Err(PARKED.into());
    }
    Ok(())
}

pub(crate) fn copy_when_idle<T>(mut write: impl FnMut() -> Result<T, String>) -> Result<T, String> {
    struct Running;
    impl Drop for Running {
        fn drop(&mut self) {
            *COPIES.lock().unwrap_or_else(|p| p.into_inner()) -= 1;
            CHANGED.notify_all();
        }
    }
    loop {
        let mut active = COPIES.lock().unwrap_or_else(|p| p.into_inner());
        while checkpoint().is_err() {
            active = CHANGED.wait(active).unwrap_or_else(|p| p.into_inner());
        }
        *active += 1;
        drop(active);
        let running = Running;
        let result = write();
        drop(running);
        if !matches!(&result, Err(e) if e == PARKED) {
            return result;
        }
    }
}

/// How long one `in_use` holds the background aside: every frame playback
/// or a drag asks for refreshes it, and an app that stopped without a word -
/// a crash, a forced stop - lets the copies go again after this, not never.
const HOLDS_FOR: Duration = Duration::from_secs(5);

/// The hold the screen has: `None` when the background may run,
/// `Some(until)` when it must step aside until that instant.
fn held() -> &'static Mutex<Option<Instant>> {
    static HELD: OnceLock<Mutex<Option<Instant>>> = OnceLock::new();
    HELD.get_or_init(|| Mutex::new(None))
}

/// Woken whenever the hold is let go, so a copy stepping aside resumes
/// at once rather than at its next look at the clock.
fn free() -> &'static Condvar {
    static FREE: OnceLock<Condvar> = OnceLock::new();
    FREE.get_or_init(Condvar::new)
}

/// The screen is being used interactively: playback or a drag. Refreshed
/// by every frame it asks for; see [`step_aside`].
pub fn in_use() {
    let mut held = held()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    *held = Some(Instant::now() + HOLDS_FOR);
}

/// The screen is at rest: the background may run again right away.
pub fn at_rest() {
    {
        let mut held = held()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        *held = None;
    }
    free().notify_all();
}

/// A hold that lives as long as its guard: a transcription, which runs
/// minutes and cannot refresh the way frames do. Letting the guard go -
/// by return, by early return, by a panic unwinding - releases the
/// background at once.
pub struct Held(());

impl Held {
    /// Holds the background aside until the guard is dropped.
    pub fn hold() -> Self {
        let mut held = held()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        *held = Some(Instant::now() + Duration::from_secs(24 * 60 * 60));
        Held(())
    }
}

impl Drop for Held {
    fn drop(&mut self) {
        at_rest();
    }
}

/// What a background copy calls between frames: it returns at once when
/// the screen is at rest, sleeps until the hold is let go - and never
/// sleeps longer than half a minute without looking again.
pub fn step_aside() {
    let mut held = held()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    loop {
        if checkpoint().is_err() { return; }
        let Some(until) = *held else { return };
        let now = Instant::now();
        if now >= until {
            *held = None;
            return;
        }
        let wait = (until - now).min(Duration::from_secs(30));
        held = free()
            .wait_timeout(held, wait)
            .unwrap_or_else(|poisoned| poisoned.into_inner())
            .0;
    }
}

/// The variant a proxy in progress calls between its frames, with whether
/// the video it is being written for already has an adopted proxy. Unlike
/// [`step_aside`] it does not hold the copy back while it has none:
/// playback reads that video's full-size original until the copy lands,
/// and a copy that steps aside for the length of a play leaves it reading
/// the original for good. Once the video has its proxy - a copy being
/// written again over an unreadable one - it steps aside like any other
/// background work. Scrub copies and filmstrips keep to [`step_aside`].
pub fn step_aside_unless_proxied(proxied: bool) {
    if !proxied {
        return;
    }
    step_aside();
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::Arc;
    use std::time::Duration;

    /// At rest there is nothing to wait for: a copy steps aside and
    /// returns at once.
    #[test]
    fn a_copy_steps_aside_at_once_at_rest() {
        at_rest();
        let before = Instant::now();
        step_aside();
        assert!(before.elapsed() < Duration::from_millis(100));
    }

    /// A copy held aside by the screen goes on the moment the screen is
    /// at rest, not a moment later.
    #[test]
    fn a_held_copy_resumes_as_soon_as_the_screen_rests() {
        at_rest();
        in_use();
        let waiting = Arc::new(std::sync::Barrier::new(2));
        let gate = Arc::clone(&waiting);
        let copy = std::thread::spawn(move || {
            gate.wait();
            step_aside();
        });
        waiting.wait();
        std::thread::sleep(Duration::from_millis(200));
        assert!(
            !copy.is_finished(),
            "the copy is still held aside while the screen is in use"
        );
        at_rest();
        copy.join().expect("steps aside");
    }

    /// A guard holds the background aside, and letting it go - without a
    /// word from the screen - releases the copies again.
    #[test]
    fn a_guards_drop_releases_the_background() {
        at_rest();
        {
            let _held = Held::hold();
            let held = held()
                .lock()
                .unwrap_or_else(|poisoned| poisoned.into_inner());
            assert!(held.is_some(), "the guard holds the background aside");
        }
        let held = held()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        assert!(held.is_none(), "the drop released it again");
    }

    /// A proxy whose video has no adopted proxy yet does not step aside
    /// even while the screen holds the machine; one whose video has one
    /// waits as [`step_aside`] does, which that function's own tests
    /// cover.
    #[test]
    fn a_first_proxy_keeps_going_while_the_screen_is_used() {
        at_rest();
        in_use();
        let before = Instant::now();
        step_aside_unless_proxied(false);
        assert!(
            before.elapsed() < Duration::from_millis(100),
            "a first proxy does not wait for the screen"
        );
        at_rest();
    }
}

#[test]
fn copy_keeps_the_number_of_scrub_frames() {
    assert_eq!(copy_when_idle(|| Ok(73_u64)), Ok(73));
    assert_eq!(copy_when_idle(|| Ok(())), Ok(()));
}
