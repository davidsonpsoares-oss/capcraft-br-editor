// SPDX-License-Identifier: AGPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 Jareer Abdullah and Concat contributors

//! The paused monitor's true frame.
//!
//! One reader pool for the app's lifetime: its whole value is what stays
//! warm between scrubs. The pool locks per reader, so a frame is decoded on
//! whatever thread the caller chose while another thread decodes ahead on a
//! different file - the window debounces and drops stale results, so a slow
//! decode never wedges anything but itself.
//!
//! With the `gpu` feature and a device from [`Monitor::with_gpu`], a frame
//! is drawn on that device and handed back as a texture: decoded pictures
//! go up once, the composite happens where it is shown, and no pixel comes
//! back down. A frame is therefore two calls and not one -
//! [`Monitor::frame_sources`] anywhere, [`Monitor::texture_of`] on the
//! thread that owns the device - because the drawing is not a thing a
//! worker may do; see `texture_of`.

use std::path::PathBuf;
use std::sync::{Arc, Mutex};
use std::time::Instant;

use concat_export::ExportClip;
use concat_project::DocumentSettings;
use concat_project::model::ColorSpace;

/// How far ahead of the playhead playback opens the file a cut leads to;
/// see [`Monitor::prefetch`].
const NEXT_CUT: f64 = 1.0;
const PLAY_NEXT_CUT: f64 = 2.0;

/// How long a paused picture's reader stays open once a play has begun; see
/// `ReaderPool::close_paused`.
const PAUSED_READER: std::time::Duration = std::time::Duration::from_millis(1500);

/// How often a play says what memory it holds, with the log on.
const MEMORY_LINE: std::time::Duration = std::time::Duration::from_secs(2);

fn next_cut_requests(
    plan: &concat_export::PreviewPlan,
    time: f64,
    horizon: f64,
    reading: concat_media::Reading,
    moments: &[concat_media::Moment],
    sent: &mut Vec<PathBuf>,
) -> Vec<concat_media::FrameRequest> {
    let far = concat_export::preview_moments(plan, time + horizon, 1, reading)
        .pop().map(|moment| moment.frames).unwrap_or_default();
    let near = |path: &PathBuf| {
        moments.iter().any(|moment| moment.frames.iter().any(|read| &read.path == path))
    };
    // A later cut into a path opens it afresh after it leaves both windows.
    sent.retain(|path| near(path) || far.iter().any(|read| &read.path == path));
    let mut fresh: Vec<concat_media::FrameRequest> = Vec::new();
    for request in far {
        if !request.still && !near(&request.path) && !sent.contains(&request.path)
            && (horizon == NEXT_CUT || !fresh.iter().any(|read| read.path == request.path))
        {
            fresh.push(request);
        }
    }
    sent.extend(fresh.iter().map(|request| request.path.clone()));
    fresh
}

/// A frame request: the instant and the size, with the clips coming from
/// the session that owns them.
#[derive(Clone, Copy, Debug)]
pub struct FrameSpec {
    /// The timeline instant to composite, in seconds.
    pub time: f64,
    /// Preview frame width in pixels.
    pub width: u32,
    /// Preview frame height in pixels.
    pub height: u32,
    /// The picture is moving - playing - rather than paused or scrubbed:
    /// what tells the scheduler which way to decode ahead.
    pub moving: bool,
    /// Read each file's proxy where it has one - the low stand-in that
    /// keeps playback smooth - rather than the file. A moving picture at
    /// less than full quality; at Full the file itself plays, since a
    /// proxy drawn at full size is a blur, which is what Full was picked
    /// against.
    pub proxy: bool,
    /// The playhead is being dragged: read each file's scrub copy where it
    /// has one, else its proxy - any instant one decode away, the picture
    /// coarse until the drag stops and the paused monitor asks for the file.
    pub scrub: bool,
    /// What the timeline is output in: an HDR one keeps its clips' light
    /// above white and is rolled off for the SDR screen.
    pub color_space: ColorSpace,
    /// What shows where no picture covers the frame; see
    /// `VideoSettings::canvas`.
    pub canvas: [u8; 4],
}

impl FrameSpec {
    /// Which copy of each file the frame is read from.
    pub fn reading(&self) -> concat_media::Reading {
        if self.scrub {
            concat_media::Reading::Scrub
        } else if self.proxy {
            concat_media::Reading::Proxy
        } else {
            concat_media::Reading::Original
        }
    }
}

type Video = Arc<concat_core::frame::Frame>;
type Key = concat_core::timeline::ClipId;
type Requests = Vec<(Key, concat_media::FrameRequest)>;
type Waiting = (u32, Instant, u32);

