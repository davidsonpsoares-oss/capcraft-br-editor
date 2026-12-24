// SPDX-License-Identifier: AGPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 Jareer and Concat contributors
// SPDX-FileCopyrightText: 2026 CapCraft contributors

//! Writing the timeline to a video file: one export at a time, on a thread
//! of its own, reporting through a listener and stopping when asked.
//!
//! The file is written into the app's cache; the app publishes it to the
//! phone's Movies folder once it is finished.

use std::sync::Arc;

use concat_host::export::{ExportSpec, Progress, RateMode, VideoCodec};

use crate::library::even;
use crate::session::MobileSession;
use crate::{MobileError, context};

/// What an export reports.
#[uniffi::export(with_foreign)]
pub trait ExportListener: Send + Sync {
    /// How far along it is, 0 to 1.
    fn on_progress(&self, fraction: f32);
    /// It finished: the file written.
    fn on_done(&self, path: String);
    /// It failed or was cancelled (`cancelled` true).
    fn on_failed(&self, message: String, cancelled: bool);
}

/// How the file is made.
#[derive(Debug, Clone, uniffi::Record)]
pub struct ExportSettings {
    /// The output's short side in pixels (720, 1080, 1440, 2160); the long
    /// side follows the canvas's shape.
    pub resolution: u32,
    /// Frames a second (24, 25, 30, 50, 60).
    pub fps: u32,
    /// Target bitrate in kbps; 0 lets the encoder choose for the size.
    pub bitrate_kbps: u32,
    /// H.265 rather than H.264.
    pub hevc: bool,
    /// The file to write.
    pub output: String,
    /// The most the phone's video encoder takes, kbps, as Android's codec
    /// list reports it; 0 when unknown. A target above it was refused or
    /// left the encoder silent (the emulator's software H.264 encoder
    /// tops out at 12 Mbps, under the 12.4 suggested for 1080p30).
    pub max_bitrate_kbps: u32,
}

/// `kbps` held to what the encoder takes, when that is known.
pub fn within_encoder(kbps: u32, max_kbps: u32) -> u32 {
    if max_kbps > 0 {
        kbps.min(max_kbps)
    } else {
        kbps
    }
}

/// The size of an export at `resolution` for a `width` by `height` canvas.
#[uniffi::export]
pub fn export_size(width: u32, height: u32, resolution: u32) -> Vec<u32> {
    let short = width.min(height).max(1);
    let scale = f64::from(resolution.max(2)) / f64::from(short);
    vec![
        even((f64::from(width) * scale).round() as u32),
        even((f64::from(height) * scale).round() as u32),
    ]
}

/// A bitrate for a frame size and rate that looks right on a phone: about
/// what phone cameras record at.
#[uniffi::export]
pub fn suggested_bitrate_kbps(width: u32, height: u32, fps: u32) -> u32 {
    let pixels = f64::from(width) * f64::from(height);
    // a fifth of a bit a pixel a frame: about 12 Mbps for 1080p at 30 fps, what phone editors suggest
    let per_frame = pixels * 0.2;
    ((per_frame * f64::from(fps.max(1)) / 1000.0) as u32).clamp(1000, 120_000)
}

// Owned by the accepted job, including preparation, spawn failure and unwind.
// Never release another job's monitor from a service or UI cancellation callback.
pub(crate) struct PreviewLease(Arc<MobileSession>, concat_host::screen::ExportHold);

impl PreviewLease {
    pub(crate) fn acquire(session: &Arc<MobileSession>, flags: u32) -> Option<Self> {
        if flags & 1 == 0 {
            return None;
        }
        let lease = Self(session.clone(), concat_host::screen::ExportHold::acquire());
        session.suspend_monitor();
        Some(lease)
    }
}

impl Drop for PreviewLease {
    fn drop(&mut self) {
        self.0.restore_monitor();
    }
}

