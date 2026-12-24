// SPDX-License-Identifier: AGPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 CapCraft contributors

//! Each video's scrub copy, read while the playhead is dragged: written in
//! the background into the project's cache, one at a time, from the moment
//! the video is added or the project opens. Playback and the playhead at
//! rest read the files themselves. See `concat_host::scrub`.

use std::collections::{HashMap, HashSet};
use std::path::Path;

use concat_host::session::Session;
use concat_project::model::{ClipKind, MediaItem, MediaKind, Project};

/// One video a copy is made from: its path, size, the range it is read as
/// and whether it is HDR.
#[derive(Clone, PartialEq)]
struct Video {
    path: String,
    width: u32,
    height: u32,
    range: Option<concat_media::ColorRange>,
    hdr: bool,
}

fn video(item: &MediaItem) -> Option<(String, Video)> {
    if item.kind != MediaKind::Video || item.placeholder {
        return None;
    }
    Some((item.id.clone(), Video {
        path: item.path.clone(),
        width: item.width?,
        height: item.height?,
        range: item.color_range.map(concat_export::engine_range),
        hdr: item.color_space.is_hdr(),
    }))
}

fn videos(session: &Session) -> Vec<(String, Video)> {
    session.project().media.iter().filter_map(video).collect()
}

fn timeline_videos(project: &Project) -> Vec<(String, Video)> {
    let items: HashMap<_, _> = project.media.iter().map(|item| (item.id.as_str(), item)).collect();
    let mut seen = HashSet::new();
    let mut clips: Vec<_> = project.active().clips.iter().filter(|clip| clip.kind == ClipKind::Video).collect();
    clips.sort_by(|a, b| a.start.total_cmp(&b.start));
    clips.into_iter().filter_map(|clip| {
        let id = clip.media_id.as_str();
        seen.insert(id).then(|| items.get(id).and_then(|item| video(item))).flatten()
    }).collect()
}

fn timeline_preparation() -> bool {
    concat_media::perf::enabled(concat_media::perf::PREP_TIMELINE)
}

/// Queues a playback proxy for every video not in `seen` and only then its
/// scrub copy, then adds it there. A copy already written is adopted at
/// once. Both ride one lane that runs a job at a time, and playback waits
/// only on the proxies: a scrub copy - software work on a 4K original that
/// can take tens of seconds - queued ahead would hold the next clip's
/// proxy back, and with it every frame of that clip's playback. A video
/// still waiting on its proxy gets its scrub copy queued by the proxy's
/// own job when that lands, so every clip's proxy stays ahead of every
/// scrub copy even when the clips arrive one at a time.
pub(crate) fn see_to(session: &Session, tracker: &mut Tracker) {
    let sources = if timeline_preparation() {
        timeline_videos(session.project())
    } else {
        videos(session)
    };
    if !tracker.refresh && tracker.sources == sources {
        return;
    }
    tracker.refresh = false;
    tracker.sources = sources;
    schedule(session, tracker);
}

use crate::session::{Preparation, PreparationStage as Stage};
use concat_host::{proxy, scrub};
use std::sync::{Arc, Mutex, atomic::{AtomicU64, Ordering}};

#[derive(Default)]
pub(crate) struct Tracker {
    sources: Vec<(String, Video)>,
    refresh: bool,
    pub(crate) batch: Arc<Mutex<Batch>>,
}

impl Tracker {
    pub(crate) fn clear(&mut self) {
        self.refresh = true;
    }
}

#[derive(Default)]
pub(crate) struct Batch {
    id: u64,
    generation: u64,
    loading: bool,
    keys: HashSet<std::path::PathBuf>,
    jobs: Vec<Job>,
    total: u32,
    high: u32,
    attempt: u32,
    retryable: bool,
}

struct Job {
    index: u32,
    proxy: bool,
    duration: Option<f64>,
    progress: Arc<Mutex<proxy::CopyProgress>>,
}

pub(crate) fn retry(session: &Session, tracker: &mut Tracker) {
    {
        let mut batch = tracker.batch.lock().unwrap_or_else(|e| e.into_inner());
        if batch.loading || !batch.retryable {
            return;
        }
        batch.retryable = false;
        batch.attempt += 1;
    }
    schedule(session, tracker);
}