fn wait_sequence(waiting: &mut Option<Waiting>, missing: Option<u32>) -> Option<Waiting> {
    if let Some(clip) = missing {
        let (_, _, frames) = waiting.get_or_insert_with(|| (clip, Instant::now(), 0));
        *frames = frames.saturating_add(1);
        None
    } else {
        waiting.take()
    }
}

#[derive(Default)]
struct Live {
    clips: std::sync::Weak<Vec<ExportClip>>,
    size: (u32, u32),
    last: f64,
    frames: Arc<Mutex<std::collections::HashMap<Key, Video>>>,
    pending: Arc<Mutex<Option<(std::sync::Weak<Mutex<std::collections::HashMap<Key, Video>>>, Requests)>>>,
    wake: Option<std::sync::mpsc::SyncSender<()>>,
    waiting: Option<Waiting>,
}

impl Live {
    fn note_waiting(&mut self, missing: Option<u32>) {
        if let Some((clip, at, frames)) = wait_sequence(&mut self.waiting, missing) && concat_media::perf::logging() {
            log::info!("perf waiting clip={clip} frames={frames} ms={}", at.elapsed().as_millis());
        }
    }

    fn invalidate(&mut self) {
        if self.waiting.is_some() { self.note_waiting(None); }
        self.frames = Arc::default();
        self.pending.lock().unwrap_or_else(|e| e.into_inner()).take();
        self.clips = Default::default();
    }

    fn queue(&mut self, pool: &Arc<concat_media::ReaderPool>, requests: Requests) {
        if requests.is_empty() { return; }
        if self.wake.is_none() {
            let (tx, rx) = std::sync::mpsc::sync_channel(1);
            let work = self.pending.clone();
            let pool = pool.clone();

            if std::thread::Builder::new().name("preview-video".into()).spawn(move || {
                while rx.recv().is_ok() {
                    let job = work.lock().unwrap_or_else(|e| e.into_inner()).take();
                    if let Some((frames, requests)) = job {
                        for (key, request) in requests {
                            let Some(frames) = frames.upgrade() else { break };
                            if let Ok(image) = pool.frame(&request) {
                                frames.lock().unwrap_or_else(|e| e.into_inner()).insert(key, image);
                            }
                        }
                    }
                }
            }).is_ok() { self.wake = Some(tx); }
        }
        *self.pending.lock().unwrap_or_else(|e| e.into_inner()) =
            Some((Arc::downgrade(&self.frames), requests));
        if let Some(wake) = &self.wake { let _ = wake.try_send(()); }
    }
}

type AheadJob = (Arc<Vec<ExportClip>>, DocumentSettings, FrameSpec, u32);

#[derive(Default)]
struct Latest<T> {
    running: bool,
    pending: Option<T>,
    epoch: u64,
}

impl<T> Latest<T> {
    fn offer(&mut self, job: T) -> bool {
        self.pending = Some(job);
        !std::mem::replace(&mut self.running, true)
    }

    fn next(&mut self) -> Option<(u64, T)> {
        let job = self.pending.take();
        self.running = job.is_some();
        job.map(|item| (self.epoch, item))
    }

    fn invalidate(&mut self) {
        self.pending = None;
        self.epoch = self.epoch.wrapping_add(1);
    }
}

struct Ahead {
    jobs: Latest<AheadJob>,
    clips: std::sync::Weak<Vec<ExportClip>>,
    time: f64,
}

impl Default for Ahead {
    fn default() -> Self {
        Self {
            jobs: Latest { running: false, pending: None, epoch: 0 },
            clips: Default::default(),
            time: 0.0,
        }
    }
}

/// The reader pool behind the monitor, shareable across threads.
#[derive(Clone)]
pub struct Monitor {
    ahead: Arc<Mutex<Ahead>>,
    live: Arc<Mutex<Live>>,
    pool: Arc<concat_media::ReaderPool>,
    /// The last clip list's plan, kept until the list changes: playback
    /// and scrubbing ask for many instants of one document, and the plan
    /// is the half of a frame that does not depend on the instant.
    plan: Arc<Mutex<Option<PlanEntry>>>,
    /// The files a coming cut leads into that playback has already sent
    /// to be opened early, so each is opened once and not once a frame.
    early: Arc<Mutex<Vec<PathBuf>>>,
    /// The paused picture last asked for: what a play that is about to start
    /// will show, and at what size; see [`Monitor::warm_play`].
    rest: Arc<Mutex<Option<Rest>>>,
    #[cfg(feature = "gpu")]
    gpu: Option<Arc<Mutex<concat_render::WgpuCompositor>>>,
}

type Rest = (Arc<Vec<ExportClip>>, DocumentSettings, FrameSpec);

/// One kept plan and what it was built for.
struct PlanEntry {
    clips: Arc<Vec<ExportClip>>,
    width: u32,
    height: u32,
    rate: (i64, i64),
    color_space: ColorSpace,
    canvas: [u8; 4],
    plan: Arc<concat_export::PreviewPlan>,
}

