// SPDX-License-Identifier: AGPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 Jareer Abdullah and Concat contributors

//! Proxies: a smaller copy of a large file, written once into the
//! project's cache - or the one folder every project shares, where the
//! app named one (`crate::copies`) - that playback and the filmstrips
//! read instead of the original.
//!
//! A 4K file decodes at a few frames a second on a laptop without
//! hardware decode; its quarter-size copy decodes at dozens. So a file
//! larger than HD gets one, written on the scheduler's proxy lane - one
//! at a time, on two threads, so the machine stays usable meanwhile - and
//! adopted into the reader pool as the file's stand-in. A request that
//! asks for the proxy reads it; the paused monitor and the export never
//! do, and see the original. The copy is named after the file's path,
//! size and modification time, so a file replaced on disk gets a fresh
//! one and the old copy is swept with the rest of the cache.

use std::collections::HashSet;
use std::hash::{Hash, Hasher};
use std::path::{Path, PathBuf};
use std::sync::{Mutex, OnceLock};

use concat_core::frame::Signal;
use concat_core::time::{FrameRate, Rational};
use concat_media::decode::{DecodeOptions, Decoder, FrameSource};
use concat_media::{ColorRange, EncodeOptions, Encoder, FrameSink, Priority, RateMode, VideoCodec};

/// A file with more pixels than this gets a proxy: anything larger than
/// full HD.
const PIXELS_WITHOUT_PROXY: u64 = 1920 * 1080;
/// The proxy's long side is the original's divided by this, and never
/// shorter than [`SHORTEST_LONG_SIDE`].
const DIVISOR: u32 = 4;
const SHORTEST_LONG_SIDE: u32 = 960;
/// The proxy's frame rate, constant, and its keyframe interval in frames:
/// one a second.
const COPY_FPS: i64 = 30;

/// Whether a `width` by `height` file is worth a proxy.
pub fn wanted(width: u32, height: u32) -> bool {
    u64::from(width) * u64::from(height) > PIXELS_WITHOUT_PROXY
}

/// A completed write still waits for adoption. Preserve the retry high-water mark.
pub fn preparation_percent(done: f64, weight: Option<f64>, pending: u32, high: u32) -> Option<u32> {
    if pending == 0 {
        return Some(100);
    }
    let total = weight.filter(|d| d.is_finite() && *d > 0.)?;
    Some(high.max((100. * done / total) as u32).min(99))
}

#[test]
fn preparation_counts_each_destination_once_and_waits_for_adoption() {
    let mut keys = HashSet::new();
    let mut weight = 0.;
    for duration in [10, 30, 10] {
        for proxy in [true, false] {
            if keys.insert((duration, proxy)) {
                weight += duration as f64;
            }
        }
    }
    assert_eq!(weight, 80.);
    assert_eq!(preparation_percent(20., Some(weight), 3, 0), Some(25));
    assert_eq!(preparation_percent(10., Some(weight), 3, 25), Some(25));
    assert_eq!(preparation_percent(80., Some(weight), 1, 25), Some(99));
    assert_eq!(preparation_percent(80., Some(weight), 0, 99), Some(100));
    assert_eq!(preparation_percent(20., None, 1, 0), None);
    let path = Path::new("test-preparation-destination");
    let first = watch(path);
    let duplicate = watch(path);
    assert!(std::sync::Arc::ptr_eq(&first, &duplicate));
    update_copy(path, |p| p.fail());
    assert!(duplicate.lock().unwrap().failed);
    update_copy(path, |p| p.finish());
    assert!(first.lock().unwrap().adopted);
    assert!(!first.lock().unwrap().failed);
    drop((first, duplicate));
    assert!(progress_of(path).is_none());
}
/// Observable lifetime of one destination, shared by sessions using the same copy.
#[derive(Default, Clone, Copy)]
pub struct CopyProgress {
    /// Processed source seconds.
    pub seconds: f64,
    /// Container duration when known.
    pub duration: Option<f64>,
    /// The pool has accepted the finished file.
    pub adopted: bool,
    /// A new attempt can be requested.
    pub failed: bool,
}

type Watch = std::sync::Arc<Mutex<CopyProgress>>;
type Registry = std::collections::HashMap<PathBuf, std::sync::Weak<Mutex<CopyProgress>>>;

fn registry() -> &'static Mutex<Registry> {
    static WATCHES: OnceLock<Mutex<Registry>> = OnceLock::new();
    WATCHES.get_or_init(Default::default)
}

/// Hold a subscription while a session needs the copy. No retained session data.
pub fn watch(target: &Path) -> Watch {
    let mut entries = registry().lock().unwrap_or_else(|e| e.into_inner());
    if let Some(current) = entries.get(target).and_then(|w| w.upgrade()) {
        return current;
    }
    entries.retain(|_, value| value.strong_count() != 0);
    let current = Watch::default();
    entries.insert(target.to_owned(), std::sync::Arc::downgrade(&current));
    current
}

/// Read an active copy without taking a decoder or session lock.
pub fn progress_of(target: &Path) -> Option<(f64, Option<f64>)> {
    let current = registry().lock().ok()?.get(target)?.upgrade()?;
    let status = current.lock().ok()?;
    Some((status.seconds, status.duration))
}

