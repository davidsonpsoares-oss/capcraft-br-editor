// SPDX-License-Identifier: AGPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 CapCraft contributors

//! Isolate voice: a clip's sound with everything but the voice taken out,
//! by a small speech-enhancement network (GTCRN, through k2-fsa's
//! sherpa-onnx), fetched the first time and run on the phone.
//!
//! GTCRN hears sixteen kilohertz, so the voice comes back without its top.
//! With [`VOICE_WIDE`] on, a phone that is not one of the lightest uses
//! DPDFNet at forty-eight instead: some seventy times the arithmetic, so it
//! is read, cleaned and written a piece at a time, and anything that goes
//! wrong with it - no network, a model that will not load, a phone slower
//! than the sound itself - goes on with GTCRN.
//!
//! The whole file's sound is read at the network's rate, cleaned, encoded
//! and laid under the file's own picture (copied, not re-encoded); the clip
//! then shows the copy, in one undo step. The timeline keeps which file
//! each copy was made from (`capcraftIsolated`), so the clip can go back.

use std::hash::{Hash, Hasher};
use std::io::Write;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, OnceLock};

use concat_media::{AudioDecoder, AudioOptions, SampleFormat};
use concat_media::perf::VOICE_WIDE;
use concat_project::Command;
use serde_json::{Value, json};
use sherpa_onnx::{
    OfflineSpeechDenoiser, OfflineSpeechDenoiserConfig, OfflineSpeechDenoiserDpdfNetModelConfig,
    OfflineSpeechDenoiserGtcrnModelConfig, OfflineSpeechDenoiserModelConfig,
};

use crate::session::MobileSession;
use crate::speech::SpeechListener;
use crate::{MobileError, context};

/// Where the timeline keeps, for each cleaned copy's path, the file it was
/// made from.
pub const ISOLATED: &str = "capcraftIsolated";

/// A network: its file, where it comes from, how big it is and its digest.
struct Network {
    file: &'static str,
    upstream: &'static str,
    bytes: u64,
    sha256: &'static str,
}

/// The light one, at sixteen kilohertz.
const GTCRN: Network = Network {
    file: "gtcrn_simple.onnx",
    upstream: "https://github.com/k2-fsa/sherpa-onnx/releases/download/speech-enhancement-models/gtcrn_simple.onnx",
    bytes: 535_638,
    sha256: "e77603ac0c23dac3227dd2d7135b3a585cbee2679048aecfa886657d3ae1b534",
};

/// The one at forty-eight: DPDFNet-2 (Ceva, Apache-2.0).
const DPDFNET: Network = Network {
    file: "dpdfnet2_48khz_hr.onnx",
    upstream: "https://github.com/k2-fsa/sherpa-onnx/releases/download/speech-enhancement-models/dpdfnet2_48khz_hr.onnx",
    bytes: 10_596_848,
    sha256: "0b399f8a58dc4d70d8cd97541f5c39869406145193b957d00a03b66070944928",
};

/// Sound cleaned at a time by the 48 kHz network, and how much of it two
/// pieces share: each starts the network afresh, and the crossfade over the
/// shared second hides where.
const PIECE_SECONDS: usize = 15;
const LAP_SECONDS: usize = 1;

/// Turns the 48 kHz network of Isolate voice on or off, for a switch in the
/// app; see [`VOICE_WIDE`].
#[uniffi::export]
pub fn set_voice_wide(on: bool) {
    concat_media::perf::switch(VOICE_WIDE, on);
}

/// Whether Isolate voice uses the 48 kHz network on this phone: asked for,
/// and not one of the lightest phones.
#[uniffi::export]
pub fn voice_wide() -> bool {
    concat_media::perf::enabled(VOICE_WIDE)
        && !(1..=96 << 20).contains(&crate::preview_cache_bytes())
}

fn cancelled() -> &'static AtomicBool {
    static CANCEL: OnceLock<AtomicBool> = OnceLock::new();
    CANCEL.get_or_init(|| AtomicBool::new(false))
}

/// Asks the voice isolation in hand to stop.
#[uniffi::export]
pub fn cancel_isolate_voice() {
    cancelled().store(true, Ordering::Relaxed);
}

