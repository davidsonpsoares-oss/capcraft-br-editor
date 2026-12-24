// SPDX-License-Identifier: AGPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 CapCraft contributors

//! Scrub copies: a small copy of a video whose every frame is a picture of
//! its own, written once into the project's cache - or the one folder
//! every project shares, where the app named one (`crate::copies`) - and
//! read while the playhead is dragged.
//!
//! A drag asks for instants all over a file, forwards and back. The file
//! holds a whole picture only every second or so, so each instant decodes
//! from the last whole picture forward, at the file's full size: a phone
//! keeps up with playing it, not with being dragged across it. Its scrub
//! copy answers each instant with one seek and one small decode. Every
//! video gets one, written on the scheduler's proxy lane ahead of the
//! proxies; the playhead at rest reads the file itself, playback the proxy.
//! The copy is named after the file's path, size and modification time,
//! like a proxy, so a file replaced on disk gets a fresh one.

use std::collections::HashSet;
use std::hash::{Hash, Hasher};
use std::path::{Path, PathBuf};
use std::sync::{Mutex, OnceLock};

use concat_core::time::{FrameRate, Rational};
use concat_media::decode::{DecodeOptions, Decoder, FrameSource};
use concat_media::{ColorRange, FrameSink, ScrubWriter};

/// The copy's long side, never more than the file's: coarse, and shown
/// only while it moves under a finger. A minute of it is about ten
/// megabytes.
const LONG_SIDE: u32 = 480;
/// The copy keeps at most this many frames a second: a drag lands between
/// them, and the playhead at rest shows the file's own frame.
const MOST_FPS: i64 = 15;
/// Each frame's JPEG quantiser, 2 (best) to 31 (worst).
const QUALITY: u8 = 6;

/// The copy's size for a `width` by `height` file: the long side
/// [`LONG_SIDE`], or the file's own where that is smaller, the aspect
/// kept, both sides even.
pub fn size_for(width: u32, height: u32) -> (u32, u32) {
    let (width, height) = (width.max(2), height.max(2));
    let long = width.max(height);
    let scale = f64::from(LONG_SIDE.min(long)) / f64::from(long);
    let side = |px: u32| (((f64::from(px) * scale).round() as u32) & !1).max(2);
    (side(width), side(height))
}

/// The copy's frame rate for a file at `rate`: the file's own, or
/// [`MOST_FPS`] for a faster one.
pub fn rate_for(rate: FrameRate) -> FrameRate {
    if rate.fps() > Rational::from_int(MOST_FPS) {
        FrameRate::new(Rational::from_int(MOST_FPS))
    } else {
        rate
    }
}

/// The copy's name under its folder: the media's path, size and
/// modification time, and the range it is read as, so a file replaced
/// on disk gets a fresh one. None for a file that cannot be stat'ed.
fn name_for(media: &str, range: Option<ColorRange>) -> Option<String> {
    let meta = std::fs::metadata(media).ok()?;
    let mut hasher = std::collections::hash_map::DefaultHasher::new();
    media.hash(&mut hasher);
    meta.len().hash(&mut hasher);
    if let Some(range) = range {
        range.name().hash(&mut hasher);
    }
    if let Ok(modified) = meta.modified()
        && let Ok(since) = modified.duration_since(std::time::UNIX_EPOCH)
    {
        since.as_secs().hash(&mut hasher);
    }
    Some(format!("{:016x}", hasher.finish()))
}

/// Where the scrub copy of `media` lives under `project`, named by the
/// file's path, size and modification time and by the range it is read
/// as. None for a file that cannot be stat'ed.
pub fn path_for(project: &Path, media: &str, range: Option<ColorRange>) -> Option<PathBuf> {
    path_at(crate::copies::root(), project, media, range)
}

/// [`path_for`] for a named shared folder: the plumbing the tests pass
/// their own roots through.
pub(crate) fn path_at(
    root: Option<&Path>,
    project: &Path,
    media: &str,
    range: Option<ColorRange>,
) -> Option<PathBuf> {
    Some(
        crate::copies::folder_at(root, project, "scrub")
            .join(format!("{}.mov", name_for(media, range)?)),
    )
}