/// Starts writing `session`'s timeline as `settings` say. Refused while
/// another export runs.
#[uniffi::export]
pub fn start_export(
    session: Arc<MobileSession>,
    settings: ExportSettings,
    flags: u32,
    listener: Arc<dyn ExportListener>,
) -> Result<(), MobileError> {
    let context = context()?;
    let job = context
        .exporter
        .begin()
        .map_err(|_| MobileError::Busy("An export is already running.".to_owned()))?;
    // the mask the job runs with, resolved once here as the app resolved it
    // before suspending its own work (resolve_export_flags): a QA build may
    // only take bits away; a delivery build ignores the property
    let requested = flags;
    let flags = resolve_export_flags(requested);
    log::info!(
        "astra: requested={requested:#04x} effective={flags:#04x} route={} qa_build={}",
        if flags == 0 { "classic" } else { "fast" },
        concat_media::astra::QA_BUILD
    );
    let lease = crate::export::PreviewLease::acquire(&session, flags);
    let request = session.export_request(&settings)?;
    crate::worker("capcraft-export", move || {
        let cancel = job.cancel_handle();
        let attempt = |mode| {
            let mut last = -1.0f32;
            concat_media::astra::scoped(mode, || {
                concat_host::export::run(&request, &cancel, |progress: Progress| {
                    let fraction = fraction_of(progress);
                    if fraction - last >= 0.005 || fraction >= 1.0 {
                        last = fraction;
                        listener.on_progress(fraction);
                    }
                })
            })
        };
        let mut result = attempt(flags);
        // at most one classic try, and only for a failure a slower route can get past:
        // never after a cancel, a media that will not read, a full disk or a refused output
        if let Err(message) = &result
            && concat_media::astra::retries_classic(flags, job.cancelled(), message)
        {
            log::warn!("astra: fast route failed, retrying once through the classic renderer");
            result = attempt(0);
        } else if flags != 0 && result.is_err() {
            log::info!("astra: fast route failed; not retried (cancelled or not recoverable)");
        }
        drop(lease);
        match result {
            Ok(path) => listener.on_done(path),
            Err(message) => listener.on_failed(message, job.cancelled()),
        }
        drop(job);
    })
    .map_err(|error| MobileError::Failed(format!("could not start the export: {error}")))?;
    Ok(())
}

/// The fast-export mask a job with `requested` will run with: the app
/// calls this before it suspends its own work, so the editor's release and
/// the engine follow the same RELEASE bit. Only a QA build's
/// `debug.capcraft.astra_mask` can change it, and only by taking bits away.
#[uniffi::export]
pub fn resolve_export_flags(requested: u32) -> u32 {
    concat_media::astra::effective(requested, concat_media::astra::qa_mask())
}

/// Asks the running export to stop.
#[uniffi::export]
pub fn cancel_export() {
    if let Ok(context) = context() {
        context.exporter.cancel();
    }
}

/// Drawing the frames is most of the work; mixing the sound and the mux
/// the rest. The stages are the engine's own names for them.
fn fraction_of(progress: Progress) -> f32 {
    let done = if progress.total > 0 {
        (progress.frame as f32 / progress.total as f32).clamp(0.0, 1.0)
    } else {
        0.0
    };
    match progress.stage {
        "rendering" => done * 0.9,
        "mixing audio" => 0.9 + done * 0.06,
        "muxing" => 0.96 + done * 0.04,
        // a stage this bridge does not know: hold where drawing ended
        _ => 0.9,
    }
}

impl MobileSession {
    /// The engine's request for `settings`, made under the session's lock.
    pub(crate) fn export_request(
        &self,
        settings: &ExportSettings,
    ) -> Result<concat_export::ExportRequest, MobileError> {
        self.with_session(|session| {
            let canvas = session.settings();
            let size = export_size(canvas.width, canvas.height, settings.resolution);
            let (width, height) = (size[0], size[1]);
            let asked = if settings.bitrate_kbps > 0 {
                settings.bitrate_kbps
            } else {
                suggested_bitrate_kbps(width, height, settings.fps)
            };
            let bitrate = within_encoder(asked, settings.max_bitrate_kbps);
            if bitrate != asked {
                log::info!("export: {asked} kbps held to the encoder's {bitrate} kbps");
            }
            let spec = ExportSpec {
                output: settings.output.clone(),
                crf: 20,
                preset: "veryfast".to_owned(),
                codec: if settings.hevc {
                    VideoCodec::Hevc
                } else {
                    VideoCodec::H264
                },
                ten_bit: false,
                // the target to hold; the phone's encoder holds it in VBR
                rate_mode: RateMode::Cbr,
                bitrate_kbps: bitrate,
                color_range: Default::default(),
                hdr: false,
            };
            let titles = context()
                .map(|context| {
                    context
                        .titles
                        .clips(session.project(), width, height)
                        .into_iter()
                        .map(|title| title.clip)
                        .collect()
                })
                .unwrap_or_default();
            let mut request = concat_host::export::request(session, &spec, titles);
            crate::background::add(
                session.project(),
                &canvas,
                std::path::Path::new(session.path()),
                &mut request.clips,
            );
            request.width = width;
            request.height = height;
            request.rate_num = i64::from(settings.fps.max(1));
            request.rate_den = 1;
            Ok(request)
        })
    }
}

/// What an export of the session as it stands reads: the project's revision
/// when it was asked, each distinct file once in the order the timeline first
/// uses it, and how long the timeline runs.
#[derive(Debug, Clone, uniffi::Record)]
pub struct ExportSources {
    /// The revision these were taken at; an edit after it makes them stale.
    pub revision: u64,
    /// The original files the export reads, deduplicated: never a proxy or
    /// a scrub copy, as the export request is built from the originals.
    pub paths: Vec<String>,
    /// The timeline's length in seconds.
    pub seconds: f64,
}