/// The wgpu the monitor's textures belong to.
#[cfg(feature = "gpu")]
pub use concat_render::wgpu;

impl Default for Monitor {
    fn default() -> Self {
        Self::new()
    }
}

impl Monitor {
    /// A monitor with the engine's default pool budget.
    pub fn new() -> Self {
        Self {
            pool: Arc::clone(crate::scheduler().pool()),
            plan: Arc::new(Mutex::new(None)),
            early: Arc::new(Mutex::new(Vec::new())),
            ahead: Arc::default(),
            live: Arc::default(),
            rest: Arc::default(),
            #[cfg(feature = "gpu")]
            gpu: None,
        }
    }

    /// A monitor that composites on `device` - the window's - so
    /// [`Monitor::texture_of`] yields textures the window shows as they
    /// are.
    #[cfg(feature = "gpu")]
    pub fn with_gpu(device: wgpu::Device, queue: wgpu::Queue) -> Self {
        Self {
            pool: Arc::clone(crate::scheduler().pool()),
            plan: Arc::new(Mutex::new(None)),
            early: Arc::new(Mutex::new(Vec::new())),
            ahead: Arc::default(),
            live: Arc::default(),
            rest: Arc::default(),
            gpu: Some(Arc::new(Mutex::new(
                concat_render::WgpuCompositor::with_device(device, queue),
            ))),
        }
    }

    /// Lets the GPU's frame textures go down to a quarter of their budget,
    /// for when playback stops: the pool fills as frames stream past, and a
    /// still picture needs only the few it shows. Nothing without a GPU.
    pub fn shrink(&self) {
        self.cancel_play();
        // A phone's pictures are drawn on compositors of their own, not on
        // a window's device: asked for memory, they were never told.
        concat_export::shrink_previews(0.25);
        #[cfg(feature = "gpu")]
        if let Some(gpu) = self.gpu.as_ref() {
            gpu.lock()
                .unwrap_or_else(|poisoned| poisoned.into_inner())
                .shrink_pool(0.25);
        }
    }

    /// A compositor of its own on the window's device, for work off the
    /// monitor's thread - the effect cards. None without a GPU here.
    #[cfg(feature = "gpu")]
    pub fn sibling(&self) -> Option<concat_render::WgpuCompositor> {
        let gpu = self.gpu.as_ref()?;
        let gpu = gpu.lock().unwrap_or_else(|poisoned| poisoned.into_inner());
        Some(gpu.sibling())
    }

    /// [`Monitor::sibling`] for work on a thread of its own - the export,
    /// the effect cards - where the window's queue can take it, and None
    /// on Vulkan, where the work then opens a device of its own. Skia
    /// submits the window's frames to the raw Vulkan queue without wgpu's
    /// lock, and a Vulkan queue must not be submitted to from two threads
    /// at once: an export from the window on Linux lost the device part
    /// way through, and the window's with it (#324). Direct3D 12 and Metal
    /// queues take submissions from any thread, so there the work stays on
    /// the window's device, which is what kept the export alive on Windows
    /// laptops with NVIDIA chips (#202).
    #[cfg(feature = "gpu")]
    pub fn off_thread(&self) -> Option<concat_render::WgpuCompositor> {
        let gpu = self.gpu.as_ref()?;
        let gpu = gpu.lock().unwrap_or_else(|poisoned| poisoned.into_inner());
        (gpu.adapter_info().backend != wgpu::Backend::Vulkan).then(|| gpu.sibling())
    }

    /// Whether frames can be composited on the GPU.
    pub fn has_gpu(&self) -> bool {
        #[cfg(feature = "gpu")]
        {
            self.gpu.is_some()
        }
        #[cfg(not(feature = "gpu"))]
        {
            false
        }
    }

    /// Makes `frame` the still the pool serves under `path`, a name no
    /// file has; see `ReaderPool::hold_still`.
    pub fn hold_still(&self, path: &std::path::Path, frame: Arc<concat_core::frame::Frame>) {
        self.pool.hold_still(path, frame);
    }

    /// The pictures a monitor frame is made of, decoded and placed but not
    /// yet drawn.
    ///
    /// The half of a frame that is safe on any thread: it reads files and
    /// the reader pool and never touches the device. The other half is
    /// [`Monitor::texture_of`], which is safe on exactly one - see there
    /// for why the two are split at all.
    #[cfg(feature = "gpu")]
    pub fn frame_sources(
        &self,
        clips: Arc<Vec<ExportClip>>,
        settings: &DocumentSettings,
        spec: FrameSpec,
    ) -> Result<concat_export::PreviewSources, String> {
        let plan = self.plan_for(clips, settings, spec);
        concat_export::preview_sources_of(&self.pool, &plan, spec.time, spec.reading())
    }