/// The light network on disk; see [`fetched`].
pub(crate) fn model(progress: &mut dyn FnMut(f32)) -> Result<PathBuf, String> {
    fetched(&GTCRN, progress)
}

/// The 48 kHz network on disk; see [`fetched`].
pub(crate) fn wide_model(progress: &mut dyn FnMut(f32)) -> Result<PathBuf, String> {
    fetched(&DPDFNET, progress)
}

/// `network` on disk, fetched and checked first when it is not there yet.
fn fetched(network: &Network, progress: &mut dyn FnMut(f32)) -> Result<PathBuf, String> {
    let folder = context()
        .map_err(|error| error.to_string())?
        .dirs
        .data
        .join("speech-enhancement");
    let path = folder.join(network.file);
    if path.is_file() && concat_host::models::verify(&path, network.sha256).is_ok() {
        return Ok(path);
    }
    std::fs::create_dir_all(&folder).map_err(|error| format!("{}: {error}", folder.display()))?;
    let partial = folder.join(format!("{}.part", network.file));
    let mut last = String::from("no source to fetch it from");
    for url in concat_host::models::sources(network.file, network.upstream) {
        let fetched = concat_host::models::download(
            &url,
            &partial,
            network.bytes,
            cancelled(),
            "Isolate voice was cancelled.",
            &mut |received, total| progress(received as f32 / total.max(1) as f32),
        );
        match fetched.and_then(|_| concat_host::models::verify(&partial, network.sha256)) {
            Ok(()) => {
                std::fs::rename(&partial, &path)
                    .map_err(|error| format!("{}: {error}", path.display()))?;
                return Ok(path);
            }
            Err(error) => {
                if cancelled().load(Ordering::Relaxed) {
                    return Err(error);
                }
                let _ = std::fs::remove_file(&partial);
                last = error;
            }
        }
    }
    Err(format!("The voice model could not be fetched: {last}"))
}

/// `samples` (mono, -1 to 1) as a sixteen-bit WAV file at `rate`.
fn write_wav(path: &Path, samples: &[f32], rate: u32) -> Result<(), String> {
    let data = samples.len() as u32 * 2;
    let mut out = Vec::with_capacity(44 + data as usize);
    out.extend_from_slice(b"RIFF");
    out.extend_from_slice(&(36 + data).to_le_bytes());
    out.extend_from_slice(b"WAVEfmt ");
    out.extend_from_slice(&16u32.to_le_bytes());
    out.extend_from_slice(&1u16.to_le_bytes());
    out.extend_from_slice(&1u16.to_le_bytes());
    out.extend_from_slice(&rate.to_le_bytes());
    out.extend_from_slice(&(rate * 2).to_le_bytes());
    out.extend_from_slice(&2u16.to_le_bytes());
    out.extend_from_slice(&16u16.to_le_bytes());
    out.extend_from_slice(b"data");
    out.extend_from_slice(&data.to_le_bytes());
    for sample in samples {
        out.extend_from_slice(&((sample.clamp(-1.0, 1.0) * 32767.0).round() as i16).to_le_bytes());
    }
    std::fs::File::create(path)
        .and_then(|mut file| file.write_all(&out))
        .map_err(|error| format!("{}: {error}", path.display()))
}

