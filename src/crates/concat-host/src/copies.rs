// SPDX-License-Identifier: AGPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 CapCraft contributors

//! Where the scrub and proxy copies live: one folder every project
//! shares, or each project's own cache as before when the app named no
//! folder.
//!
//! A copy costs minutes of CPU to write and answers any project the
//! same media is in, so a phone names one folder of its own at start
//! ([`set_root`]) and every project's copies live there under the name
//! their media gives them. A copy then outlives the project it was
//! written for - the sweep that cleared a project's own cache of the
//! media it had let go would kill the next project's reuse - so nothing
//! clears the shared folder project by project: it keeps to a size
//! ([`LIMIT`]), and the oldest copies go when it grows past it. A copy
//! an older build left in a project's own cache is moved in ([`adopt`])
//! rather than written again.

use std::collections::HashSet;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Mutex, OnceLock};
use std::time::SystemTime;

use concat_core::time::Rational;
use concat_media::decode::{DecodeOptions, Decoder, FrameSource};

/// The shared folder, when the app named one at start.
static ROOT: OnceLock<PathBuf> = OnceLock::new();

/// Names the one folder every project's copies live in, once at start.
/// Later calls do nothing, like the engine's own start.
pub fn set_root(root: PathBuf) {
    let _ = ROOT.set(root);
}

/// The shared folder, when the app named one at start.
pub fn root() -> Option<&'static Path> {
    ROOT.get().map(PathBuf::as_path)
}

/// The most both copy folders together may hold - four gigabytes -
/// before the oldest copies start going. A scrub copy is about ten
/// megabytes a minute and a proxy a quarter of the pixels: this holds
/// dozens of videos.
pub const LIMIT: u64 = 4 * 1024 * 1024 * 1024;

/// The folder copies of `kind` ("scrub", "proxy") live in under
/// `project`: the shared folder's own subfolder when the app named one,
/// else the project's cache as before.
pub fn folder(project: &Path, kind: &str) -> PathBuf {
    folder_at(root(), project, kind)
}

/// [`folder`] for a named `root`: the plumbing the copy modules' tests
/// pass their own roots through.
pub(crate) fn folder_at(root: Option<&Path>, project: &Path, kind: &str) -> PathBuf {
    root.map(|root| root.join(kind))
        .unwrap_or_else(|| project.join("cache").join(kind))
}

/// Moves a copy an older build left in a project's own cache into the
/// folder copies live in now: same media, same name. Nothing happens
/// when the target is there already or there is nothing to move.
/// Returns whether the target is there now.
pub fn adopt(legacy: &Path, target: &Path) -> bool {
    if target.is_file() {
        return true;
    }
    if !legacy.is_file() {
        return false;
    }
    if let Some(folder) = target.parent() {
        let _ = std::fs::create_dir_all(folder);
    }
    // A rename; a copy when something holds the legacy file open and
    // Windows will not move it.
    let moved = std::fs::rename(legacy, target)
        .or_else(|_| std::fs::copy(legacy, target).map(|_| ()))
        .is_ok();
    if moved {
        log::info!(
            "copies: {} adopted from the project's own cache",
            target.display()
        );
    }
    moved
}

/// Whether the copy at `target` of `origin` is whole: it probes as a
/// video, its length is the original's, and a frame decodes at its start
/// and at its end. A copy cut short by a crash or a full disk fails one
/// of these; a complete one passes all of them.
pub(crate) fn whole(target: &Path, origin: &str) -> bool {
    let Ok(copy) = concat_media::probe(target) else {
        return false;
    };
    let (Some(video), Some(length)) = (copy.video.as_ref(), copy.duration) else {
        return false;
    };
    if video.width == 0 || video.height == 0 || length <= Rational::ZERO {
        return false;
    }
    let Ok(source) = concat_media::probe(origin) else {
        return false;
    };
    let Some(expected) = source.duration else {
        return false;
    };
    let gap = if length > expected {
        length - expected
    } else {
        expected - length
    };
    // Written slot by slot at its own rate, so its end can fall between
    // the original's last frame and the next: a tenth of a short file,
    // never more than a second of a long one.
    let tolerance = if expected > Rational::from_int(10) {
        Rational::from_int(1)
    } else {
        expected / Rational::from_int(10)
    };
    if gap > tolerance {
        return false;
    }
    let reads = |at: Rational| {
        Decoder::open(target, &DecodeOptions::default().starting_at(at).limited_to(2))
            .ok()
            .and_then(|mut decoder| decoder.next_frame().ok().flatten())
            .is_some()
    };
    let near_end = if length > Rational::new(1, 2) {
        length - Rational::new(1, 2)
    } else {
        Rational::ZERO
    };
    reads(Rational::ZERO) && reads(near_end)
}