    /// Draws [`Monitor::frame_sources`] into a texture on the device this
    /// monitor was given: `Rgba8Unorm`, `spec.width` by `spec.height`,
    /// bindable and renderable. Errs without a device, or once the device
    /// is lost.
    ///
    /// # Call this from the thread that owns the device, and nowhere else
    ///
    /// That device is the window's, and the window's renderer took the
    /// native queue out of it and submits to that queue itself, from the
    /// event loop, outside anything wgpu locks. A queue is externally
    /// synchronised in every one of the three APIs underneath: two threads
    /// submitting to one is undefined, and what it does is not a wrong
    /// pixel. On Mesa's Intel driver it corrupts the submission the driver
    /// is building, the GPU hangs on the bad batch, and the reset takes the
    /// device down for every process on the machine - the editor, the
    /// player, the browser - until the machine is restarted (#70).
    ///
    /// So the decode goes to a worker and the drawing comes back here.
    #[cfg(feature = "gpu")]
    pub fn texture_of(
        &self,
        sources: &concat_export::PreviewSources,
        spec: FrameSpec,
    ) -> Result<wgpu::Texture, String> {
        let gpu = self
            .gpu
            .as_ref()
            .ok_or_else(|| "the monitor has no GPU device".to_owned())?;
        let mut gpu = gpu.lock().map_err(|_| "compositor poisoned".to_owned())?;
        if sources.needs_cpu() {
            // A packaged transition, and nothing else in the way, is drawn
            // whole on the device with no round trip through memory.
            if let Some(texture) = sources.transition_texture(&mut gpu) {
                return Ok(texture);
            }
            // A layer that needs FFmpeg for a package with no shader takes
            // the frame through the CPU; the picture then goes up as one
            // layer of its own.
            let frame = sources.composite(&mut *gpu);
            let mut plan = concat_render::FramePlan::empty(spec.width, spec.height);
            plan.canvas = spec.canvas;
            plan.layers.push(concat_render::PlannedLayer::picture(
                concat_render::detached_clip(),
                Arc::new(frame),
            ));
            plan.output = sources.plan().output;
            return gpu
                .render_texture(&plan)
                .ok_or_else(|| "the GPU device was lost".to_owned());
        }
        gpu.render_texture(sources.plan())
            .ok_or_else(|| "the GPU device was lost".to_owned())
    }

    /// The plan for this clip list at this size and rate: the kept one
    /// when it was built for the same list - the same allocation, or an
    /// equal one - and a fresh one otherwise, kept in its place.
    fn plan_for(
        &self,
        clips: Arc<Vec<ExportClip>>,
        settings: &DocumentSettings,
        spec: FrameSpec,
    ) -> Arc<concat_export::PreviewPlan> {
        let rate = (settings.rate_num, settings.rate_den);
        let waiting = concat_media::trace::clock();
        let mut slot = self
            .plan
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        let waited = waiting.map(|started| started.elapsed());
        let kept = slot.as_ref().is_some_and(|entry| {
            entry.width == spec.width
                && entry.height == spec.height
                && entry.rate == rate
                && entry.color_space == spec.color_space
                && entry.canvas == spec.canvas
                && (Arc::ptr_eq(&entry.clips, &clips) || *entry.clips == *clips)
        });
        let (plan, built) = if kept {
            let plan = Arc::clone(&slot.as_ref().expect("checked").plan);
            (plan, None)
        } else {
            let building = concat_media::trace::clock();
            let plan = Arc::new(concat_export::preview_plan(
                &clips,
                spec.width,
                spec.height,
                rate.0,
                rate.1,
                spec.color_space,
                spec.canvas,
            ));
            let built = building.map(|started| (started.elapsed(), clips.len()));
            *slot = Some(PlanEntry {
                clips,
                width: spec.width,
                height: spec.height,
                rate,
                color_space: spec.color_space,
                canvas: spec.canvas,
                plan: Arc::clone(&plan),
            });
            (plan, built)
        };
        drop(slot);
        // Sampled with the guard released: the line's own cost must not
        // land in the next waiter's plan-mutex.
        if let Some(waited) = waited {
            concat_media::trace::sample("plan-mutex", waited, || "lock".to_owned());
        }
        if let Some((built, count)) = built {
            concat_media::trace::sample("plan-build", built, || format!("clips={count}"));
        }
        plan
    }