/// Writes the copy of `media` with only its voice to `target` (a video
/// file keeps its picture, copied; sound alone comes out as AAC);
/// `step` hears the fraction done and answers whether to go on.
pub(crate) fn isolate(
    media: &str,
    model: &Path,
    target: &Path,
    step: &dyn Fn(f32) -> bool,
) -> Result<(), String> {
    let info = concat_media::probe(media).map_err(|error| error.to_string())?;
    if info.audio.is_none() {
        return Err("The clip has no sound.".to_owned());
    }
    let denoiser = OfflineSpeechDenoiser::create(&OfflineSpeechDenoiserConfig {
        model: OfflineSpeechDenoiserModelConfig {
            gtcrn: OfflineSpeechDenoiserGtcrnModelConfig {
                model: Some(model.to_string_lossy().into_owned()),
            },
            num_threads: 2,
            ..Default::default()
        },
    })
    .ok_or_else(|| "The voice model would not load.".to_owned())?;
    let rate = denoiser.sample_rate().max(8_000) as u32;
    let mut decoder = AudioDecoder::open(
        media,
        &AudioOptions {
            start: None,
            duration: None,
            filters: Vec::new(),
            rate,
            channels: 1,
            format: SampleFormat::F32,
            stream: None,
        },
    )
    .map_err(|error| error.to_string())?;
    let samples = decoder.collect_f32().map_err(|error| error.to_string())?;
    if samples.is_empty() {
        return Err("The clip has no sound.".to_owned());
    }
    if !step(0.2) {
        return Err("Isolate voice was cancelled.".to_owned());
    }
    // a minute at a time, so it can be stopped and heard to move
    let chunk = rate as usize * 60;
    let mut clean = Vec::with_capacity(samples.len());
    for (i, part) in samples.chunks(chunk).enumerate() {
        let out = denoiser.run(part, rate as i32);
        clean.extend_from_slice(&out.samples);
        let done = ((i + 1) * chunk).min(samples.len()) as f32 / samples.len() as f32;
        if !step(0.2 + done * 0.65) {
            return Err("Isolate voice was cancelled.".to_owned());
        }
    }
    if let Some(folder) = target.parent() {
        std::fs::create_dir_all(folder)
            .map_err(|error| format!("{}: {error}", folder.display()))?;
    }
    let wav = target.with_extension("voice.wav");
    write_wav(&wav, &clean, rate)?;
    let seconds = clean.len() as f64 / f64::from(rate);
    lay_under(media, info.video.is_some(), &wav, seconds, target)?;
    step(1.0);
    Ok(())
}

/// Encodes the cleaned sound in `wav`, `seconds` long, lays it under
/// `media`'s own picture as `target` - or makes it `target` where there is
/// no picture - and removes `wav`.
fn lay_under(
    media: &str,
    video: bool,
    wav: &Path,
    seconds: f64,
    target: &Path,
) -> Result<(), String> {
    let aac = target.with_extension("voice.m4a");
    let clip = concat_media::audio::AudioClip {
        path: wav.to_path_buf(),
        stream: None,
        start: 0.0,
        duration: seconds,
        source_start: 0.0,
        speed: 1.0,
        preserve_pitch: false,
        volume: 1.0,
        volume_curve: Default::default(),
        fade_in: 0.0,
        fade_out: 0.0,
        filter_chain: String::new(),
    };
    let encoded =
        concat_media::audio::mix_to_file(&[clip], seconds, &aac).map_err(|error| error.to_string());
    let _ = std::fs::remove_file(wav);
    encoded?;
    if video {
        let muxed = concat_media::audio::mux(Path::new(media), &aac, target)
            .map_err(|error| error.to_string());
        let _ = std::fs::remove_file(&aac);
        muxed
    } else {
        std::fs::rename(&aac, target).map_err(|error| format!("{}: {error}", target.display()))
    }
}

/// A sixteen-bit mono WAV written as its samples come, so that a long
/// file's sound is never whole in memory.
struct WavFile {
    file: std::io::BufWriter<std::fs::File>,
    samples: usize,
}

impl WavFile {
    fn create(path: &Path, rate: u32) -> Result<Self, String> {
        write_wav(path, &[], rate)?;
        let file = std::fs::OpenOptions::new()
            .append(true)
            .open(path)
            .map_err(|error| format!("{}: {error}", path.display()))?;
        Ok(Self {
            file: std::io::BufWriter::new(file),
            samples: 0,
        })
    }

    fn write(&mut self, samples: &[f32]) -> Result<(), String> {
        self.samples += samples.len();
        for sample in samples {
            let level = (sample.clamp(-1.0, 1.0) * 32767.0).round() as i16;
            self.file
                .write_all(&level.to_le_bytes())
                .map_err(|error| error.to_string())?;
        }
        Ok(())
    }