/// The copies already checked whole this run: a copy's name holds its
/// media's size and modification time, so a path checked once stays
/// whole - the file under it is never written in place.
fn verified() -> &'static Mutex<HashSet<PathBuf>> {
    static VERIFIED: OnceLock<Mutex<HashSet<PathBuf>>> = OnceLock::new();
    VERIFIED.get_or_init(|| Mutex::new(HashSet::new()))
}

/// Whether the copy at `target` of `origin` may be read: whole, checked
/// once per path and remembered. Called outside every copy lock.
pub(crate) fn usable(target: &Path, origin: &str) -> bool {
    {
        let verified = verified()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        if verified.contains(target) {
            return true;
        }
    }
    if !whole(target, origin) {
        return false;
    }
    verified()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner())
        .insert(target.to_path_buf());
    true
}

/// The copies already written again after being found broken: one more
/// try each, so a file that keeps coming out broken does not spin.
fn retried() -> &'static Mutex<HashSet<PathBuf>> {
    static RETRIED: OnceLock<Mutex<HashSet<PathBuf>>> = OnceLock::new();
    RETRIED.get_or_init(|| Mutex::new(HashSet::new()))
}

/// Whether a broken copy at `target` may be written again: the first
/// ask yes, later ones no.
pub(crate) fn allows_retry(target: &Path) -> bool {
    retried()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner())
        .insert(target.to_path_buf())
}

/// The copies a reader holds open, adopted into the pool: the limit
/// leaves them alone even when their file is old.
fn adopted() -> &'static Mutex<HashSet<PathBuf>> {
    static ADOPTED: OnceLock<Mutex<HashSet<PathBuf>>> = OnceLock::new();
    ADOPTED.get_or_init(|| Mutex::new(HashSet::new()))
}

/// Notes that a reader holds the copy at `copy` open.
pub(crate) fn note_adopted(copy: &Path) {
    adopted()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner())
        .insert(copy.to_path_buf());
}

/// Whether the disk was full the last time a copy failed.
static NO_SPACE: AtomicBool = AtomicBool::new(false);

/// Whether a copy failed for want of disk space, and none has been written
/// since space was freed.
pub(crate) fn no_space() -> bool {
    NO_SPACE.load(Ordering::Relaxed)
}

/// Records that a copy failed because the disk is full.
pub(crate) fn mark_no_space() {
    NO_SPACE.store(true, Ordering::Relaxed);
}

/// Records that a copy landed: there is room again.
pub(crate) fn clear_no_space() {
    NO_SPACE.store(false, Ordering::Relaxed);
}

/// Whether a write's error text is the disk being full, on either system.
pub(crate) fn is_no_space(error: &str) -> bool {
    let error = error.to_ascii_lowercase();
    error.contains("no space left")
        || error.contains("os error 28")
        || error.contains("not enough space")
        || error.contains("os error 112")
        || error.contains("disk full")
}

/// Removes the oldest copies, by mtime, until the shared folders fit
/// `limit` bytes: the ones in `keep` - the open project's own -, the
/// ones a reader holds open and the ones being written are left alone.
/// Returns the bytes removed.
pub fn enforce_limit(keep: &HashSet<PathBuf>, limit: u64) -> u64 {
    enforce_at(root(), keep, limit)
}

/// [`enforce_limit`] for a named `root`: the plumbing the copy modules'
/// tests pass their own roots through.
pub(crate) fn enforce_at(
    root: Option<&Path>,
    keep: &HashSet<PathBuf>,
    limit: u64,
) -> u64 {
    let Some(root) = root else {
        return 0;
    };
    let mut busy = crate::scrub::writing_now();
    busy.extend(crate::proxy::writing_now());
    let held = adopted()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner())
        .clone();
    let mut total: u64 = 0;
    let mut evictable: Vec<(PathBuf, SystemTime, u64)> = Vec::new();
    for kind in ["scrub", "proxy"] {
        let Ok(entries) = std::fs::read_dir(root.join(kind)) else {
            continue;
        };
        for entry in entries.flatten() {
            let path = entry.path();
            // A partial copy is on its way in or out: neither counted
            // nor touched.
            if path
                .file_name()
                .is_some_and(|name| name.to_string_lossy().contains(".part."))
            {
                continue;
            }
            let Ok(meta) = entry.metadata() else {
                continue;
            };
            if !meta.is_file() {
                continue;
            }
            let modified = meta.modified().unwrap_or(SystemTime::UNIX_EPOCH);
            let len = meta.len();
            total += len;
            if keep.contains(&path) || busy.contains(&path) || held.contains(&path) {
                continue;
            }
            evictable.push((path, modified, len));
        }
    }
    if total <= limit {
        return 0;
    }
    evictable.sort_by_key(|&(_, modified, _)| modified);
    let mut removed: u64 = 0;
    for (path, _, len) in evictable {
        if total <= limit {
            break;
        }
        if std::fs::remove_file(&path).is_ok() {
            total -= len;
            removed += len;
            log::info!(
                "copies: {} removed, {:.1} MB, the folder was over {:.1} GB",
                path.display(),
                len as f64 / (1024.0 * 1024.0),
                limit as f64 / (1024.0 * 1024.0 * 1024.0)
            );
        }
    }
    if removed > 0 {
        // Room was made: a copy that failed on a full disk may be tried
        // again.
        clear_no_space();
    }
    removed
}

