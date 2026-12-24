// SPDX-License-Identifier: AGPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 Jareer and Concat contributors
// SPDX-FileCopyrightText: 2026 CapCraft contributors

//! Sound: the engine's player, one per process, started on first use. It
//! keeps the clock the editor follows while playing: the app asks for the
//! position each frame and draws the picture for it.
//!
//! Whatever the open session makes audible is handed to the player after
//! every edit ([`sync`]), so play always sounds like the timeline.

use std::path::PathBuf;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Arc, OnceLock};
use std::time::Instant;

use concat_host::playback::{ClipSpec, GainKey, Playback, PlaybackEvents};
use concat_host::session::Session;

use crate::{MobileError, context, micros, seconds};

/// What the player reports that the app should hear about.
#[uniffi::export(with_foreign)]
pub trait PlaybackListener: Send + Sync {
    /// A failure the user should see (the sound device went away, a file
    /// would not decode).
    fn on_error(&self, message: String);
}

struct Events {
    listener: std::sync::Mutex<Option<Arc<dyn PlaybackListener>>>,
}

impl PlaybackEvents for Events {
    fn position(&self, _seconds: f64) {}

    fn error(&self, message: String) {
        log::warn!("playback: {message}");
        let listener = self
            .listener
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner())
            .clone();
        if let Some(listener) = listener {
            listener.on_error(message);
        }
    }
}

static EVENTS: std::sync::OnceLock<Arc<Events>> = std::sync::OnceLock::new();

fn events() -> Arc<Events> {
    Arc::clone(EVENTS.get_or_init(|| {
        Arc::new(Events {
            listener: std::sync::Mutex::new(None),
        })
    }))
}

/// Set once the sound device has failed to open: edits then stop trying,
/// and play says why.
static FAILED: std::sync::OnceLock<String> = std::sync::OnceLock::new();

/// The player, started if it was not. A device that will not open (or a
/// panic inside it) is an error, never a crash, and is not retried on every
/// edit.
fn player() -> Result<Arc<Playback>, MobileError> {
    let context = context()?;
    let mut slot = context
        .playback
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    if let Some(player) = slot.as_ref() {
        return Ok(Arc::clone(player));
    }
    if let Some(reason) = FAILED.get() {
        return Err(MobileError::Failed(reason.clone()));
    }
    let events: Arc<dyn PlaybackEvents> = events();
    let started =
        std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| Playback::start(events)));
    let player = match started {
        Ok(Ok(player)) => player,
        Ok(Err(message)) => {
            let reason = format!("Sound is not available: {message}");
            let _ = FAILED.set(reason.clone());
            return Err(MobileError::Failed(reason));
        }
        Err(_) => {
            let reason = "Sound is not available on this device.".to_owned();
            let _ = FAILED.set(reason.clone());
            return Err(MobileError::Failed(reason));
        }
    };
    *slot = Some(Arc::clone(&player));
    Ok(player)
}

/// The player when it has been started, without starting it.
fn running() -> Option<Arc<Playback>> {
    let context = context().ok()?;
    context
        .playback
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner())
        .clone()
}

/// Hands the session's audible clips to the player, when it is running.
pub(crate) fn sync(session: &Session) {
    let player = match running() {
        Some(player) => player,
        None => match player() {
            Ok(player) => player,
            Err(_) => return,
        },
    };
    let specs = specs(session);
    let path = PathBuf::from(session.path());
    let _ = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        player.set_clips(path, specs)
    }));
}

/// The clips a session makes audible, as the player takes them: through the
/// exporter's own cut into pieces, so a speed curve sounds as it will in
/// the file.
fn specs(session: &Session) -> Vec<ClipSpec> {
    session
        .flattened_clips()
        .iter()
        .filter(|clip| {
            !clip.muted
                && (clip.kind == concat_export::ClipKind::Audio
                    || (clip.kind == concat_export::ClipKind::Video
                        && clip.has_audio.unwrap_or(true)))
        })
        .flat_map(concat_export::audio_pieces)
        .map(|piece| ClipSpec {
            // a file of the timeline's, not a mix under sound layers
            bus: None,
            path: piece.path.to_string_lossy().into_owned(),
            audio_stream: piece.stream.map(|index| index as u32),
            start: piece.start,
            duration: piece.duration,
            source_start: piece.source_start,
            volume: piece.volume as f32,
            volume_curve: piece
                .volume_curve
                .keys()
                .iter()
                .map(|key| GainKey {
                    at: key.at,
                    gain: key.value,
                    ease: [key.ease.x1, key.ease.y1, key.ease.x2, key.ease.y2],
                })
                .collect(),
            fade_in: piece.fade_in,
            fade_out: piece.fade_out,
            speed: piece.speed,
            preserve_pitch: piece.preserve_pitch,
            chain: piece.filter_chain,
        })
        .collect()
}