pub(crate) fn update_copy(target: &Path, change: impl FnOnce(&mut CopyProgress)) {
    let current = registry().lock().unwrap_or_else(|e| e.into_inner())
        .get(target).and_then(|w| w.upgrade());
    if let Some(current) = current {
        change(&mut current.lock().unwrap_or_else(|e| e.into_inner()));
    }
}

impl CopyProgress {
    pub(crate) fn finish(&mut self) {
        self.adopted = true;
        self.failed = false;
        self.seconds = self.duration.unwrap_or(self.seconds);
    }

    pub(crate) fn fail(&mut self) {
        self.failed = true;
        self.adopted = false;
    }
}
/// Use the caller's dimensions even when the encoded picture is larger.
pub fn worth_a_proxy(media: &str, width: u32, height: u32, hdr: bool) -> bool {
    if wanted(width, height) || hdr {
        return true;
    }
    let Ok((info, depth)) = concat_media::probe::video_profile(Path::new(media)) else {
        return false;
    };
    heavy(
        width,
        height,
        info.frame_rate.fps().as_f64(),
        info.cadence.fps().as_f64(),
        matches!(info.signal, Signal::Pq | Signal::Hlg),
        depth,
    )
}
fn heavy(width: u32, height: u32, avg: f64, cadence: f64, hdr: bool, depth: Option<u8>) -> bool {
    wanted(width, height) || avg > 30.0 || cadence > 30.0 || hdr || depth.is_some_and(|n| n >= 10)
}

/// The proxy's size for a `width` by `height` original: the long side a
/// quarter of the original's, not under [`SHORTEST_LONG_SIDE`] and never
/// over the original, the aspect kept, both sides even.
pub fn size_for(width: u32, height: u32) -> (u32, u32) {
    let (width, height) = (width.max(2), height.max(2));
    let long = width.max(height);
    let target = (long / DIVISOR).max(SHORTEST_LONG_SIDE).min(long);
    let scale = f64::from(target) / f64::from(long);
    let side = |px: u32| (((f64::from(px) * scale).round() as u32) & !1).max(2);
    (side(width), side(height))
}

/// The copy's name under its folder: the media's path, size and
/// modification time, the range it is read as - since the copy is
/// written from the corrected picture and a correction changed is a
/// different copy - and whether the file is HDR, whose proxy is
/// tone-mapped to eight bits, so the deep HEVC copies earlier builds
/// wrote of one are written again. None for a file that cannot be
/// stat'ed, which cannot be read either.
fn name_for(media: &str, range: Option<ColorRange>, hdr: bool) -> Option<String> {
    proxy_key(media, range, hdr, concat_media::decode::hdr_sdr_enabled())
}

fn proxy_key(media: &str, range: Option<ColorRange>, hdr: bool, normalize: bool) -> Option<String> {
    let meta = std::fs::metadata(media).ok()?;
    let mut hasher = std::collections::hash_map::DefaultHasher::new();
    media.hash(&mut hasher);
    meta.len().hash(&mut hasher);
    if let Some(range) = range {
        range.name().hash(&mut hasher);
    }
    if hdr {
        if normalize {
            "hdr-sdr-bt2390-v1".hash(&mut hasher);
        } else {
            "hdr8".hash(&mut hasher);
        }
    }
    // Copies at an even thirty frames a second with a keyframe each
    // second: those written at the file's own pace before are written again.
    "cfr30".hash(&mut hasher);
    if let Ok(modified) = meta.modified()
        && let Ok(since) = modified.duration_since(std::time::UNIX_EPOCH)
    {
        since.as_secs().hash(&mut hasher);
    }
    Some(format!("{:016x}", hasher.finish()))
}

/// Where the proxy of `media` lives under `project`.
pub fn path_for(
    project: &Path,
    media: &str,
    range: Option<ColorRange>,
    hdr: bool,
) -> Option<PathBuf> {
    path_at(crate::copies::root(), project, media, range, hdr)
}

/// [`path_for`] for a named shared folder: the plumbing the tests pass
/// their own roots through.
pub(crate) fn path_at(
    root: Option<&Path>,
    project: &Path,
    media: &str,
    range: Option<ColorRange>,
    hdr: bool,
) -> Option<PathBuf> {
    Some(
        crate::copies::folder_at(root, project, "proxy")
            .join(format!("{}.mp4", name_for(media, range, hdr)?)),
    )
}

/// The proxy of `media` under `project`, read as `range`, when it has
/// been written - an HDR one or an SDR one, whichever there is: a
/// filmstrip reads either.
pub fn existing(project: &Path, media: &str, range: Option<ColorRange>) -> Option<PathBuf> {
    [true, false]
        .into_iter()
        .filter_map(|hdr| path_for(project, media, range, hdr))
        .find(|path| path.is_file())
}

/// Sees to it that `media` - `width` by `height`, read as `range` - has
/// a proxy when it is worth one: an existing copy is adopted into the
/// reader pool at once; otherwise one is queued to be written on the
/// proxy lane and adopted when done. Asking again while it is being
/// written is free. Returns whether the file has, or will have, a proxy.
pub fn ensure(
    project: &Path,
    media: &str,
    width: u32,
    height: u32,
    range: Option<ColorRange>,
    hdr: bool,
) -> bool {
    ensure_at(
        crate::copies::root(),
        project,
        media,
        width,
        height,
        range,
        hdr,
        true,
    )
}