    /// Says in the header how much was written; returns the samples.
    fn finish(self, path: &Path) -> Result<usize, String> {
        use std::io::{Seek, SeekFrom};
        let samples = self.samples;
        drop(self.file.into_inner().map_err(|error| error.to_string())?);
        let data = u32::try_from(samples * 2).map_err(|_| "The sound is too long.".to_owned())?;
        std::fs::OpenOptions::new()
            .write(true)
            .open(path)
            .and_then(|mut file| {
                file.seek(SeekFrom::Start(4))?;
                file.write_all(&(36 + data).to_le_bytes())?;
                file.seek(SeekFrom::Start(40))?;
                file.write_all(&data.to_le_bytes())
            })
            .map_err(|error| format!("{}: {error}", path.display()))?;
        Ok(samples)
    }
}

/// Runs sound through `clean` in pieces of `piece` samples and `lap` more,
/// the lap crossfaded into the next piece's start. `read` hands over
/// samples until `None`; `write` takes exactly as many as were read.
fn in_pieces(
    piece: usize,
    lap: usize,
    mut read: impl FnMut() -> Result<Option<Vec<f32>>, String>,
    mut clean: impl FnMut(&[f32]) -> Result<Vec<f32>, String>,
    mut write: impl FnMut(&[f32]) -> Result<(), String>,
) -> Result<(), String> {
    let whole = piece + lap;
    let mut waiting: Vec<f32> = Vec::new();
    let mut tail: Vec<f32> = Vec::new();
    let mut ended = false;
    loop {
        // One sample past a whole piece says whether another follows.
        while !ended && waiting.len() <= whole {
            match read()? {
                Some(more) => waiting.extend_from_slice(&more),
                None => ended = true,
            }
        }
        if waiting.is_empty() {
            return Ok(());
        }
        let last = waiting.len() <= whole;
        let part = &waiting[..waiting.len().min(whole)];
        let mut out = clean(part)?;
        // A network may answer a few samples short or long of what it heard.
        out.resize(part.len(), 0.0);
        let shared = tail.len().min(out.len());
        for (at, (new, old)) in out.iter_mut().zip(&tail).enumerate() {
            let weight = (at + 1) as f32 / (shared + 1) as f32;
            *new = old * (1.0 - weight) + *new * weight;
        }
        if last {
            return write(&out);
        }
        write(&out[..piece])?;
        tail = out.split_off(piece);
        waiting.drain(..piece);
    }
}

/// [`isolate`] through the 48 kHz network, a piece at a time. Refuses a
/// phone that takes longer over the first piece than the piece lasts.
pub(crate) fn isolate_wide(
    media: &str,
    model: &Path,
    target: &Path,
    step: &dyn Fn(f32) -> bool,
) -> Result<(), String> {
    let info = concat_media::probe(media).map_err(|error| error.to_string())?;
    if info.audio.is_none() {
        return Err("The clip has no sound.".to_owned());
    }
    let started = std::time::Instant::now();
    let denoiser = OfflineSpeechDenoiser::create(&OfflineSpeechDenoiserConfig {
        model: OfflineSpeechDenoiserModelConfig {
            dpdfnet: OfflineSpeechDenoiserDpdfNetModelConfig {
                model: Some(model.to_string_lossy().into_owned()),
                ..Default::default()
            },
            num_threads: 2,
            ..Default::default()
        },
    })
    .ok_or_else(|| "The voice model would not load.".to_owned())?;
    let rate = denoiser.sample_rate().max(8_000) as u32;
    let mut decoder = AudioDecoder::open(
        media,
        &AudioOptions {
            start: None,
            duration: None,
            filters: Vec::new(),
            rate,
            channels: 1,
            format: SampleFormat::F32,
            stream: None,
        },
    )
    .map_err(|error| error.to_string())?;
    if let Some(folder) = target.parent() {
        std::fs::create_dir_all(folder)
            .map_err(|error| format!("{}: {error}", folder.display()))?;
    }
    let expected = info.duration.map_or(0.0, |length| length.as_f64()) * f64::from(rate);
    let wav = target.with_extension("voice.wav");
    let written = (|| {
        let mut file = WavFile::create(&wav, rate)?;
        let mut heard = 0usize;
        let mut first = true;
        in_pieces(
            PIECE_SECONDS * rate as usize,
            LAP_SECONDS * rate as usize,
            || decoder.next_f32().map_err(|error| error.to_string()),
            |part| {
                let began = std::time::Instant::now();
                let out = denoiser.run(part, rate as i32);
                let lasted = part.len() as f64 / f64::from(rate);
                if std::mem::take(&mut first) && lasted > 5.0 && began.elapsed().as_secs_f64() > lasted
                {
                    return Err("this phone is slower than the sound".to_owned());
                }
                heard += part.len();
                let done = (heard as f64 / expected.max(1.0)).min(1.0) as f32;
                if !step(done * 0.85) {
                    return Err("Isolate voice was cancelled.".to_owned());
                }
                Ok(out.samples)
            },
            |samples| file.write(samples),
        )?;
        file.finish(&wav)
    })();
    let samples = match written {
        Ok(0) => Err("The clip has no sound.".to_owned()),
        other => other,
    }
    .inspect_err(|_| {
        let _ = std::fs::remove_file(&wav);
    })?;
    let seconds = samples as f64 / f64::from(rate);
    log::warn!(
        "voice: {seconds:.1} s of sound at {rate} Hz cleaned in {:.1} s",
        started.elapsed().as_secs_f64()
    );
    lay_under(media, info.video.is_some(), &wav, seconds, target)?;
    step(1.0);
    Ok(())
}