    /// Reuse the scheduler instead of spawning per frame. A queued request
    /// is replaced, never appended. No decoding takes place under this lock.
    pub fn schedule_play(&self, clips: Arc<Vec<ExportClip>>, settings: DocumentSettings, spec: FrameSpec, frames: u32, bytes: u64) {
        self.pool.preview_budget(bytes);
        if !spec.moving {
            self.cancel_play();
            return;
        }
        let mut ahead = self.ahead.lock().unwrap_or_else(|e| e.into_inner());
        let id = Arc::downgrade(&clips);
        if !ahead.clips.ptr_eq(&id) || spec.time < ahead.time || spec.time - ahead.time > 0.5 {
            ahead.jobs.invalidate();
            crate::scheduler().cancel_preview();
            if concat_media::perf::enabled(concat_media::perf::EARLY_OPEN) {
                self.early.lock().unwrap_or_else(|e| e.into_inner()).clear();
            }
        }
        ahead.clips = id;
        ahead.time = spec.time;
        if !ahead.jobs.offer((clips, settings, spec, frames)) { return; }
        drop(ahead);
        let monitor = self.clone();
        crate::scheduler().submit(concat_media::Priority::Filmstrip, move || loop {
            let next = monitor.ahead.lock().unwrap_or_else(|e| e.into_inner()).jobs.next();
            let Some((epoch, (clips, settings, spec, frames))) = next else { break };
            let keep = clips.iter().filter(|clip| clip.start <= spec.time + 3.0
                && clip.start + clip.duration >= spec.time - 1.0)
                .map(|clip| PathBuf::from(&clip.path)).collect();
            let plan = monitor.plan_for(clips, &settings, spec);
            let moments = concat_export::preview_moments(&plan, spec.time, frames.clamp(2,6), spec.reading());
            let fps = (settings.rate_num as f64 / settings.rate_den.max(1) as f64).max(1.0);
            let early = concat_media::perf::enabled(concat_media::perf::EARLY_OPEN)
                .then(|| moments.clone());
            {
                let current = monitor.ahead.lock().unwrap_or_else(|e| e.into_inner());
                if current.jobs.epoch != epoch || spec.time + 1.0 / fps < current.time { continue; }
                crate::scheduler().advance(concat_media::Cursor {
                    time: spec.time, direction: concat_media::Direction::Forward, rate: 1.0,
                }, 1.0 / fps, moments);
                if let Some(moments) = early {
                    monitor.open_next_cut(&plan, spec, &moments, PLAY_NEXT_CUT, Some(epoch));
                }
            }
            monitor.pool.retain_window(&keep);
            if concat_media::perf::enabled(concat_media::perf::PLAY_LEAN) {
                let now = concat_export::preview_moments(&plan, spec.time - 1.0 / fps, 7, spec.reading());
                monitor.pool.drop_passed_play(&now, &keep);
                monitor.pool.close_paused(PAUSED_READER);
            }
            monitor.log_memory();
        });
    }

    /// Gets the first moving picture at `time` ready before the sound
    /// starts: the play's own readers opened, its first frames decoded, its
    /// shaders compiled - all of which a play used to do with the clock
    /// already running, losing the frames due meanwhile. Waits up to `limit`
    /// and says whether the picture came; the play starts either way. Knows
    /// what to draw from the paused picture last asked for, and does nothing
    /// before there was one or with the flag off.
    pub fn warm_play(&self, time: f64, frames: u32, bytes: u64, limit: std::time::Duration) -> bool {
        if !concat_media::perf::enabled(concat_media::perf::PLAY_WARM) {
            return false;
        }
        let rest = self.rest.lock().unwrap_or_else(|e| e.into_inner()).clone();
        let Some((clips, settings, spec)) = rest else { return false };
        let spec = FrameSpec { time, moving: true, proxy: true, scrub: false, ..spec };
        let began = Instant::now();
        let ready = loop {
            self.schedule_play(Arc::clone(&clips), settings.clone(), spec, frames, bytes);
            match self.live_sources(Arc::clone(&clips), &settings, spec) {
                Ok(sources) => {
                    sources.rehearse();
                    break sources.pixels().is_ok();
                }
                Err(_) if began.elapsed() < limit => {
                    std::thread::sleep(std::time::Duration::from_millis(4));
                }
                Err(_) => break false,
            }
        };
        perf_line(|| format!("play-warm ready={ready} ms={}", began.elapsed().as_millis()));
        ready
    }

    /// One line on what the preview holds, every [`MEMORY_LINE`] of a play
    /// with the performance log on: which part of the process's memory is
    /// whose.
    fn log_memory(&self) {
        static LAST: Mutex<Option<Instant>> = Mutex::new(None);
        if !concat_media::trace::debug_perf() && !concat_media::perf::logging() {
            return;
        }
        {
            let mut last = LAST.lock().unwrap_or_else(|e| e.into_inner());
            if last.is_some_and(|at| at.elapsed() < MEMORY_LINE) {
                return;
            }
            *last = Some(Instant::now());
        }
        let mb = |bytes: u64| bytes >> 20;
        let held = self.pool.holding();
        let gpu = concat_export::preview_gpu_held().map(|gpu| match gpu {
            Some((pool, Some(device))) => format!("{}/{}", mb(pool), mb(device)),
            Some((pool, None)) => format!("{}/?", mb(pool)),
            None => "-".to_owned(),
        });
        let status = std::fs::read_to_string("/proc/self/status").unwrap_or_default();
        perf_line(|| {
            format!(
                "memory-mb sources={} play={} treated={} readers={} ahead={} gpu1={} gpu2={} {}",
                mb(held.sources as u64),
                mb(held.playing as u64),
                mb(held.treated as u64),
                held.readers,
                crate::scheduler().held_ahead(),
                gpu[0],
                gpu[1],
                resident(&status),
            )
        });
    }