fn schedule(session: &Session, tracker: &Tracker) {
    let project = Path::new(session.path()).to_owned();
    let batch = tracker.batch.clone();
    let sources = tracker.sources.clone();
    let timeline_only = timeline_preparation();
    let generation = {
        let mut state = batch.lock().unwrap_or_else(|e| e.into_inner());
        state.generation += 1;
        state.loading = true;
        state.generation
    };
    concat_host::scheduler().submit(concat_media::Priority::Proxy, move || {
        let mut keys = HashSet::new();
        let mut proxy_keys = HashSet::new();
        let mut jobs = Vec::new();
        let mut total = 0;
        for (_, v) in sources {
            if batch.lock().unwrap_or_else(|e| e.into_inner()).generation != generation {
                return;
            }
            let path = proxy::path_for(&project, &v.path, v.range, v.hdr);
            let key = path.clone().unwrap_or_else(|| v.path.clone().into());
            if !keys.insert(key) {
                continue;
            }
            total += 1;
            let duration = concat_media::probe(&v.path).ok().and_then(|i| i.duration)
                .map(|d| d.as_f64()).filter(|d| d.is_finite() && *d > 0.);
            let needs_proxy = proxy::worth_a_proxy(&v.path, v.width, v.height, v.hdr);
            let mut add = |target: Option<std::path::PathBuf>, is_proxy| {
                let progress = target.as_deref().map(proxy::watch).unwrap_or_else(|| {
                    Arc::new(Mutex::new(proxy::CopyProgress { failed: true, ..Default::default() }))
                });
                jobs.push(Job { index: total, proxy: is_proxy, duration, progress });
            };
            if needs_proxy {
                if timeline_only {
                    proxy_keys.insert(path.clone().unwrap_or_else(|| v.path.clone().into()));
                }
                add(path, true);
            }
            // The eight-bit scrub writer deliberately refuses HDR.
            if !v.hdr {
                add(scrub::path_for(&project, &v.path, v.range), false);
            }
            let queued = needs_proxy && proxy::ensure(
                &project, &v.path, v.width, v.height, v.range, v.hdr,
            );
            if !queued || concat_host::scheduler().pool().proxy_of(Path::new(&v.path)).is_some() {
                scrub::ensure(&project, &v.path, v.width, v.height, v.range, v.hdr);
            }
        }
        let mut state = batch.lock().unwrap_or_else(|e| e.into_inner());
        if state.generation != generation {
            return;
        }
        let keys = if timeline_only { proxy_keys } else { keys };
        if keys != state.keys {
            static NEXT: AtomicU64 = AtomicU64::new(1);
            state.id = NEXT.fetch_add(1, Ordering::Relaxed);
            state.high = 0;
            state.attempt = 0;
            state.keys = keys;
        }
        state.total = total;
        state.jobs = jobs;
        state.loading = false;
    });
}

pub(crate) fn snapshot(batch: &Mutex<Batch>) -> Preparation {
    preparation_snapshot(&mut batch.lock().unwrap_or_else(|e| e.into_inner()), timeline_preparation())
}