/// The copy of `media` with only its voice, under `project`'s cache: made
/// (the network fetched first if need be) when it is not there yet.
pub(crate) fn cleaned(
    project: &Path,
    media: &str,
    step: &dyn Fn(f32, &str) -> bool,
) -> Result<PathBuf, String> {
    let video = concat_media::probe(media)
        .map_err(|error| error.to_string())?
        .video
        .is_some();
    let target =
        target_for(project, media, video, false).ok_or_else(|| format!("{media} cannot be read"))?;
    if !target.is_file() {
        let model = model(&mut |fraction| {
            step(fraction, "download");
        })?;
        isolate(media, &model, &target, &|fraction| step(fraction, "work"))?;
    }
    Ok(target)
}

/// Where the cleaned copy of `media` lives under `project`: the 48 kHz
/// network's beside the other's, under a name of its own.
fn target_for(project: &Path, media: &str, video: bool, wide: bool) -> Option<PathBuf> {
    let meta = std::fs::metadata(media).ok()?;
    let mut hasher = std::collections::hash_map::DefaultHasher::new();
    media.hash(&mut hasher);
    meta.len().hash(&mut hasher);
    if let Ok(modified) = meta.modified()
        && let Ok(since) = modified.duration_since(std::time::UNIX_EPOCH)
    {
        since.as_secs().hash(&mut hasher);
    }
    let kind = if video { "mp4" } else { "m4a" };
    Some(
        project
            .join("cache")
            .join(format!(
                "{}-{:016x}.{kind}",
                if wide { "voice48" } else { "voice" },
                hasher.finish()
            )),
    )
}