#[cfg(any(target_os = "android", test))]
fn dedicated_scrub_model(model: &str) -> bool {
    model.starts_with("SM-S918") || model.starts_with("SM-S731")
}

#[cfg(target_os = "android")]
fn dedicated_scrub_enabled() -> bool {
    static ENABLED: OnceLock<bool> = OnceLock::new();
    *ENABLED.get_or_init(|| {
        unsafe extern "C" {
            fn __system_property_get(name: *const std::ffi::c_char, value: *mut std::ffi::c_char) -> i32;
        }
        let read = |name: &std::ffi::CStr| {
            let mut value = [0u8; 92];
            // SAFETY: NUL-terminated property name and PROP_VALUE_MAX bytes of storage.
            let n = unsafe { __system_property_get(name.as_ptr(), value.as_mut_ptr().cast()) };
            String::from_utf8_lossy(&value[..n.clamp(0, 91) as usize]).into_owned()
        };
        dedicated_scrub_model(&read(c"ro.product.model"))
            && read(c"debug.capcraft.hdr_scrub") != "0"
    })
}

#[cfg(not(target_os = "android"))]
fn dedicated_scrub_enabled() -> bool {
    false
}

#[test]
fn dedicated_scrub_only_for_selected_galaxies() {
    assert!(dedicated_scrub_model("SM-S918B/DS"));
    assert!(dedicated_scrub_model("SM-S731B"));
    assert!(!dedicated_scrub_model("SM-G780G"));
    assert!(!dedicated_scrub_model("SM-S911B"));
    assert!(!dedicated_scrub_model(""));
}
/// Sees to it that the video `media` - `width` by `height`, read as
/// `range` - has a scrub copy: an existing one is adopted into the reader
/// pool at once; otherwise one is queued on the proxy lane and adopted when
/// written. HDR originals never feed this eight-bit writer: the light of
/// one would change under the finger. Asking again while it is being
/// written is free. Returns whether the file has, or will have, a copy.
pub fn ensure(
    project: &Path,
    media: &str,
    width: u32,
    height: u32,
    range: Option<ColorRange>,
    hdr: bool,
) -> bool {
    ensure_at(crate::copies::root(), project, media, width, height, range, hdr)
}

/// [`ensure`] for a named shared folder: the plumbing the tests pass
/// their own roots through.
pub(crate) fn ensure_at(
    root: Option<&Path>,
    project: &Path,
    media: &str,
    width: u32,
    height: u32,
    range: Option<ColorRange>,
    hdr: bool,
) -> bool {
    if width == 0 || height == 0 {
        return false;
    }
    // Never decode HDR directly into the eight-bit scrub format. Only a
    // validated, tone-mapped playback proxy can provide this optional copy.
    let input = if hdr {
        if !dedicated_scrub_enabled() {
            return false;
        }
        let Some(proxy) = crate::scheduler().pool().proxy_of(Path::new(media)) else {
            return false;
        };
        if Some(&proxy) != crate::proxy::path_at(root, project, media, range, true).as_ref()
            || !crate::copies::usable(&proxy, media)
        {
            return false;
        }
        proxy.to_string_lossy().into_owned()
    } else {
        media.to_owned()
    };
    let range = if hdr { None } else { range };
    let Some(target) = path_at(root, project, &input, range) else {
        return false;
    };
    if !hdr && !target.is_file() {
        // A copy of the same media in the project's own cache, from
        // before the copies shared one folder: moved into place rather
        // than written again.
        if let Some(name) = name_for(media, range) {
            crate::copies::adopt(
                &project.join("cache").join("scrub").join(format!("{name}.mov")),
                &target,
            );
        }
    }
    if target.is_file() && !crate::copies::usable(&target, media) {
        // A copy left cut short by a crash or a full disk is not a copy:
        // it goes, and is written again once - never in a loop.
        if crate::copies::allows_retry(&target) {
            let _ = std::fs::remove_file(&target);
            log::warn!("{media}: incomplete scrub copy removed, writing it again");
        } else {
            log::warn!("{media}: incomplete scrub copy left alone");
            crate::proxy::update_copy(&target, |p| p.fail());
            return false;
        }
    }
    let pool = crate::scheduler().pool();
    if target.is_file() {
        if pool.scrub_of(Path::new(media)).as_deref() != Some(target.as_path()) {
            pool.adopt_scrub(Path::new(media), target.clone());
        }
        crate::copies::note_adopted(&target);
        crate::proxy::update_copy(&target, |p| p.finish());
        return true;
    }
    if crate::copies::no_space() {
        log::warn!("{media}: no room for a scrub copy now");
        crate::proxy::update_copy(&target, |p| p.fail());
        return false;
    }
    {
        let mut writing = writing()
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
    crate::scheduler().submit(concat_media::Priority::Proxy, move || {
        let started = std::time::Instant::now();
        match crate::screen::copy_when_idle(|| {
            let result = write(&input, &target, size, range)?;
            if (hdr || crate::proxy::progress_of(&target).is_some()) && !crate::copies::usable(&target, &source) {
                return Err("incomplete editing copy".to_owned());
            }
            Ok(result)
        }) {
            Ok(frames) => {
                crate::scheduler()
                    .pool()
                    .adopt_scrub(Path::new(&source), target.clone());
                crate::copies::note_adopted(&target);
                crate::proxy::update_copy(&target, |p| p.finish());
                crate::copies::clear_no_space();
                log::info!(
                    "{source}: scrub copy of {frames} frames written in {:.1} s",
                    started.elapsed().as_secs_f64()
                );
            }
            Err(error) => {
                crate::proxy::update_copy(&target, |p| p.fail());
                if crate::copies::is_no_space(&error) {
                    crate::copies::mark_no_space();
                }
                log::warn!("{source}: no scrub copy: {error}");
            }
        }
        if let Ok(mut awaited) = awaited().lock() {
            awaited.remove(&source);
        }
        writing()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner())
            .remove(&target);
        // The shared folder keeps to its size: the oldest copies past
        // the limit go, never this one - the newest - nor one being
        // written.
        if let Some(root) = folder {
            let keep = [target].into_iter().collect();
            let _ = crate::copies::enforce_at(Some(&root), &keep, crate::copies::LIMIT);
        }
    });
    true
}