/// [`ensure`] for a named shared folder: the plumbing the tests pass
/// their own roots through. `then_scrub` queues the media's scrub copy
/// once the proxy lands, at the lane's end, so every clip's proxy is
/// written ahead of every scrub copy - see `capcraft_android::scrubs`.
pub(crate) fn ensure_at(
    root: Option<&Path>,
    project: &Path,
    media: &str,
    width: u32,
    height: u32,
    range: Option<ColorRange>,
    hdr: bool,
    then_scrub: bool,
) -> bool {
    if !worth_a_proxy(media, width, height, hdr) {
        return false;
    }
    let Some(target) = path_at(root, project, media, range, hdr) else {
        return false;
    };
    if !target.is_file() {
        // A copy of the same media in the project's own cache, from
        // before the copies shared one folder: moved into place rather
        // than written again.
        if let Some(name) = name_for(media, range, hdr) {
            crate::copies::adopt(
                &project.join("cache").join("proxy").join(format!("{name}.mp4")),
                &target,
            );
        }
    }
    if target.is_file() && !crate::copies::usable(&target, media) {
        // A copy left cut short by a crash or a full disk is not a copy:
        // it goes, and is written again once - never in a loop.
        if crate::copies::allows_retry(&target) {
            let _ = std::fs::remove_file(&target);
            log::warn!("{media}: incomplete proxy removed, writing it again");
        } else {
            log::warn!("{media}: incomplete proxy left alone");
            crate::proxy::update_copy(&target, |p| p.fail());
            return false;
        }
    }
    let pool = crate::scheduler().pool();
    if target.is_file() {
        if pool.proxy_of(Path::new(media)).as_deref() != Some(target.as_path()) {
            pool.adopt_proxy(Path::new(media), target.clone());
        }
        crate::copies::note_adopted(&target);
        crate::proxy::update_copy(&target, |p| p.finish());
        return true;
    }
    if crate::copies::no_space() {
        log::warn!("{media}: no room for a proxy copy now");
        crate::proxy::update_copy(&target, |p| p.fail());
        return false;
    }
    let writing = writing();
    {
        let mut writing = writing
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        if !writing.insert(target.clone()) {
            return true;
        }
    }
    crate::proxy::update_copy(&target, |p| *p = Default::default());
    let source = media.to_owned();
    let size = size_for(width, height);
    if let Ok(mut awaited) = awaited().lock() {
        awaited.insert(source.clone());
    }
    let folder = root.map(|root| root.to_path_buf());
    let scrub_of = then_scrub.then(|| project.to_path_buf());
    crate::scheduler().submit(Priority::Proxy, move || {
        match crate::screen::copy_when_idle(|| {
            let result = write(&source, &target, size, range)?;
            if crate::proxy::progress_of(&target).is_some() && !crate::copies::usable(&target, &source) {
                return Err("incomplete editing copy".to_owned());
            }
            Ok(result)
        }) {
            Ok(()) => {
                crate::scheduler()
                    .pool()
                    .adopt_proxy(Path::new(&source), target.clone());
                crate::copies::note_adopted(&target);
                crate::proxy::update_copy(&target, |p| p.finish());
                crate::copies::clear_no_space();
                log::info!("{source}: proxy written to {}", target.display());
            }
            Err(error) => {
                crate::proxy::update_copy(&target, |p| p.fail());
                if crate::copies::is_no_space(&error) {
                    crate::copies::mark_no_space();
                }
                log::warn!("{source}: no proxy: {error}");
            }
        }
        if let Ok(mut awaited) = awaited().lock() {
            awaited.remove(&source);
        }
        writing
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner())
            .remove(&target);
        // The shared folder keeps to its size: the oldest copies past
        // the limit go, never this one - the newest - nor one being
        // written.
        if let Some(root) = folder.as_ref() {
            let keep = [target].into_iter().collect();
            let _ = crate::copies::enforce_at(Some(root), &keep, crate::copies::LIMIT);
        }
        // The scrub copy waits behind every clip's proxy: queued here, at
        // the lane's end, once this one landed - or failed, when nothing
        // holds the scrub back either.
        if let Some(project) = scrub_of {
            let _ = crate::scrub::ensure_at(
                folder.as_deref(),
                &project,
                &source,
                width,
                height,
                range,
                hdr,
            );
        }
    });
    true
}

/// The files whose proxy is queued or being written.
fn awaited() -> &'static Mutex<HashSet<String>> {
    static AWAITED: OnceLock<Mutex<HashSet<String>>> = OnceLock::new();
    AWAITED.get_or_init(|| Mutex::new(HashSet::new()))
}

/// Whether `media` is waiting for its proxy: queued or being written.
pub fn pending(media: &str) -> bool {
    awaited()
        .lock()
        .is_ok_and(|awaited| awaited.contains(media))
}

/// The proxies being written now, by target, so one is never queued
/// twice and a sweep leaves it for its writer to finish.
fn writing() -> &'static Mutex<HashSet<PathBuf>> {
    static WRITING: OnceLock<Mutex<HashSet<PathBuf>>> = OnceLock::new();
    WRITING.get_or_init(|| Mutex::new(HashSet::new()))
}

/// The proxies being written now, for the shared folder's limit to
/// leave alone.
pub(crate) fn writing_now() -> HashSet<PathBuf> {
    writing()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner())
        .clone()
}