/// The files `clips` read, each once, leaving out what the export never
/// reads: hidden pictures, muted sound-only clips and treatments.
fn sources_of(revision: u64, clips: &[concat_export::ExportClip]) -> ExportSources {
    use concat_export::ClipKind;
    let mut seen = std::collections::HashSet::new();
    let mut paths = Vec::new();
    let mut seconds = 0.0f64;
    for clip in clips {
        seconds = seconds.max(clip.start + clip.duration);
        let used = match clip.kind {
            ClipKind::Video | ClipKind::Image => !clip.hidden,
            ClipKind::Audio => !clip.muted,
            _ => false,
        };
        if used && !clip.path.is_empty() && seen.insert(clip.path.clone()) {
            paths.push(clip.path.clone());
        }
    }
    ExportSources {
        revision,
        paths,
        seconds,
    }
}

#[uniffi::export]
impl MobileSession {
    /// The originals an export with `settings` would read, with the revision
    /// they belong to: the export's preflight checks each one in turn.
    pub fn export_sources(&self, settings: ExportSettings) -> Result<ExportSources, MobileError> {
        let revision = self.view().revision;
        let request = self.export_request(&settings)?;
        Ok(sources_of(revision, &request.clips))
    }

    /// The project's revision now, to tell whether a preflight still holds.
    pub fn export_revision(&self) -> u64 {
        self.view().revision
    }
}

/// Checks that the original `path` can still be read for an export: it is
/// there, its container opens, it has a picture or a sound, a picture has a
/// size and a depth the decoders take. None when it can; otherwise the kind
/// of failure, never the file's path. One file at a time, from the caller's
/// loop, so no two large originals are opened together.
#[uniffi::export]
pub fn check_export_source(path: String) -> Option<String> {
    let file = std::path::Path::new(&path);
    if !file.is_file() {
        return Some("missing".to_owned());
    }
    if std::fs::File::open(file).is_err() {
        return Some("unreadable".to_owned());
    }
    let Ok(info) = concat_media::probe(file) else {
        return Some("unopenable".to_owned());
    };
    match (&info.video, &info.audio) {
        (None, None) => Some("no-stream".to_owned()),
        (Some(video), _) if video.width == 0 || video.height == 0 => Some("no-size".to_owned()),
        (Some(_), _) => match concat_media::probe::video_profile(file) {
            Ok((_, depth)) if depth.is_none_or(|bits| bits <= 16) => None,
            Ok(_) => Some("depth".to_owned()),
            // a still the profile reader does not take is still a picture the probe opened
            Err(_) => None,
        },
        (None, Some(_)) => None,
    }
}

#[cfg(test)]
mod tests {
    use super::{Progress, fraction_of, sources_of};

    /// Twenty clips over four files, a hidden picture, a muted song and an
    /// effect layer: three originals, each once, in the timeline's order.
    #[test]
    fn the_preflight_reads_each_used_original_once() {
        use concat_export::{ClipKind, ExportClip};
        let mut clips = Vec::new();
        for n in 0..20 {
            let path = ["/a.mp4", "/b.mp4", "/a.mp4", "/song.m4a"][n % 4];
            let kind = if path.ends_with("m4a") {
                ClipKind::Audio
            } else {
                ClipKind::Video
            };
            clips.push(ExportClip {
                path: path.to_owned(),
                ..ExportClip::blank(kind, n as f64, 1.0, 0)
            });
        }
        clips.push(ExportClip {
            path: "/unused.png".to_owned(),
            hidden: true,
            ..ExportClip::blank(ClipKind::Image, 0.0, 1.0, 1)
        });
        clips.push(ExportClip {
            path: "/muted.m4a".to_owned(),
            muted: true,
            ..ExportClip::blank(ClipKind::Audio, 0.0, 30.0, 2)
        });
        clips.push(ExportClip {
            path: "/look.cube".to_owned(),
            ..ExportClip::blank(ClipKind::Layer, 0.0, 1.0, 3)
        });
        let sources = sources_of(7, &clips);
        assert_eq!(sources.revision, 7);
        assert_eq!(sources.paths, ["/a.mp4", "/b.mp4", "/song.m4a"]);
        assert_eq!(sources.seconds, 30.0);
        assert!(sources_of(1, &[]).paths.is_empty());
    }

    fn at(frame: i64, total: i64, stage: &'static str) -> f32 {
        fraction_of(Progress {
            frame,
            total,
            stage,
        })
    }

    /// The ring moves with the frames drawn, then steps through the sound
    /// and the mux, and never goes backwards.
    #[test]
    fn progress_follows_the_engines_stages() {
        assert_eq!(at(0, 300, "rendering"), 0.0);
        assert!((at(150, 300, "rendering") - 0.45).abs() < 1e-6);
        let steps = [
            at(299, 300, "rendering"),
            at(0, 300, "mixing audio"),
            at(300, 300, "muxing"),
        ];
        assert!(steps.windows(2).all(|pair| pair[0] <= pair[1]), "{steps:?}");
        assert_eq!(steps[2], 1.0);
    }
}

#[uniffi::export]
pub fn export_pressure(level: u32) {
    concat_media::astra::pressure(level);
}