    fn cancel_play(&self) {
        let mut ahead = self.ahead.lock().unwrap_or_else(|e| e.into_inner());
        if !ahead.clips.ptr_eq(&std::sync::Weak::new()) {
            ahead.jobs.invalidate();
            ahead.clips = Default::default();
            crate::scheduler().cancel_preview();
            if concat_media::perf::enabled(concat_media::perf::EARLY_OPEN) {
                self.early.lock().unwrap_or_else(|e| e.into_inner()).clear();
            }
        }
    }

    /// Android play only. Keep raw video while title layers and their
    /// reveal maps are evaluated at the requested presentation instant.
    pub fn live_frame(&self, clips: Arc<Vec<ExportClip>>, settings: &DocumentSettings, spec: FrameSpec) -> Result<Vec<u8>, String> {
        if option_env!("CAPCRAFT_SYNC_PREVIEW") == Some("1")
            || !spec.moving || !spec.proxy || spec.scrub {
            self.live.lock().unwrap_or_else(|e| e.into_inner()).invalidate();
            if !spec.moving && !spec.scrub && concat_media::perf::enabled(concat_media::perf::PLAY_WARM) {
                *self.rest.lock().unwrap_or_else(|e| e.into_inner()) =
                    Some((Arc::clone(&clips), settings.clone(), spec));
                let frame = self.frame(clips, settings, spec);
                // With a picture on screen: the first compositor is made by
                // now, and a play has yet to begin.
                concat_export::warm_second();
                return frame;
            }
            return self.frame(clips, settings, spec);
        }
        self.live_sources(clips, settings, spec)?.pixels()
    }

    /// [`Monitor::live_frame`]'s moving picture, decoded and placed but not
    /// drawn; an error while its video is still on the way.
    fn live_sources(&self, clips: Arc<Vec<ExportClip>>, settings: &DocumentSettings, spec: FrameSpec) -> Result<concat_export::PreviewSources, String> {
        let plan = self.plan_for(clips.clone(), settings, spec);
        let mut live = self.live.lock().unwrap_or_else(|e| e.into_inner());
        let identity = Arc::downgrade(&clips);
        let trace = concat_media::perf::logging();
        let invalidate = if !live.clips.ptr_eq(&identity) { Some("clips") }
            else if live.size != (spec.width, spec.height) { Some("size") }
            else if spec.time < live.last { Some("back") }
            else if spec.time - live.last > 0.75 { Some("jump") } else { None };
        if let Some(reason) = invalidate {
            if trace { log::info!("perf live_invalidate reason={reason}"); }
            live.invalidate();
            live.clips = identity;
            live.size = (spec.width, spec.height);
        }
        live.last = spec.time;
        let mut requests = Requests::new();
        let mut missing = false;
        let mut missing_clip = None;
        let sources = concat_export::preview_with_reader(&self.pool, &plan, spec.time, spec.reading(), |key, req| {
            if req.still { return self.pool.frame(req).map_err(|e| e.to_string()); }
            requests.push((key, req.clone()));
            let frame = live.frames.lock().unwrap_or_else(|e| e.into_inner()).get(&key).cloned();
            missing |= frame.is_none();
            if trace && frame.is_none() && missing_clip.is_none() { missing_clip = Some(key.index()); }
            frame.ok_or_else(|| "waiting for video".to_string())
        });
        live.frames.lock().unwrap_or_else(|e| e.into_inner()).retain(|key, _| requests.iter().any(|(id, _)| id == key));
        live.queue(&self.pool, requests);
        if trace { live.note_waiting(missing_clip); }
        drop(live);
        if missing { return Err("waiting for video".into()); }
        sources
    }

    /// The engine-composited frame at one instant, as raw RGBA bytes:
    /// exactly `width * height * 4` of them.
    pub fn frame(
        &self,
        clips: Arc<Vec<ExportClip>>,
        settings: &DocumentSettings,
        spec: FrameSpec,
    ) -> Result<Vec<u8>, String> {
        let plan = self.plan_for(clips, settings, spec);
        let sources =
            concat_export::preview_sources_of(&self.pool, &plan, spec.time, spec.reading())?;
        sources.pixels()
    }