/// Removes the proxies under `project` that `keep` does not name: the
/// copies of media no longer in the project, or read as a range they no
/// longer are. Nothing else sweeps this folder, and a proxy is a
/// quarter-size copy of every file over HD the project ever held
/// (audit 2026-09-23, #15). One being written is left for its writer.
/// Returns how many files went.
pub fn sweep(project: &Path, keep: &HashSet<PathBuf>) -> usize {
    sweep_at(crate::copies::root(), project, keep)
}

/// [`sweep`] for a named shared folder: the plumbing the tests pass
/// their own roots through. With a shared folder named, nothing goes:
/// a proxy outlives the project it was written for - it answers the
/// next project that holds the same media - and the folder's own limit
/// (`crate::copies::enforce_limit`) is the only thing that clears it.
pub(crate) fn sweep_at(
    root: Option<&Path>,
    project: &Path,
    keep: &HashSet<PathBuf>,
) -> usize {
    if root.is_some() {
        return 0;
    }
    let dir = project.join("cache").join("proxy");
    let Ok(entries) = std::fs::read_dir(&dir) else {
        return 0;
    };
    let writing = writing()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    let mut removed = 0;
    for entry in entries.flatten() {
        let path = entry.path();
        if path.extension().is_some_and(|extension| extension == "mp4")
            && !keep.contains(&path)
            && !writing.contains(&path)
            && std::fs::remove_file(&path).is_ok()
        {
            removed += 1;
        }
    }
    removed
}