/// Tells `listener` about the player's failures from now on.
#[uniffi::export]
pub fn set_playback_listener(listener: Arc<dyn PlaybackListener>) {
    *events()
        .listener
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner()) = Some(listener);
}

/// The longest a play waits for its first moving picture before the sound
/// starts without it.
const WARM_LIMIT: std::time::Duration = std::time::Duration::from_millis(300);

/// Starts playing from `at_us`, once the first moving picture is ready or
/// [`WARM_LIMIT`] is up.
#[uniffi::export]
pub fn play(at_us: i64) -> Result<(), MobileError> {
    let player = player()?;
    let at = seconds(at_us).max(0.0);
    // The first moving picture before the sound: opening its decoder with
    // the clock running lost the frames of the first second.
    let _ = std::panic::catch_unwind(|| {
        crate::context().map(|context| {
            context.monitor.warm_play(
                at,
                crate::preview_prefetch() as u32,
                crate::preview_cache_bytes(),
                WARM_LIMIT,
            )
        })
    });
    player.play(at);
    Ok(())
}

/// Stops playing where it is.
#[uniffi::export]
pub fn pause() {
    if let Some(player) = running() {
        player.pause();
    }
}

/// Moves the playhead to `at_us`, playing or not.
#[uniffi::export]
pub fn seek(at_us: i64) {
    if let Some(player) = running() {
        player.seek(seconds(at_us).max(0.0));
    }
}

/// Whether the audio timing probe is on: `debug.capcraft.playback_timing`,
/// read once. Kotlin sees `playbackTimingEnabled()`.
#[uniffi::export]
pub fn playback_timing_enabled() -> bool {
    concat_host::playback::timing_enabled()
}

/// Logs one `playback-timing audio` line every two seconds, draining the
/// probe only when the line is due so the summary is the whole window.
fn report_timing(player: &Playback) {
    static START: OnceLock<Instant> = OnceLock::new();
    static NEXT_MS: AtomicU64 = AtomicU64::new(2_000);
    let now = START.get_or_init(Instant::now).elapsed().as_millis() as u64;
    if now < NEXT_MS.load(Ordering::Relaxed) {
        return;
    }
    NEXT_MS.store(now + 2_000, Ordering::Relaxed);
    let window = player.take_timing();
    if window.callbacks == 0 {
        return;
    }
    let latency_source = match window.latency_source {
        1 => "timestamp",
        2 => "estimate",
        _ => "none",
    };
    log::info!(
        "playback-timing audio source={} raw_us={} applied_us={} saturated={} callbacks={} sample_rate={} frames={} zeros={} regressions={} invalid={} latency_us={} latency_source={latency_source}",
        window.source,
        window.raw_us,
        window.applied_us,
        window.saturated,
        window.callbacks,
        window.sample_rate,
        window.frames,
        window.zeros,
        window.regressions,
        window.invalid,
        window.latency_us
    );
}

/// Where the player is now, in microseconds: the clock to draw by.
#[uniffi::export]
pub fn position_us() -> i64 {
    running().map_or(0, |player| {
        let enabled = playback_timing_enabled();
        player.set_timing_enabled(enabled);
        if enabled {
            report_timing(&player);
        }
        micros(player.position_now())
    })
}

/// Whether it is playing.
#[uniffi::export]
pub fn is_playing() -> bool {
    running().is_some_and(|player| player.is_playing())
}

/// Silences the player (the editor's mute), or lets it be heard again.
#[uniffi::export]
pub fn set_muted(muted: bool) {
    if let Some(player) = running() {
        player.set_muted(muted);
    }
}

/// Lets the player go quiet with nothing loaded: the editor closed.
#[uniffi::export]
pub fn clear_playback() {
    if let Some(player) = running() {
        player.pause();
        player.set_clips(PathBuf::new(), Vec::new());
    }
}