/// The files whose copy is queued or being written.
fn awaited() -> &'static Mutex<HashSet<String>> {
    static AWAITED: OnceLock<Mutex<HashSet<String>>> = OnceLock::new();
    AWAITED.get_or_init(|| Mutex::new(HashSet::new()))
}

/// Whether `media` is waiting for its scrub copy: queued or being written.
pub fn pending(media: &str) -> bool {
    awaited()
        .lock()
        .is_ok_and(|awaited| awaited.contains(media))
}

/// The copies being written now, by target, so one is never queued twice
/// and a sweep leaves it for its writer to finish.
fn writing() -> &'static Mutex<HashSet<PathBuf>> {
    static WRITING: OnceLock<Mutex<HashSet<PathBuf>>> = OnceLock::new();
    WRITING.get_or_init(|| Mutex::new(HashSet::new()))
}

/// The copies being written now, for the shared folder's limit to leave
/// alone.
pub(crate) fn writing_now() -> HashSet<PathBuf> {
    writing()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner())
        .clone()
}

/// Removes the copies under `project` that `keep` does not name: those of
/// media no longer in the project, or read as a range they no longer are.
/// One being written is left for its writer. Returns how many files went.
pub fn sweep(project: &Path, keep: &HashSet<PathBuf>) -> usize {
    sweep_at(crate::copies::root(), project, keep)
}

/// [`sweep`] for a named shared folder: the plumbing the tests pass
/// their own roots through. With a shared folder named, nothing goes:
/// a copy outlives the project it was written for - it answers the next
/// project that holds the same media - and the folder's own limit
/// (`crate::copies::enforce_limit`) is the only thing that clears it.
pub(crate) fn sweep_at(
    root: Option<&Path>,
    project: &Path,
    keep: &HashSet<PathBuf>,
) -> usize {
    if root.is_some() {
        return 0;
    }
    let dir = project.join("cache").join("scrub");
    let Ok(entries) = std::fs::read_dir(&dir) else {
        return 0;
    };
    let writing = writing()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    let mut removed = 0;
    for entry in entries.flatten() {
        let path = entry.path();
        if path.extension().is_some_and(|extension| extension == "mov")
            && !keep.contains(&path)
            && !writing.contains(&path)
            && std::fs::remove_file(&path).is_ok()
        {
            removed += 1;
        }
    }
    removed
}