#[uniffi::export]
impl MobileSession {
    /// Keeps only the voice in `clip_id`'s sound (`on`) on a thread of its
    /// own, reporting through `listener` ("download" while the network is
    /// fetched), and points the clip at the copy; `on` false points it back
    /// at the file the copy was made from.
    pub fn isolate_voice(
        self: Arc<Self>,
        clip_id: String,
        on: bool,
        listener: Arc<dyn SpeechListener>,
    ) -> Result<(), MobileError> {
        let (current, video, project) = self.with_session(|session| {
            let project = session.project();
            let clip = project
                .active()
                .clips
                .iter()
                .find(|clip| clip.id == clip_id)
                .ok_or_else(|| MobileError::Failed("That clip is gone.".to_owned()))?;
            let media = project
                .media
                .iter()
                .find(|item| item.id == clip.media_id)
                .ok_or_else(|| MobileError::Failed("The clip's file is gone.".to_owned()))?;
            let video = !matches!(media.kind, concat_project::model::MediaKind::Audio);
            Ok((media.path.clone(), video, session.path().to_owned()))
        })?;
        let mut made = match serde_json::from_str::<Value>(&self.extra(ISOLATED.to_owned())) {
            Ok(Value::Object(map)) => map,
            _ => serde_json::Map::new(),
        };
        let original = made
            .get(&current)
            .and_then(|entry| entry.get("original"))
            .and_then(Value::as_str)
            .map(str::to_owned);
        if !on || original.is_some() {
            if let (false, Some(original)) = (on, original) {
                let item = concat_host::media::probe(&original)?.to_new_media();
                let view = self.run(vec![Command::ReplaceClipMedia {
                    clip_id,
                    item,
                    source_start: None,
                    enhanced: false,
                    offset: 0.0,
                }])?;
                listener.on_done(Some(view));
            } else {
                listener.on_done(None);
            }
            return Ok(());
        }
        let place = |wide: bool| {
            target_for(Path::new(&project), &current, video, wide)
                .ok_or_else(|| MobileError::Failed("The clip's file cannot be read.".to_owned()))
        };
        let mut target = place(false)?;
        let wide = if voice_wide() { Some(place(true)?) } else { None };
        cancelled().store(false, Ordering::Relaxed);
        crate::worker("capcraft-voice", move || {
            // The 48 kHz network first, where it is on; whatever stops it but
            // the user, the light one does the work as it always did.
            let mut done = false;
            if let Some(wide) = wide {
                let made = if wide.is_file() {
                    Ok(())
                } else {
                    wide_model(&mut |fraction| listener.on_progress(fraction, "download".to_owned()))
                        .and_then(|model| {
                            isolate_wide(&current, &model, &wide, &|fraction| {
                                listener.on_progress(fraction, "work".to_owned());
                                !cancelled().load(Ordering::Relaxed)
                            })
                        })
                };
                match made {
                    Ok(()) => {
                        target = wide;
                        done = true;
                    }
                    Err(message) if cancelled().load(Ordering::Relaxed) => {
                        listener.on_failed(message);
                        return;
                    }
                    Err(message) => {
                        log::warn!("voice: 48 kHz gave up ({message}); going on at 16 kHz");
                    }
                }
            }
            let written = if done || target.is_file() {
                Ok(())
            } else {
                model(&mut |fraction| listener.on_progress(fraction, "download".to_owned()))
                    .and_then(|model| {
                        isolate(&current, &model, &target, &|fraction| {
                            listener.on_progress(fraction, "work".to_owned());
                            !cancelled().load(Ordering::Relaxed)
                        })
                    })
            };
            if let Err(message) = written {
                listener.on_failed(message);
                return;
            }
            let copy = target.to_string_lossy().into_owned();
            let placed = concat_host::media::probe(&copy)
                .map_err(MobileError::from)
                .and_then(|info| {
                    made.insert(copy.clone(), json!({ "original": current }));
                    self.run(vec![
                        Command::ReplaceClipMedia {
                            clip_id,
                            item: info.to_new_media(),
                            source_start: None,
                            enhanced: false,
                            offset: 0.0,
                        },
                        Command::SetTimelineExtra {
                            key: ISOLATED.to_owned(),
                            value: Some(Value::Object(made)),
                        },
                    ])
                });
            match placed {
                Ok(view) => listener.on_done(Some(view)),
                Err(error) => listener.on_failed(error.to_string()),
            }
        })
        .map_err(|error| MobileError::Failed(format!("could not start: {error}")))?;
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Pieces are put back together sample for sample: what a network that
    /// changes nothing hands back is what went in, at every length around a
    /// piece's edge, however the decoder cuts its frames.
    #[test]
    fn pieces_go_back_together_without_a_seam() {
        for length in [0usize, 1, 99, 100, 109, 110, 111, 210, 211, 1000] {
            let sound: Vec<f32> = (0..length).map(|at| (at as f32 * 0.37).sin()).collect();
            let mut frames = sound.chunks(33).map(<[f32]>::to_vec);
            let mut out = Vec::new();
            let mut longest = 0;
            in_pieces(
                100,
                10,
                || Ok(frames.next()),
                |part| {
                    longest = longest.max(part.len());
                    Ok(part.to_vec())
                },
                |samples| {
                    out.extend_from_slice(samples);
                    Ok(())
                },
            )
            .expect("cleaned");
            assert_eq!(out.len(), length);
            assert!(longest <= 110);
            assert!(out.iter().zip(&sound).all(|(a, b)| (a - b).abs() < 1e-5));
        }
    }

    /// Two pieces the network levels differently meet over the lap in a
    /// ramp, not a step.
    #[test]
    fn a_change_between_pieces_is_faded_over_the_lap() {
        let mut frames = std::iter::once(vec![1.0f32; 200]);
        let mut level = 0.0;
        let mut out = Vec::new();
        in_pieces(
            100,
            50,
            || Ok(frames.next()),
            |part| {
                level += 0.5;
                Ok(vec![level; part.len()])
            },
            |samples| {
                out.extend_from_slice(samples);
                Ok(())
            },
        )
        .expect("cleaned");
        assert_eq!((out.len(), out[99], out[199]), (200, 0.5, 1.0));
        assert!(out.windows(2).all(|pair| pair[1] >= pair[0] && pair[1] - pair[0] < 0.02));
    }

    /// The streamed file is byte for byte the one written whole.
    #[test]
    fn a_wav_written_in_pieces_is_the_one_written_whole() {
        let base = std::env::temp_dir().join(format!("capcraft-wav-{}", std::process::id()));
        let (whole, pieces) = (base.with_extension("a.wav"), base.with_extension("b.wav"));
        let sound: Vec<f32> = (0..500).map(|at| (at as f32 * 0.1).sin() * 1.2).collect();
        write_wav(&whole, &sound, 48_000).expect("written");
        let mut file = WavFile::create(&pieces, 48_000).expect("made");
        for part in sound.chunks(77) {
            file.write(part).expect("written");
        }
        assert_eq!(file.finish(&pieces), Ok(500));
        assert_eq!(std::fs::read(&whole).unwrap(), std::fs::read(&pieces).unwrap());
        let _ = (std::fs::remove_file(whole), std::fs::remove_file(pieces));
    }

    /// The real 48 kHz network over a real recording, for a person to run:
    /// `CAPCRAFT_VOICE_IN` names the file and `CAPCRAFT_VOICE_MODEL` the
    /// network, and the result is left beside the file.
    /// It needs a build with one ONNX Runtime: this crate's test binary on a
    /// PC links two, and the network aborts in it.
    #[test]
    #[ignore = "needs the network's file and a recording"]
    fn the_wide_network_cleans_a_recording() {
        let (Ok(media), Ok(model)) = (
            std::env::var("CAPCRAFT_VOICE_IN"),
            std::env::var("CAPCRAFT_VOICE_MODEL"),
        ) else {
            return;
        };
        let target = Path::new(&media).with_extension("voz48.m4a");
        let started = std::time::Instant::now();
        isolate_wide(&media, Path::new(&model), &target, &|_| true).expect("isolated");
        let length = |path: &str| {
            let info = concat_media::probe(path).expect("probes");
            info.duration.map_or(0.0, |length| length.as_f64())
        };
        let (before, after) = (length(&media), length(&target.to_string_lossy()));
        println!("{before:.2} s -> {after:.2} s in {:?}", started.elapsed());
        assert!((before - after).abs() < 0.3, "{before} became {after}");
    }

    #[test]
    fn a_wav_says_what_it_holds() {
        let path =
            std::env::temp_dir().join(format!("capcraft-voice-wav-{}.wav", std::process::id()));
        write_wav(&path, &[0.0, 0.5, -0.5, 1.0], 16_000).expect("written");
        let bytes = std::fs::read(&path).expect("read");
        assert_eq!(&bytes[0..4], b"RIFF");
        assert_eq!(
            u32::from_le_bytes(bytes[24..28].try_into().unwrap()),
            16_000
        );
        assert_eq!(u32::from_le_bytes(bytes[40..44].try_into().unwrap()), 8);
        assert_eq!(bytes.len(), 44 + 8);
        let _ = std::fs::remove_file(&path);
    }
}