    /// Decode-ahead for the playback stream: hands the scheduler the next
    /// `frames` instants after `spec.time`, so the following
    /// [`Monitor::frame`] pulls are cache hits instead of decode waits.
    /// Clamped, so a confused caller cannot queue a long decode march. The
    /// proxies are read where [`Monitor::frame`] would read them, so what
    /// is decoded ahead is what will be asked for.
    pub fn prefetch(
        &self,
        clips: Arc<Vec<ExportClip>>,
        settings: &DocumentSettings,
        spec: FrameSpec,
        frames: u32,
    ) {
        let plan = self.plan_for(clips, settings, spec);
        let moments = concat_export::preview_moments(
            &plan,
            spec.time,
            frames.min(concat_media::prefetch::AHEAD),
            spec.reading(),
        );
        let fps = (settings.rate_num as f64 / settings.rate_den.max(1) as f64).max(1.0);
        self.open_next_cut(&plan, spec, &moments, NEXT_CUT, None);
        crate::scheduler().advance(
            concat_media::Cursor {
                time: spec.time,
                direction: concat_media::Direction::Forward,
                rate: if spec.moving { 1.0 } else { 0.0 },
            },
            1.0 / fps,
            moments,
        );
    }

    fn open_next_cut(
        &self,
        plan: &concat_export::PreviewPlan,
        spec: FrameSpec,
        moments: &[concat_media::Moment],
        horizon: f64,
        epoch: Option<u64>,
    ) {
        let mut early = self.early.lock().unwrap_or_else(|e| e.into_inner());
        if !spec.moving {
            early.clear();
            return;
        }
        let fresh = next_cut_requests(plan, spec.time, horizon, spec.reading(), moments, &mut early);
        if fresh.is_empty() { return; }

        let monitor = self.clone();
        crate::scheduler().submit(concat_media::Priority::Filmstrip, move || {
            for request in &fresh {
                if epoch.is_some_and(|epoch| {
                    monitor.ahead.lock().unwrap_or_else(|e| e.into_inner()).jobs.epoch != epoch
                }) {
                    break;
                }
                let _ = monitor.pool.frame(request);
            }
        });
    }

    /// Forgets the kept plan, so the next frame builds it again: for when
    /// something the plan read from the project folder - a stabilized
    /// clip's measured movement - has changed under a clip list that has
    /// not.
    pub fn forget_plan(&self) {
        self.cancel_play();
        self.live.lock().unwrap_or_else(|e| e.into_inner()).invalidate();
        *self
            .plan
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner()) = None;
    }

    /// Forgets every cached frame, reader and plan, for when the project
    /// closes.
    pub fn clear(&self) {
        self.cancel_play();
        self.live.lock().unwrap_or_else(|e| e.into_inner()).invalidate();
        *self.rest.lock().unwrap_or_else(|e| e.into_inner()) = None;
        concat_export::shrink_previews(0.0);
        self.pool.release();
        *self
            .plan
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner()) = None;
        self.early
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner())
            .clear();
    }
}

/// A line of the performance log, whichever switch asked for it.
fn perf_line(line: impl FnOnce() -> String) {
    if concat_media::trace::debug_perf() {
        concat_media::trace::record(&line());
    } else if concat_media::perf::logging() {
        log::info!("perf {}", line());
    }
}

/// The resident memory lines of `/proc/self/status`, in megabytes.
fn resident(status: &str) -> String {
    ["VmRSS", "RssAnon", "RssFile", "RssShmem", "VmSwap"]
        .iter()
        .filter_map(|name| {
            let line = status.lines().find(|line| line.starts_with(name))?;
            let kb: u64 = line.split_whitespace().nth(1)?.parse().ok()?;
            Some(format!("{name}={}", kb >> 10))
        })
        .collect::<Vec<_>>()
        .join(" ")
}

#[test]
fn the_memory_line_reads_the_kernels_kilobytes() {
    let status = "Name:\tcapcraft\nVmRSS:\t 1024000 kB\nRssAnon:\t  2048 kB\nThreads:\t9\n";
    assert_eq!(resident(status), "VmRSS=1000 RssAnon=2");
    assert_eq!(resident(""), "");
}

#[test]
fn only_latest_play_request_survives() {
    let mut jobs = Latest::<usize>::default();
    assert!(jobs.offer(0));
    let (old, _) = jobs.next().unwrap();
    for n in 1..=1000 {
        if n % 10 == 0 { jobs.invalidate(); }
        assert!(!jobs.offer(n));
    }
    assert_eq!(jobs.next(), Some((old + 100, 1000)));
    jobs.invalidate();
    assert_eq!(jobs.next(), None);
    assert!(jobs.offer(1001));
}