fn preparation_snapshot(state: &mut Batch, timeline_only: bool) -> Preparation {
    let mut pending = 0;
    let mut proxies_pending = 0;
    let mut failed = false;
    let mut proxy_failed = false;
    let mut proxy_adopted = true;
    let mut current = None;
    let mut weight = 0.;
    let mut done = 0.;
    let mut known = true;
    for job in &state.jobs {
        let p = *job.progress.lock().unwrap_or_else(|e| e.into_inner());
        if !p.adopted {
            pending += 1;
            failed |= p.failed;
            if job.proxy {
                proxies_pending += 1;
                proxy_failed |= p.failed;
            }
            proxy_adopted &= !job.proxy;
            if current.is_none() || job.proxy && !matches!(current, Some((_, Stage::Proxy))) {
                current = Some((job.index, if job.proxy { Stage::Proxy } else { Stage::Scrub }));
            }
        }
        if timeline_only && !job.proxy {
            continue;
        }
        if let Some(duration) = job.duration.or(p.duration) {
            weight += duration;
            done += if p.adopted { duration } else { p.seconds.min(duration) };
        } else {
            known = false;
        }
    }
    let (mut index, mut stage) = current.unwrap_or((state.total, Stage::Done));
    if timeline_only && stage == Stage::Scrub {
        index = state.total;
    }
    if state.loading {
        pending = pending.max(1);
        stage = if timeline_only { Stage::Analyzing } else { Stage::Proxy };
        if timeline_only { index = 0; }
        failed = false;
        known = false;
    } else if if timeline_only { proxy_failed } else { failed } {
        stage = Stage::Failed;
    }
    state.retryable = failed;
    let blocking_pending = if timeline_only { proxies_pending } else { pending };
    let percent = if timeline_only && state.loading {
        None
    } else {
        proxy::preparation_percent(done, known.then_some(weight), blocking_pending, state.high)
    };
    if let Some(value @ 0..=99) = percent {
        state.high = value;
    }
    Preparation {
        batch: state.id, stage, index, total: state.total, percent, pending, blocking_pending,
        proxy_adopted: proxy_adopted && !state.loading, recoverable_failure: failed,
        attempt: state.attempt,
    }
}
/// Keeps the copies folder to its size: the oldest copies past the
/// limit go, logged each - never this project's own, nor one being
/// written. A copy outlives the project it was written for, for the
/// next one that holds the same media, so a project's sweep no longer
/// clears anything: only the folder's limit does.
pub(crate) fn sweep(session: &Session) {
    let project = Path::new(session.path());
    let mut keep: HashSet<std::path::PathBuf> = HashSet::new();
    for (_, video) in videos(session) {
        if let Some(copy) = concat_host::scrub::path_for(project, &video.path, video.range) {
            keep.insert(copy);
        }
        // Whichever of an HDR and an SDR proxy the media has, or will
        // have, is this project's own.
        for hdr in [true, false] {
            if let Some(proxy) =
                concat_host::proxy::path_for(project, &video.path, video.range, hdr)
            {
                keep.insert(proxy);
            }
        }
    }
    let removed = concat_host::copies::enforce_limit(&keep, concat_host::copies::LIMIT);
    if removed > 0 {
        log::info!(
            "{:.1} MB of copies removed from the shared folder, over its limit",
            removed as f64 / (1024.0 * 1024.0)
        );
    }
}


#[cfg(test)]
mod tests {
    use super::*;
    use concat_project::model::Clip;

    #[test]
    fn preparation_counts_active_video_sources_once() {
        let mut project = Project::with_video(Default::default());
        project.media = (0..9).map(|i| MediaItem {
            id: format!("m{i}"), path: format!("v{i}.mp4"), kind: MediaKind::Video,
            width: Some(1920), height: Some(1080), ..Default::default()
        }).collect();
        project.active_mut().clips = (0..8).chain(std::iter::once(0)).map(|i| Arc::new(Clip {
            media_id: format!("m{i}"), kind: ClipKind::Video, ..Default::default()
        })).collect();
        let total = timeline_videos(&project).len() as u32;
        let mut batch = Batch { total, loading: true, ..Default::default() };
        let analysis = preparation_snapshot(&mut batch, true);
        assert!(analysis.stage == Stage::Analyzing);
        assert_eq!((analysis.index, analysis.total, analysis.percent), (0, 8, None));
    }

    #[test]
    fn preparation_ignores_scrub_for_the_modal_and_never_reverses_progress() {
        let mut batch = Batch { total: 1, jobs: vec![Job {
            index: 1, proxy: false, duration: Some(10.), progress: Default::default(),
        }], ..Default::default() };
        let legacy = preparation_snapshot(&mut batch, false);
        assert_eq!((legacy.pending, legacy.blocking_pending, legacy.percent), (1, 1, Some(0)));
        let navigation = preparation_snapshot(&mut batch, true);
        assert_eq!((navigation.pending, navigation.blocking_pending, navigation.percent), (1, 0, Some(100)));
        let progress = Arc::new(Mutex::new(proxy::CopyProgress::default()));
        batch.jobs.push(Job { index: 1, proxy: true, duration: Some(10.), progress: progress.clone() });
        let percentages = [4., 3., 6., 2., 8.].map(|seconds| {
            progress.lock().unwrap().seconds = seconds;
            preparation_snapshot(&mut batch, true).percent
        });
        assert_eq!(percentages, [Some(40), Some(40), Some(60), Some(60), Some(80)]);
    }
}