/// Writes the scrub copy of `source`, read as `range`, at `size` to
/// `target`, through a temporary name moved into place only when whole.
/// Each slot of the copy's rate takes the file's frame nearest it, so a
/// sixty-frame file comes out at fifteen and a variable-rate one at an
/// even pace. In software: on a phone on every core, as its pictures are too
/// small to be given one of the chip's few decoders (see
/// `concat_media::hardware`); elsewhere on two threads, as a proxy is, so
/// the machine stays usable. Returns the frames written.
pub fn write(
    source: &str,
    target: &Path,
    (width, height): (u32, u32),
    range: Option<ColorRange>,
) -> Result<u64, String> {
    let info = concat_media::probe(source).map_err(|error| error.to_string())?;
    let duration = info.duration.map(|d| d.as_f64()).filter(|d| d.is_finite() && *d > 0.);
    let mut last_update = None;
    let rate = info
        .video
        .as_ref()
        .map(|video| video.frame_rate)
        .ok_or_else(|| "no video stream".to_owned())?;
    let copy_rate = rate_for(rate);
    if let Some(folder) = target.parent() {
        std::fs::create_dir_all(folder)
            .map_err(|error| format!("{}: {error}", folder.display()))?;
    }
    let partial = target.with_extension("part.mov");
    let mut options = DecodeOptions::default()
        .scaled_to(width, height)
        .nearest_to(copy_rate)
        .in_range(range);
    if !cfg!(target_os = "android") {
        options = options.in_software().threaded(2);
    }
    let mut decoder = Decoder::open(source, &options).map_err(|error| error.to_string())?;
    let mut writer = ScrubWriter::create(&partial, width, height, copy_rate, QUALITY)
        .map_err(|error| error.to_string())?;
    let result = (|| {
        let slot = copy_rate.frame_duration();
        let half = slot / Rational::from_int(2);
        let mut decoded: i64 = 0;
        // A frame that is the nearest to no slot is never converted: three
        // in four of a 60 fps clip's.
        while let Some(frame) = decoder.next_frame().map_err(|error| error.to_string())? {
            let at = decoder
                .position()
                .unwrap_or_else(|| rate.time_of_frame(decoded));
            decoded += 1;
            crate::screen::checkpoint()?;
            // The screen's own work outranks this copy: playback or a
            // drag asking for frames holds it, and the copy goes on from
            // here when the screen lets go.
            if decoded % 15 == 0 {
                crate::screen::step_aside();
            }
            // Every slot up to this frame's instant, and half a slot past
            // it, shows this frame: the nearest one to each.
            while copy_rate.time_of_frame(writer.written() as i64) <= at + half {
                writer
                    .write_frame(&frame)
                    .map_err(|error| error.to_string())?;
                if last_update.is_none_or(|t: std::time::Instant| t.elapsed().as_millis() >= 250) {
                    last_update = Some(std::time::Instant::now());
                    crate::proxy::update_copy(target, |p| {
                        p.duration = duration;
                        p.seconds = p.seconds.max(at.as_f64()).min(duration.unwrap_or(f64::MAX));
                    });
                }
            }
        }
        writer.finish().map_err(|error| error.to_string())?;
        Ok(writer.written())
    })();
    drop(writer);
    drop(decoder);
    match result {
        Ok(frames) => std::fs::rename(&partial, target)
            .map(|()| frames)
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
    use concat_core::frame::Frame;
    use concat_media::{EncodeOptions, Encoder};

    #[test]
    fn a_scrub_copy_is_small_and_never_larger_than_the_file() {
        assert_eq!(size_for(3840, 2160), (480, 270));
        assert_eq!(size_for(1080, 1920), (270, 480));
        assert_eq!(size_for(320, 180), (320, 180));
        let (w, h) = size_for(1921, 1081);
        assert!(w % 2 == 0 && h % 2 == 0);
    }

    #[test]
    fn a_fast_file_is_copied_at_fifteen() {
        let fifteen = FrameRate::from_int(15);
        assert_eq!(rate_for(FrameRate::SIXTY), fifteen);
        assert_eq!(rate_for(FrameRate::NTSC_30), fifteen);
        assert_eq!(rate_for(FrameRate::FILM), fifteen);
        assert_eq!(rate_for(FrameRate::from_int(12)), FrameRate::from_int(12));
    }

    /// A sixty-frame file's copy is fifteen frames a second, each the file's
    /// frame nearest that instant, and is adopted and read by a scrubbing
    /// request while a paused one still reads the file.
    #[test]
    fn a_written_scrub_copy_is_read_while_scrubbing_only() {
        let dir = std::env::temp_dir().join(format!("concat-scrub-copy-{}", std::process::id()));
        std::fs::create_dir_all(&dir).expect("temp dir");
        let media = dir.join("fast.mp4");
        {
            let mut encoder = Encoder::create(
                &media,
                1280,
                720,
                FrameRate::SIXTY,
                &EncodeOptions {
                    preset: "ultrafast".to_owned(),
                    hardware: false,
                    ..EncodeOptions::default()
                },
            )
            .expect("encodes");
            for index in 0..60u8 {
                let mut frame = Frame::black(1280, 720);
                frame.fill([index * 4, 20, 200, 255]);
                encoder.write_frame(&frame).expect("writes");
            }
            encoder.finish().expect("finishes");
        }
        let project = dir.join("project");
        let source = media.to_string_lossy().into_owned();
        assert!(ensure(&project, &source, 1280, 720, None, false));
        crate::scheduler().drain();
        let copy = path_for(&project, &source, None).expect("a path");
        let info = concat_media::probe(&copy).expect("the copy was written");
        let video = info.video.expect("has pictures");
        assert_eq!((video.width, video.height), (480, 270));
        assert_eq!(video.frame_rate, FrameRate::from_int(15));
        let pool = crate::scheduler().pool();
        assert_eq!(
            pool.scrub_of(Path::new(&source)).as_deref(),
            Some(copy.as_path())
        );
        // Two thirds of a second in, the file's frame 40 (red 160); the copy's
        // frame there is the file's nearest, two frames earlier.
        let time = FrameRate::SIXTY.time_of_frame(40);
        let scrubbing = pool
            .frame(&concat_media::FrameRequest::new(&source, time, 320, 180).for_scrub(true))
            .expect("reads the copy");
        let red = scrubbing.pixels()[0];
        assert!(
            red.abs_diff(160) < 16,
            "the copy's frame came back red {red}"
        );
        let paused = pool
            .frame(&concat_media::FrameRequest::new(&source, time, 320, 180))
            .expect("reads the file");
        assert_eq!((paused.width(), paused.height()), (320, 180));
        // Asked again, it is adopted, not written again; an HDR file gets none.
        assert!(ensure(&project, &source, 1280, 720, None, false));
        assert!(!ensure(&project, &source, 1280, 720, None, true));
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn a_sweep_keeps_what_is_named() {
        let scratch =
            std::env::temp_dir().join(format!("concat-scrub-sweep-{}", std::process::id()));
        let dir = scratch.join("cache").join("scrub");
        std::fs::create_dir_all(&dir).expect("a scrub folder");
        let kept = dir.join("1111111111111111.mov");
        let stale = dir.join("2222222222222222.mov");
        for file in [&kept, &stale] {
            std::fs::write(file, b"x").expect("writes");
        }
        let keep: HashSet<PathBuf> = [kept.clone()].into_iter().collect();
        assert_eq!(sweep(&scratch, &keep), 1);
        assert!(kept.is_file() && !stale.is_file());
        let _ = std::fs::remove_dir_all(&scratch);
    }

    /// With a shared folder named, a copy an older build left in a
    /// project's own cache is moved into it rather than written again,
    /// and a second project holding the same media gets the very same
    /// copy: nothing of its own is ever written.
    #[test]
    fn a_shared_folder_means_one_copy_for_every_project() {
        let dir =
            std::env::temp_dir().join(format!("concat-scrub-shared-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).expect("temp dir");
        let media = dir.join("clip.mp4");
        {
            let mut encoder = Encoder::create(
                &media,
                320,
                180,
                FrameRate::THIRTY,
                &EncodeOptions {
                    preset: "ultrafast".to_owned(),
                    hardware: false,
                    ..EncodeOptions::default()
                },
            )
            .expect("encodes");
            for index in 0..30u8 {
                let mut frame = Frame::black(320, 180);
                frame.fill([index.wrapping_mul(8), 20, 200, 255]);
                encoder.write_frame(&frame).expect("writes");
            }
            encoder.finish().expect("finishes");
        }
        let source = media.to_string_lossy().into_owned();
        // An older build's copy, in the first project's own cache under
        // the name the media gives.
        let first = dir.join("first");
        let legacy = first
            .join("cache")
            .join("scrub")
            .join(format!("{}.mov", name_for(&source, None).expect("a name")));
        std::fs::create_dir_all(legacy.parent().expect("a folder")).expect("folders");
        write(&source, &legacy, (320, 180), None).expect("writes the old build's copy");
        let before = std::fs::read(&legacy).unwrap();
        let shared = dir.join("copies");
        assert!(ensure_at(
            Some(shared.as_path()),
            &first,
            &source,
            320,
            180,
            None,
            false
        ));
        // Moved, not written: the target is the old build's whole copy
        // and nothing stays behind.
        let target =
            path_at(Some(shared.as_path()), &first, &source, None).expect("a path");
        assert_eq!(std::fs::read(&target).unwrap(), before, "moved, not rewritten");
        assert!(!legacy.exists(), "nothing stays behind");
        // The second project asks for the same media and gets the very
        // same copy.
        let second = dir.join("second");
        assert!(ensure_at(
            Some(shared.as_path()),
            &second,
            &source,
            320,
            180,
            None,
            false
        ));
        assert_eq!(
            path_at(Some(shared.as_path()), &second, &source, None).as_deref(),
            Some(target.as_path()),
            "both projects share the one copy"
        );
        let _ = std::fs::remove_dir_all(&dir);
    }

    /// A shared folder is never swept project by project: the copy of a
    /// video a project let go stays for the next project that holds it,
    /// and only the folder's limit clears it.
    #[test]
    fn a_shared_folder_is_never_swept_by_a_project() {
        let dir = std::env::temp_dir().join(format!("concat-scrub-nosweep-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        let media = dir.join("clip.mp4");
        std::fs::create_dir_all(&dir).expect("a folder");
        std::fs::write(&media, b"the media").expect("writes");
        let source = media.to_string_lossy().into_owned();
        let shared = dir.join("copies");
        let copy =
            path_at(Some(shared.as_path()), &dir, &source, None).expect("a path");
        std::fs::create_dir_all(copy.parent().expect("a folder")).expect("folders");
        std::fs::write(&copy, b"a copy of media the project let go").expect("writes");
        assert_eq!(sweep_at(Some(shared.as_path()), &dir, &HashSet::new()), 0);
        assert!(copy.is_file(), "the copy stays for the next project");
        let _ = std::fs::remove_dir_all(&dir);
    }

    /// The folder's limit leaves a copy its writer is still writing,
    /// however old the file it names.
    #[test]
    fn the_limit_leaves_a_copy_being_written() {
        let dir = std::env::temp_dir().join(format!("concat-scrub-writing-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        let media = dir.join("clip.mp4");
        std::fs::create_dir_all(&dir).expect("a folder");
        std::fs::write(&media, b"the media").expect("writes");
        let source = media.to_string_lossy().into_owned();
        let shared = dir.join("copies");
        let copy =
            path_at(Some(shared.as_path()), &dir, &source, None).expect("a path");
        std::fs::create_dir_all(copy.parent().expect("a folder")).expect("folders");
        std::fs::write(&copy, b"a copy on its way").expect("writes");
        std::fs::File::options()
            .write(true)
            .open(&copy)
            .expect("opens")
            .set_modified(std::time::SystemTime::UNIX_EPOCH)
            .expect("a modification time");
        writing()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner())
            .insert(copy.clone());
        assert_eq!(
            crate::copies::enforce_at(Some(shared.as_path()), &HashSet::new(), 1),
            0
        );
        assert!(copy.is_file(), "the writer's copy stays");
        writing()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner())
            .remove(&copy);
        let _ = std::fs::remove_dir_all(&dir);
    }
}