#[cfg(test)]
mod tests {
    use super::*;

    use concat_core::frame::Frame;
    use concat_core::time::FrameRate;
    use concat_media::{EncodeOptions, Encoder, FrameSink};

    /// A tiny H.264 video, a second long, to copy.
    fn a_small_video(dir: &Path) -> String {
        std::fs::create_dir_all(dir).expect("a folder");
        let media = dir.join("clip.mp4");
        let mut encoder = Encoder::create(
            &media,
            64,
            36,
            FrameRate::THIRTY,
            &EncodeOptions {
                preset: "ultrafast".to_owned(),
                hardware: false,
                ..EncodeOptions::default()
            },
        )
        .expect("encodes");
        for index in 0..30u8 {
            let mut frame = Frame::black(64, 36);
            frame.fill([index.wrapping_mul(8), 20, 200, 255]);
            encoder.write_frame(&frame).expect("writes");
        }
        encoder.finish().expect("finishes");
        media.to_string_lossy().into_owned()
    }

    /// A copy is whole only when it probes as a video of the original's
    /// length and its start and end both decode: one cut short, one that
    /// is no video and one that is not there are all refused, and the
    /// original is never touched.
    #[test]
    fn a_copy_is_whole_only_when_it_reads_as_the_original() {
        let dir = std::env::temp_dir().join(format!("concat-copies-whole-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        let source = a_small_video(&dir);
        let target = dir.join("copy.mp4");
        crate::proxy::write(&source, &target, (32, 18), None).expect("writes a copy");
        assert!(whole(&target, &source), "a finished copy is whole");

        let len = std::fs::metadata(&target).expect("meta").len();
        std::fs::File::options()
            .write(true)
            .open(&target)
            .expect("opens")
            .set_len(len / 2)
            .expect("truncates");
        assert!(!whole(&target, &source), "a copy cut short is not whole");

        let rubbish = dir.join("rubbish.mp4");
        std::fs::write(&rubbish, b"not a video").expect("writes");
        assert!(!whole(&rubbish, &source), "no video stream, no copy");
        assert!(!whole(&dir.join("missing.mp4"), &source));
        assert!(Path::new(&source).is_file(), "the original is untouched");
        let _ = std::fs::remove_dir_all(&dir);
    }

    /// A broken copy may be written again once, and only once: a file
    /// that keeps coming out broken must not spin.
    #[test]
    fn a_broken_copy_is_retried_once() {
        let target = std::env::temp_dir().join(format!("concat-copies-retry-{}.mp4", std::process::id()));
        assert!(allows_retry(&target), "the first retry");
        assert!(!allows_retry(&target), "and no more");
    }

    /// The folder's limit never takes a copy a reader holds open.
    #[test]
    fn the_limit_leaves_an_adopted_copy() {
        let dir = std::env::temp_dir().join(format!("concat-copies-open-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        let scrub = dir.join("scrub");
        std::fs::create_dir_all(&scrub).expect("a folder");
        let open = scrub.join("open.mov");
        let stale = scrub.join("stale.mov");
        for file in [&open, &stale] {
            std::fs::write(file, vec![b'x'; 100]).expect("writes");
            std::fs::File::options()
                .write(true)
                .open(file)
                .expect("opens")
                .set_modified(SystemTime::UNIX_EPOCH)
                .expect("a time");
        }
        note_adopted(&open);
        let removed = enforce_at(Some(&dir), &HashSet::new(), 100);
        assert_eq!(removed, 100, "only the stale one, 100 bytes");
        assert!(open.is_file(), "the reader's copy stays");
        assert!(!stale.is_file());
        let _ = std::fs::remove_dir_all(&dir);
    }

    /// A full disk is recognised from the error, stops new copies from
    /// being queued, and is cleared as soon as the limit frees space.
    #[test]
    fn no_space_is_recognised_marked_and_cleared() {
        assert!(is_no_space("No space left on device (os error 28)"));
        assert!(is_no_space("There is not enough space on the disk. (os error 112)"));
        assert!(!is_no_space("Invalid data found when processing input"));
        let dir = std::env::temp_dir().join(format!("concat-copies-space-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        let proxy = dir.join("proxy");
        std::fs::create_dir_all(&proxy).expect("a folder");
        std::fs::write(proxy.join("old.mp4"), vec![b'x'; 100]).expect("writes");
        mark_no_space();
        assert!(no_space());
        assert_eq!(enforce_at(Some(&dir), &HashSet::new(), 0), 100);
        assert!(!no_space(), "space freed, copies may be queued again");
        let _ = std::fs::remove_dir_all(&dir);
    }

    /// A named folder holds the copies and no project's own does; one
    /// that was never named keeps the copies in the project's cache.
    #[test]
    fn a_named_folder_holds_what_the_projects_cache_did() {
        let dir = std::env::temp_dir().join(format!("concat-copies-folder-{}", std::process::id()));
        let project = dir.join("project");
        let shared = dir.join("copies");
        assert_eq!(
            folder_at(Some(&shared), &project, "scrub"),
            shared.join("scrub")
        );
        assert_eq!(
            folder_at(None, &project, "proxy"),
            project.join("cache").join("proxy")
        );
    }

    /// An old build's copy is moved into the folder copies live in now,
    /// and one already there, or nothing to move, is left alone.
    #[test]
    fn an_old_builds_copy_is_moved_in_not_written_again() {
        let dir = std::env::temp_dir().join(format!("concat-copies-adopt-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(dir.join("legacy")).expect("a folder");
        let legacy = dir.join("legacy").join("1111111111111111.mov");
        std::fs::write(&legacy, b"the old build's copy").expect("writes");
        assert!(
            adopt(&legacy, &dir.join("shared").join("1111111111111111.mov")),
            "moved in"
        );
        assert!(!legacy.is_file(), "nothing stays behind");
        let target = dir.join("shared").join("1111111111111111.mov");
        assert_eq!(
            std::fs::read(&target).expect("the moved copy"),
            *b"the old build's copy"
        );
        // Asked again with nothing to move: still there, nothing done.
        assert!(adopt(&legacy, &target));
        assert!(!adopt(&dir.join("missing"), &dir.join("shared").join("2.mov")));
        let _ = std::fs::remove_dir_all(&dir);
    }

    /// The folder's limit removes the oldest copies first, and never
    /// the open project's own nor one on its way in or out.
    #[test]
    fn the_limit_takes_the_oldest_copies_only() {
        let dir = std::env::temp_dir().join(format!("concat-copies-limit-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        let scrub = dir.join("scrub");
        std::fs::create_dir_all(&scrub).expect("a folder");
        let write = |name: &str, bytes: usize, when: SystemTime| {
            let path = scrub.join(name);
            std::fs::write(&path, vec![b'x'; bytes]).expect("writes");
            std::fs::File::options()
                .write(true)
                .open(&path)
                .expect("opens")
                .set_modified(when)
                .expect("a modification time");
        };
        let day = std::time::Duration::from_secs(24 * 60 * 60);
        write("old.mov", 100, SystemTime::UNIX_EPOCH);
        write("kept.mov", 100, SystemTime::UNIX_EPOCH + day);
        write("1111111111111111.part.mov", 100, SystemTime::UNIX_EPOCH + 2 * day);
        let kept: HashSet<PathBuf> = [scrub.join("kept.mov")].into_iter().collect();
        // Old and kept together are 200 bytes; a limit of 150 leaves
        // the kept copy and takes the old one. The partial is not
        // counted, and never taken.
        let removed = enforce_at(Some(&dir), &kept, 150);
        assert_eq!(removed, 100, "the oldest copy, 100 bytes");
        assert!(!scrub.join("old.mov").is_file(), "the oldest went");
        assert!(scrub.join("kept.mov").is_file(), "the project's own stayed");
        assert!(
            scrub.join("1111111111111111.part.mov").is_file(),
            "one on its way in stayed"
        );
        // Under the limit, nothing goes.
        assert_eq!(enforce_at(Some(&dir), &HashSet::new(), 150), 0);
        assert!(scrub.join("kept.mov").is_file());
        assert!(scrub.join("1111111111111111.part.mov").is_file());
        let _ = std::fs::remove_dir_all(&dir);
    }
}