/// Writes the proxy of `source`, read as `range`, at `size` to `target`:
/// H.264, a fast preset, at an even thirty frames a second with a keyframe
/// each second, decoded on the chip where a seat is free, into a temporary name
/// that is moved into place only when whole, so a copy that is there is a
/// copy that is complete. The copy is tagged video range and converted to
/// match, so it is read as it is and needs no correction of its own. An
/// HDR source's copy is tone-mapped to eight-bit Rec. 709 - the swscale
/// path every SDR-only read of the file takes - and encoded in H.264 as
/// any other: the linked FFmpeg of a phone has no ten-bit HEVC, and
/// without a copy the preview decodes the HDR original in software until
/// the memory it takes kills the app.
pub fn write(
    source: &str,
    target: &Path,
    (width, height): (u32, u32),
    range: Option<ColorRange>,
) -> Result<(), String> {
    let info = concat_media::probe(source).map_err(|error| error.to_string())?;
    let duration = info.duration.map(|d| d.as_f64()).filter(|d| d.is_finite() && *d > 0.);
    let mut last_update = None;
    let (rate, signal) = info
        .video
        .as_ref()
        .map(|video| (video.frame_rate, video.signal))
        .ok_or_else(|| "no video stream".to_owned())?;
    let hdr = matches!(signal, Signal::Hlg | Signal::Pq);
    if let Some(folder) = target.parent() {
        std::fs::create_dir_all(folder)
            .map_err(|error| format!("{}: {error}", folder.display()))?;
    }
    // Written beside the target under a name the muxer still knows the
    // format of, and moved into place only when whole.
    let partial = target.with_extension("part.mp4");
    // On the chip where a seat is free (the source's size decides, see
    // `concat_media::hardware::MEDIACODEC_SMALLEST`), else in software on
    // two threads as before: a 4K decode on the CPU is what heats the phone.
    // An HDR source is tone-mapped to eight-bit Rec. 709 on the way out -
    // the same swscale path every SDR-only read of the file takes - not
    // kept deep: the linked FFmpeg of a phone has no ten-bit HEVC to
    // encode a deep copy with.
    let copy_rate = FrameRate::new(Rational::from_int(COPY_FPS));
    let options = DecodeOptions::default()
        .scaled_to(width, height)
        .threaded(2)
        .nearest_to(copy_rate)
        .reading_ahead()
        .in_range(range);
    let mut decoder = Decoder::open(source, &options).map_err(|error| error.to_string())?;
    let encoding = EncodeOptions {
        codec: VideoCodec::H264,
        preset: "veryfast".to_owned(),
        crf: 23,
        // A proxy is a working copy: the CRF says how good, and no
        // bitrate target ever applies to it.
        rate_mode: RateMode::Vbr,
        bitrate_kbps: 0,
        ten_bit: false,
        color_range: ColorRange::Limited,
        // An HDR source's copy goes to the media engine's encoder where
        // there is one: the tone-map already spent the CPU, and the
        // preview that reads the copy is the sooner back for it.
        // An SDR one goes there too behind its own flag: x264 on two threads
        // was what a 4K60 clip waited for.
        hardware: hdr || concat_media::perf::enabled(concat_media::perf::PROXY_CHIP),
        threads: 2,
        software_only: false,
    };
    // An even thirty frames a second, a keyframe each second: playback
    // seeks into the copy at every cut, and a file at its own variable
    // pace was written frame for frame at its nominal rate, its times
    // drifting from the original's.
    let mut encoder =
        Encoder::create_with_gop(&partial, width, height, copy_rate, &encoding, COPY_FPS as u32)
            .map_err(|error| error.to_string())?;
    let result = (|| {
        let slot = copy_rate.frame_duration();
        let half = slot / Rational::from_int(2);
        let mut decoded: u64 = 0;
        let mut written: i64 = 0;
        // A frame that is the nearest to no slot is never converted: half of
        // a 60 fps clip's.
        while let Some(frame) = decoder.next_frame().map_err(|error| error.to_string())? {
            let at = decoder
                .position()
                .unwrap_or_else(|| rate.time_of_frame(decoded as i64));
            decoded += 1;
            crate::screen::checkpoint()?;
            // The screen's own work outranks a copy whose video already
            // plays from its proxy. A first proxy does not step aside:
            // playback is reading this video's full-size original until
            // it lands, and a copy that waits out the play leaves it
            // there for good. Scrub copies and filmstrips keep stepping
            // aside.
            if decoded % 15 == 0 {
                let proxied = crate::scheduler()
                    .pool()
                    .proxy_of(Path::new(source))
                    .is_some();
                crate::screen::step_aside_unless_proxied(proxied);
            }
            // Every slot up to this frame's instant, and half a slot past
            // it, shows this frame: the nearest one to each, as the scrub
            // copy does.
            while copy_rate.time_of_frame(written) <= at + half {
                encoder
                    .write_frame(&frame)
                    .map_err(|error| error.to_string())?;
                if last_update.is_none_or(|t: std::time::Instant| t.elapsed().as_millis() >= 250) {
                    last_update = Some(std::time::Instant::now());
                    crate::proxy::update_copy(target, |p| {
                        p.duration = duration;
                        p.seconds = p.seconds.max(at.as_f64()).min(duration.unwrap_or(f64::MAX));
                    });
                }
                written += 1;
            }
        }
        encoder.finish().map_err(|error| error.to_string())
    })();
    // Windows will not rename or delete a file something still holds open,
    // and a finished encoder keeps its output open until it is dropped.
    drop(encoder);
    drop(decoder);
    match result {
        Ok(()) => std::fs::rename(&partial, target)
            .map_err(|error| format!("{}: {error}", target.display())),
        Err(error) => {
            let _ = std::fs::remove_file(&partial);
            Err(error)
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// An HDR file's proxy is tone-mapped to eight-bit Rec. 709 and
    /// encoded in H.264, its grey neither black nor blown out - under a
    /// name of its own, so the deep HEVC copy an earlier build wrote is
    /// written again.
    #[test]
    fn an_hdr_file_gets_a_tone_mapped_eight_bit_proxy() {
        use concat_core::frame::{Depth, Frame};
        use concat_core::time::FrameRate;
        if !VideoCodec::Hevc.available() || !VideoCodec::H264.available() {
            eprintln!("no HEVC or H.264 encoder in the linked FFmpeg; skipped");
            return;
        }
        let dir = std::env::temp_dir().join(format!("concat-proxy-hdr-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).expect("temp dir");
        let media = dir.join("iphone.mp4");
        let value = (0.6f64 * 65_535.0).round() as u16;
        {
            let mut encoder = Encoder::create_hdr(
                &media,
                640,
                360,
                FrameRate::THIRTY,
                &EncodeOptions {
                    codec: VideoCodec::Hevc,
                    preset: "ultrafast".to_owned(),
                    hardware: false,
                    ..EncodeOptions::default()
                },
                Signal::Hlg,
            )
            .expect("encodes");
            let pixel: Vec<u8> = [value, value, value, u16::MAX]
                .iter()
                .flat_map(|channel| channel.to_le_bytes())
                .collect();
            let frame = Frame::from_rgba64(640, 360, pixel.repeat(640 * 360), Signal::Hlg)
                .expect("a deep frame");
            for _ in 0..6 {
                encoder.write_frame(&frame).expect("writes");
            }
            encoder.finish().expect("finishes");
        }
        let source = media.to_string_lossy().into_owned();
        let project = dir.join("project");
        let target = path_for(&project, &source, None, true).expect("a path");
        assert_ne!(
            Some(&target),
            path_for(&project, &source, None, false).as_ref()
        );
        write(&source, &target, (320, 180), None).expect("writes the proxy");
        let info = concat_media::probe(&target).expect("probes");
        let video = info.video.expect("has pictures");
        assert_eq!(
            (video.codec.as_str(), video.signal),
            ("h264", Signal::Sdr),
            "the HDR proxy is eight-bit SDR H.264"
        );
        let mut decoder = Decoder::open(&target, &DecodeOptions::default()).expect("opens");
        let frame = decoder.next_frame().expect("decodes").expect("a frame");
        assert_eq!(frame.depth(), Depth::Eight);
        let at = ((90 * 320 + 160) * 4) as usize;
        let rgb = &frame.pixels()[at..at + 3];
        assert!(rgb.iter().max().unwrap() - rgb.iter().min().unwrap() <= 4, "{rgb:?}");
        let luma = frame.pixels()[at];
        assert!(
            luma > 8 && luma < 250,
            "the tone-mapped grey came out {luma}"
        );
        assert_eq!(existing(&project, &source, None), Some(target));
        let _ = std::fs::remove_dir_all(&dir);
    }

    /// Passing frames over unconverted picks the very frames the copy had
    /// when every one was converted, at the same slots.
    #[test]
    fn passing_frames_over_keeps_the_same_copy() {
        use concat_core::frame::Frame;
        if !VideoCodec::H264.available() {
            eprintln!("no H.264 encoder in the linked FFmpeg; skipped");
            return;
        }
        let dir = std::env::temp_dir().join(format!("concat-proxy-pass-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).expect("temp dir");
        for fps in [24, 30, 50, 60] {
            let media = dir.join(format!("{fps}.mp4"));
            let rate = FrameRate::new(Rational::from_int(fps));
            let mut encoder = Encoder::create(&media, 64, 64, rate, &EncodeOptions {
                hardware: false,
                ..EncodeOptions::default()
            })
            .expect("encodes");
            for index in 0..fps {
                let grey = 20 + (index * 200 / fps) as u8;
                let pixels = [grey, grey, grey, 255].repeat(64 * 64);
                encoder
                    .write_frame(&Frame::from_rgba(64, 64, pixels).expect("a frame"))
                    .expect("writes");
            }
            encoder.finish().expect("finishes");
            let copy_rate = FrameRate::new(Rational::from_int(COPY_FPS));
            let half = copy_rate.frame_duration() / Rational::from_int(2);
            let slots = |pass: bool| {
                let mut options = DecodeOptions::default();
                if pass {
                    options = options.nearest_to(copy_rate);
                }
                let mut decoder = Decoder::open(&media, &options).expect("opens");
                let (mut slots, mut converted) = (vec![], 0);
                loop {
                    let Some(frame) = decoder.next_frame().expect("decodes") else {
                        return (slots, converted);
                    };
                    converted += 1;
                    let at = decoder.position().expect("a stamp");
                    while copy_rate.time_of_frame(slots.len() as i64) <= at + half {
                        slots.push((at, frame.pixels()[0]));
                    }
                }
            };
            let ((every, all), (passed, fewer)) = (slots(false), slots(true));
            assert_eq!(every, passed, "{fps} fps");
            assert!(passed.len() >= 29, "{fps} fps: {}", passed.len());
            assert_eq!(all, fps);
            assert!(fewer <= 31, "{fps} fps converted {fewer}");
        }
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn proxy_selection_by_resolution_rate_depth_and_hdr() {
        // The H.264 proxy requests hardware encoding only for HDR sources.
        // SDR uses software libx264 veryfast. The proxy uses two decode and
        // two encode threads in either case.
        for (w, h, avg, cadence, hdr, bits, by_area, expected) in [
            (1920, 1080, 30., 30., false, Some(8), false, false),
            (1920, 1080, 60., 60., false, Some(8), false, true),
            (3840, 2160, 30., 30., false, Some(8), true, true),
            (1080, 1920, 60., 60., false, Some(8), false, true),
            (1920, 1080, 24., 60., false, None, false, true),
            (1920, 1080, 30., 30., false, Some(10), false, true),
            (1280, 720, 24., 24., true, None, false, true),
            (2160, 3840, 30., 30., false, None, true, true),
            (3840, 2160, 60., 60., true, Some(10), true, true),
            (320, 180, 30., 30., false, Some(8), false, false),
        ] {
            assert_eq!(wanted(w, h), by_area, "{w}x{h}");
            assert_eq!(heavy(w, h, avg, cadence, hdr, bits), expected, "{w}x{h} {avg}/{cadence} {bits:?} hdr={hdr}");
        }
        assert_eq!(size_for(3840, 2160), (960, 540));
    }

    #[test]
    fn only_files_larger_than_hd_get_a_proxy() {
        assert!(!wanted(1920, 1080));
        assert!(!wanted(1280, 720));
        assert!(wanted(3840, 2160));
        assert!(wanted(2560, 1440));
        assert!(!wanted(0, 0));
    }

    #[test]
    fn a_proxy_is_a_quarter_of_the_long_side_but_never_tiny_or_larger() {
        assert_eq!(size_for(3840, 2160), (960, 540));
        assert_eq!(size_for(7680, 4320), (1920, 1080));
        // A tall file keeps its way up.
        assert_eq!(size_for(2160, 3840), (540, 960));
        // A file too small for a quarter gets the floor, never upscaled.
        assert_eq!(size_for(2560, 1440), (960, 540));
        assert_eq!(size_for(640, 480), (640, 480));
        // Odd sizes come out even, and nothing is ever under two.
        let (w, h) = size_for(3841, 2161);
        assert!(w % 2 == 0 && h % 2 == 0);
        assert_eq!(size_for(1, 1), (2, 2));
    }

    #[test]
    fn caller_area_and_probed_rate_select_one_fast_proxy() {
        use concat_core::{frame::Frame, time::FrameRate};
        if !VideoCodec::H264.available() {
            eprintln!("H264 unavailable");
            return;
        }
        let dir = std::env::temp_dir().join(format!("concat-rate-{}", std::process::id()));
        std::fs::create_dir_all(&dir).unwrap();
        let project = dir.join("project");
        for (w, h, rate, expected) in [
            (1280, 720, FrameRate::THIRTY, false),
            (2560, 1440, FrameRate::THIRTY, false),
            (1280, 720, FrameRate::SIXTY, true),
        ] {
            let path = dir.join(format!("{w}-{expected}.mp4"));
            let mut encoder = Encoder::create(&path, w, h, rate, &EncodeOptions {
                preset: "ultrafast".to_owned(),
                hardware: false,
                ..EncodeOptions::default()
            }).unwrap();
            let frame = Frame::black(w, h);
            for _ in 0..12 {
                encoder.write_frame(&frame).unwrap();
            }
            encoder.finish().unwrap();
            let media = path.to_str().unwrap();
            assert_eq!(worth_a_proxy(media, 1280, 720, false), expected, "{w} {expected}");
            if expected {
                for _ in 0..2 {
                    assert!(ensure(&project, media, w, h, None, false));
                }
                crate::scheduler().drain();
                let target = path_for(&project, media, None, false).unwrap();
                assert!(target.is_file());
                assert_eq!(std::fs::read_dir(target.parent().unwrap()).unwrap().count(), 1);
            }
        }
        let _ = std::fs::remove_dir_all(dir);
    }
    /// A proxy written from a file larger than HD is a quarter of it, is
    /// adopted by the pool, and serves a moving request while the paused
    /// one still reads the original.
    #[test]
    fn a_written_proxy_is_read_for_a_moving_picture_only() {
        use concat_core::frame::Frame;
        use concat_core::time::FrameRate;
        let dir = std::env::temp_dir().join(format!("concat-proxy-write-{}", std::process::id()));
        std::fs::create_dir_all(&dir).expect("temp dir");
        let media = dir.join("big.mp4");
        {
            let mut encoder = Encoder::create(
                &media,
                2560,
                1440,
                FrameRate::THIRTY,
                &EncodeOptions {
                    preset: "ultrafast".to_owned(),
                    hardware: false,
                    ..EncodeOptions::default()
                },
            )
            .expect("encodes");
            for index in 0..6u8 {
                let mut frame = Frame::black(2560, 1440);
                frame.fill([index * 40, 20, 200, 255]);
                encoder.write_frame(&frame).expect("writes");
            }
            encoder.finish().expect("finishes");
        }
        let project = dir.join("project");
        let source = media.to_string_lossy().into_owned();
        assert!(
            ensure(&project, &source, 2560, 1440, None, false),
            "worth a proxy"
        );
        crate::scheduler().drain();
        let proxy = existing(&project, &source, None).expect("the proxy was written");
        let info = concat_media::probe(&proxy).expect("probes");
        let video = info.video.expect("has pictures");
        assert_eq!((video.width, video.height), (960, 540));
        let pool = crate::scheduler().pool();
        assert_eq!(
            pool.proxy_of(Path::new(&source)).as_deref(),
            Some(proxy.as_path())
        );
        // Second time round: nothing to write, still adopted.
        assert!(ensure(&project, &source, 2560, 1440, None, false));
        let time = FrameRate::THIRTY.time_of_frame(2);
        let moving = pool
            .frame(&concat_media::FrameRequest::new(&source, time, 480, 270).from_proxy(true))
            .expect("reads the proxy");
        assert_eq!((moving.width(), moving.height()), (480, 270));
        let paused = pool
            .frame(&concat_media::FrameRequest::new(&source, time, 480, 270))
            .expect("reads the original");
        assert_eq!((paused.width(), paused.height()), (480, 270));
        // A file not worth a proxy is left alone.
        assert!(!ensure(&project, &source, 1280, 720, None, false));
        let _ = std::fs::remove_dir_all(&dir);
    }

    /// A proxy asked to queue the scrub copy behind it has one once the
    /// lane drains, and one asked not to leaves no scrub copy behind.
    #[test]
    fn a_landed_proxy_queues_the_scrub_copy_behind_it() {
        use concat_core::frame::Frame;
        use concat_core::time::FrameRate;
        if !VideoCodec::H264.available() {
            eprintln!("no H.264 encoder in the linked FFmpeg; skipped");
            return;
        }
        let dir = std::env::temp_dir().join(format!("concat-proxy-scrub-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).expect("temp dir");
        let make = |name: &str| {
            let media = dir.join(name);
            {
                let mut encoder = Encoder::create(
                    &media,
                    2560,
                    1440,
                    FrameRate::THIRTY,
                    &EncodeOptions {
                        preset: "ultrafast".to_owned(),
                        hardware: false,
                        ..EncodeOptions::default()
                    },
                )
                .expect("encodes");
                let mut frame = Frame::black(2560, 1440);
                frame.fill([40, 20, 200, 255]);
                for _ in 0..4 {
                    encoder.write_frame(&frame).expect("writes");
                }
                encoder.finish().expect("finishes");
            }
            media.to_string_lossy().into_owned()
        };
        let shared = dir.join("copies");
        let project = dir.join("project");
        let queued = make("queued.mp4");
        assert!(ensure_at(
            Some(shared.as_path()),
            &project,
            &queued,
            2560,
            1440,
            None,
            false,
            true
        ));
        let alone = make("alone.mp4");
        assert!(ensure_at(
            Some(shared.as_path()),
            &project,
            &alone,
            2560,
            1440,
            None,
            false,
            false
        ));
        crate::scheduler().drain();
        let landed =
            path_at(Some(shared.as_path()), &project, &queued, None, false).expect("a path");
        assert!(landed.is_file(), "the proxy was written");
        let scrub_of = |media: &str| {
            crate::scrub::path_at(Some(shared.as_path()), &project, media, None)
                .expect("a scrub path")
        };
        assert!(
            scrub_of(&queued).is_file(),
            "the proxy's job queued the scrub copy behind it"
        );
        assert!(
            !scrub_of(&alone).is_file(),
            "a proxy asked for no scrub copy wrote none"
        );
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn the_proxy_path_follows_the_file_and_changes_when_the_file_does() {
        let dir = std::env::temp_dir().join(format!("concat-proxy-path-{}", std::process::id()));
        std::fs::create_dir_all(&dir).expect("temp dir");
        let media = dir.join("clip.mp4");
        std::fs::write(&media, b"one").expect("writes");
        let project = dir.join("project");
        let first = path_for(&project, &media.to_string_lossy(), None, false).expect("a path");
        assert!(first.starts_with(project.join("cache").join("proxy")));
        let key = |hdr, normalize| proxy_key(&media.to_string_lossy(), None, hdr, normalize).unwrap();
        assert_ne!(key(true, false), key(true, true));
        assert_eq!(key(false, false), key(false, true));
        assert!(existing(&project, &media.to_string_lossy(), None).is_none());
        // Read as another range, the file is another proxy too: the copy
        // holds the corrected picture.
        let full = path_for(
            &project,
            &media.to_string_lossy(),
            Some(ColorRange::Full),
            false,
        )
        .expect("a path");
        assert_ne!(first, full, "a file read as full range is another proxy");
        std::fs::write(&media, b"one more byte").expect("writes");
        let second = path_for(&project, &media.to_string_lossy(), None, false).expect("a path");
        assert_ne!(first, second, "a changed file is another proxy");
        assert!(
            path_for(
                &project,
                &dir.join("missing.mp4").to_string_lossy(),
                None,
                false
            )
            .is_none()
        );
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn a_sweep_keeps_what_is_named_and_what_is_being_written() {
        let scratch =
            std::env::temp_dir().join(format!("concat-proxy-sweep-{}", std::process::id()));
        let dir = scratch.join("cache").join("proxy");
        std::fs::create_dir_all(&dir).expect("a proxy folder");
        let kept = dir.join("1111111111111111.mp4");
        let stale = dir.join("2222222222222222.mp4");
        let busy = dir.join("3333333333333333.mp4");
        let partial = dir.join("4444444444444444.mp4.part");
        for file in [&kept, &stale, &busy, &partial] {
            std::fs::write(file, b"x").expect("writes");
        }
        writing()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner())
            .insert(busy.clone());
        let keep: HashSet<PathBuf> = [kept.clone()].into_iter().collect();
        assert_eq!(sweep(&scratch, &keep), 1);
        assert!(kept.is_file() && busy.is_file() && partial.is_file());
        assert!(!stale.is_file());
        writing()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner())
            .remove(&busy);
        let _ = std::fs::remove_dir_all(&scratch);
    }

    /// With a shared folder named, a proxy an older build left in a
    /// project's own cache is moved into it rather than written again,
    /// and a second project holding the same media gets the very same
    /// one: nothing of its own is ever written.
    #[test]
    fn a_shared_folder_means_one_proxy_for_every_project() {
        use concat_core::frame::Frame;
        use concat_core::time::FrameRate;
        if !VideoCodec::H264.available() {
            eprintln!("no H.264 encoder in the linked FFmpeg; skipped");
            return;
        }
        let dir =
            std::env::temp_dir().join(format!("concat-proxy-shared-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).expect("temp dir");
        let media = dir.join("big.mp4");
        {
            let mut encoder = Encoder::create(
                &media,
                2560,
                1440,
                FrameRate::THIRTY,
                &EncodeOptions {
                    preset: "ultrafast".to_owned(),
                    hardware: false,
                    ..EncodeOptions::default()
                },
            )
            .expect("encodes");
            let mut frame = Frame::black(2560, 1440);
            frame.fill([40, 20, 200, 255]);
            for _ in 0..6 {
                encoder.write_frame(&frame).expect("writes");
            }
            encoder.finish().expect("finishes");
        }
        let source = media.to_string_lossy().into_owned();
        // An older build's proxy, in the first project's own cache under
        // the name the media gives.
        let first = dir.join("first");
        let legacy = first
            .join("cache")
            .join("proxy")
            .join(format!("{}.mp4", name_for(&source, None, false).expect("a name")));
        std::fs::create_dir_all(legacy.parent().expect("a folder")).expect("folders");
        write(&source, &legacy, (960, 540), None).expect("writes the old build's proxy");
        let before = std::fs::read(&legacy).unwrap();
        let shared = dir.join("copies");
        assert!(ensure_at(
            Some(shared.as_path()),
            &first,
            &source,
            2560,
            1440,
            None,
            false,
            false
        ));
        // Moved, not written: the target is the old build's whole copy
        // and nothing stays behind.
        let target =
            path_at(Some(shared.as_path()), &first, &source, None, false).expect("a path");
        assert_eq!(std::fs::read(&target).unwrap(), before, "moved, not rewritten");
        assert!(!legacy.exists(), "nothing stays behind");
        // The second project asks for the same media and gets the very
        // same proxy.
        let second = dir.join("second");
        assert!(ensure_at(
            Some(shared.as_path()),
            &second,
            &source,
            2560,
            1440,
            None,
            false,
            false
        ));
        assert_eq!(
            path_at(Some(shared.as_path()), &second, &source, None, false).as_deref(),
            Some(target.as_path()),
            "both projects share the one proxy"
        );
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn the_pools_proxy_rule_is_the_proxys_own() {
        for (w, h) in [
            (3840, 2160),
            (2704, 1520),
            (2160, 3840),
            (4096, 2160),
            (7680, 4320),
            (1920, 1088),
        ] {
            assert_eq!(
                concat_media::pool::proxy_like_size(w, h),
                size_for(w, h),
                "proxy_like_size({w}, {h})"
            );
            assert_eq!(
                u64::from(w) * u64::from(h) > concat_media::pool::PROXIED_ABOVE,
                wanted(w, h),
                "PROXIED_ABOVE({w}, {h})"
            );
        }
    }
}