#[test]
fn early_open_selects_the_next_cut_once_and_ignores_files_already_near() {
    let clips: Vec<_> = ["first.mp4", "second.mp4", "third.mp4"].into_iter().enumerate()
        .map(|(i, path)| ExportClip {
            path: path.into(),
            ..ExportClip::blank(concat_export::ClipKind::Video, i as f64 * 3.0, 3.0, 0)
        }).collect();
    let plan = concat_export::preview_plan(&clips, 64, 64, 30, 1, ColorSpace::Sdr, [0, 0, 0, 255]);
    let reading = concat_media::Reading::Proxy;
    let select = |time, sent: &mut Vec<PathBuf>| {
        let near = concat_export::preview_moments(&plan, time, 4, reading);
        next_cut_requests(&plan, time, PLAY_NEXT_CUT, reading, &near, sent)
    };
    let mut sent = Vec::new();
    assert!(select(0.2, &mut sent).is_empty());
    let requests = select(1.5, &mut sent);
    assert_eq!(requests.len(), 1);
    assert_eq!(requests[0].path, PathBuf::from("second.mp4"));
    assert!(select(1.5, &mut sent).is_empty());
}


/// The performance flags are the process's: tests that set them take turns.
#[cfg(test)]
static FLAGS_TEST: Mutex<()> = Mutex::new(());

/// What a play did at its first frames, and what it does with the flag on:
/// cold, the first moving picture is not there and the frame is lost; got
/// ready before the sound, the very first ask is answered.
#[test]
fn a_play_got_ready_answers_its_first_frame() {
    use concat_media::FrameSink as _;
    let _turn = FLAGS_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let previous = concat_media::perf::mask();
    let settings = DocumentSettings {
        name: "warm".to_owned(), width: 64, height: 64, rate_num: 30, rate_den: 1, canvas: [0, 0, 0, 255],
    };
    let first_ask = |name: &str, flags: u32| {
        let path = std::env::temp_dir().join(format!("concat-warm-{name}-{}.mp4", std::process::id()));
        let options = concat_media::EncodeOptions::default();
        let mut encoder = concat_media::Encoder::create(&path, 64, 64, concat_core::time::FrameRate::THIRTY, &options)
            .expect("the linked FFmpeg encodes h264");
        for _ in 0..45 {
            encoder.write_frame(&concat_core::frame::Frame::black(64, 64)).expect("writes");
        }
        encoder.finish().expect("finishes");
        let clips = Arc::new(vec![ExportClip {
            path: path.to_string_lossy().into_owned(),
            ..ExportClip::blank(concat_export::ClipKind::Video, 0.0, 1.5, 0)
        }]);
        let still = FrameSpec {
            time: 0.0, width: 64, height: 64, moving: false, proxy: false, scrub: false,
            color_space: ColorSpace::Sdr, canvas: [0, 0, 0, 255],
        };
        concat_media::perf::set(flags);
        let monitor = Monitor::new();
        monitor.live_frame(Arc::clone(&clips), &settings, still).expect("the paused picture");
        let warm = monitor.warm_play(0.0, 4, 96 << 20, std::time::Duration::from_secs(10));
        let playing = FrameSpec { moving: true, proxy: true, time: 0.01, ..still };
        let first = monitor.live_frame(clips, &settings, playing);
        monitor.cancel_play();
        let _ = std::fs::remove_file(path);
        (warm, first.map(|pixels| pixels.len()))
    };
    let cold = first_ask("cold", 0);
    let warm = first_ask("warm", concat_media::perf::PLAY_WARM | concat_media::perf::PLAY_LEAN);
    concat_media::perf::set(previous);
    assert_eq!(cold, (false, Err("waiting for video".to_owned())));
    assert_eq!(warm, (true, Ok(64 * 64 * 4)));
}

/// Nothing was on screen, so there is nothing to get ready: the play is not
/// held up.
#[test]
fn a_play_with_no_paused_picture_is_not_held_up() {
    let _turn = FLAGS_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let previous = concat_media::perf::mask();
    concat_media::perf::set(concat_media::perf::PLAY_WARM);
    let began = Instant::now();
    let ready = Monitor::new().warm_play(0.0, 4, 0, std::time::Duration::from_secs(10));
    concat_media::perf::set(previous);
    assert!(!ready && began.elapsed() < std::time::Duration::from_secs(1));
}

#[test]
fn perf_waiting_reports_three_consecutive_missing_frames_once() {
    let _turn = FLAGS_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let previous = concat_media::perf::mask();
    concat_media::perf::set(concat_media::perf::PERF_LOG);
    let enabled = concat_media::perf::logging();
    let mut waiting = None;
    let events: Vec<_> = [Some(4), Some(4), Some(4), None, None].into_iter()
        .filter_map(|missing| wait_sequence(&mut waiting, missing))
        .map(|(clip, _, frames)| (clip, frames)).collect();
    concat_media::perf::set(previous);
    assert!(enabled);
    assert_eq!(events, [(4, 3)]);
}
