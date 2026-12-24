// SPDX-License-Identifier: AGPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 Jareer Abdullah and Concat contributors

//! Decoding on the platform's own video hardware.
//!
//! Every platform the app ships on has a fixed-function video decoder that
//! turns H.264 and HEVC into pictures at a fraction of what the CPU spends,
//! and libavcodec drives each of them through one door: a device context
//! from `av_hwdevice_ctx_create`, handed to the codec before it opens, and
//! a `get_format` callback that picks the device's pixel format when the
//! codec offers it. The frames then come out of the codec in the device's
//! memory, and `av_hwframe_transfer_data` copies each one back into system
//! memory, where the filtergraph in [`crate::decode`] takes over exactly as
//! it does for a software frame.
//!
//! ## What decides
//!
//! A reader's [`DecodeOptions`](crate::DecodeOptions) carries an
//! [`HwPolicy`]. The default, [`HwPolicy::Preference`], follows one
//! process-wide setting, [`set_hardware_decode`], which the window turns on
//! at start and nothing turns off, so every reader the pool, the preview,
//! the export and the thumbnails open follows it without being told. It
//! asks for the device stream by stream, only where the hardware is faster
//! ([`hardware_wins`]): not for 8-bit H.264, which the CPU decodes at twice
//! the chip's rate or better. A reader can insist on software or on a named
//! device instead, which is what the tests do.
//!
//! The device is the platform's own: VideoToolbox on macOS and iOS, D3D11VA
//! on Windows, MediaCodec on Android. VAAPI on Linux is never chosen by
//! default and only ever by name, because on an Intel i915 it has hung the
//! GPU for every process on the machine until a reboot (issue #70).
//!
//! MediaCodec goes through a different door. It is no hwaccel: FFmpeg
//! reaches it only through its own decoders, `h264_mediacodec` and the
//! rest, opened by name in place of the built-in one, which hand frames
//! back in memory with no copy to make ([`mediacodec_decoder`]). A phone
//! has few decoder sessions to give, so at most a few readers hold one at
//! a time - [`MEDIACODEC_READERS`] until the platform's codec list says
//! its own count through [`set_mediacodec_readers`] - and the rest decode
//! in software.
//!
//! ## What happens when it does not work
//!
//! Everything falls back to software, and nothing a person sees changes but
//! the speed. A codec the device has no decoder for goes straight to
//! software with no message, since that is most codecs and a warning per
//! file would be noise. A device that cannot be created, a codec that will
//! not open with it, or a frame that will not copy back is a real failure,
//! logged once per process, and the reader carries on in software from the
//! frame it was at.
//!
//! ## What this is not, yet
//!
//! The frame is copied back to the CPU. On macOS the decoded picture lives
//! in an IOSurface the GPU could sample directly, and the compositor's wgpu
//! device could take it without the copy; that zero-copy path is the
//! follow-up to this module, and needs the frame to stay a hardware frame
//! all the way to the render.

use std::collections::HashMap;
use std::ptr;
use std::sync::atomic::{AtomicU8, AtomicUsize, Ordering};
use std::sync::{Mutex, Once};
use std::time::Duration;

use ffmpeg_the_third as ffmpeg;
use ffmpeg_the_third::codec::decoder;
use ffmpeg_the_third::format::Pixel;
use ffmpeg_the_third::sys;
use ffmpeg_the_third::util::frame::video::Video;

/// A platform's video decode hardware, as libavcodec names it.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash)]
pub enum HwDevice {
    /// Apple's, on macOS and iOS.
    VideoToolbox,
    /// Direct3D 11 video acceleration, on Windows.
    D3d11va,
    /// Android's.
    MediaCodec,
    /// The Linux video acceleration API. Never the default; see the module
    /// doc and issue #70.
    Vaapi,
}

impl HwDevice {
    /// Every device, in the order a menu would list them.
    pub const ALL: [HwDevice; 4] = [
        HwDevice::VideoToolbox,
        HwDevice::D3d11va,
        HwDevice::MediaCodec,
        HwDevice::Vaapi,
    ];

    /// The device this binary's platform has, or `None` where there is no
    /// device worth choosing unasked: Linux, whose VAAPI is opt-in only.
    pub fn platform_default() -> Option<Self> {
        if cfg!(any(target_os = "macos", target_os = "ios")) {
            Some(HwDevice::VideoToolbox)
        } else if cfg!(target_os = "windows") {
            Some(HwDevice::D3d11va)
        } else if cfg!(target_os = "android") {
            Some(HwDevice::MediaCodec)
        } else {
            None
        }
    }

    /// What the device is called on a label.
    pub fn label(self) -> &'static str {
        match self {
            HwDevice::VideoToolbox => "VideoToolbox",
            HwDevice::D3d11va => "Direct3D 11",
            HwDevice::MediaCodec => "MediaCodec",
            HwDevice::Vaapi => "VAAPI",
        }
    }

    /// What libavcodec calls the device: the name `-hwaccel` takes.
    pub fn name(self) -> &'static str {
        match self {
            HwDevice::VideoToolbox => "videotoolbox",
            HwDevice::D3d11va => "d3d11va",
            HwDevice::MediaCodec => "mediacodec",
            HwDevice::Vaapi => "vaapi",
        }
    }

    /// Whether the linked FFmpeg was built with this device at all. A
    /// device that is not here cannot be created, whatever the platform.
    pub fn linked(self) -> bool {
        crate::ffi::init();
        let wanted = self.av_type();
        let mut kind = sys::AVHWDeviceType::NONE;
        loop {
            // SAFETY: iterating a static table; NONE ends it.
            kind = unsafe { sys::av_hwdevice_iterate_types(kind) };
            if kind == sys::AVHWDeviceType::NONE {
                return false;
            }
            if kind == wanted {
                return true;
            }
        }
    }

    fn av_type(self) -> sys::AVHWDeviceType {
        match self {
            HwDevice::VideoToolbox => sys::AVHWDeviceType::VIDEOTOOLBOX,
            HwDevice::D3d11va => sys::AVHWDeviceType::D3D11VA,
            HwDevice::MediaCodec => sys::AVHWDeviceType::MEDIACODEC,
            HwDevice::Vaapi => sys::AVHWDeviceType::VAAPI,
        }
    }
}

/// How a reader chooses between the hardware and the CPU.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub enum HwPolicy {
    /// Follow the process-wide preference; see [`set_hardware_decode`].
    /// The default, and what every reader the app opens uses.
    #[default]
    Preference,
    /// Software, whatever the preference says.
    Software,
    /// This device, whatever the preference says; software if it fails.
    Device(HwDevice),
}

impl HwPolicy {
    /// The device this policy asks for right now, or `None` for software.
    pub fn device(self) -> Option<HwDevice> {
        match self {
            HwPolicy::Preference => hardware_device(),
            HwPolicy::Software => None,
            HwPolicy::Device(device) => Some(device),
        }
    }

    /// The device this policy asks for a stream of `codec` in `format`:
    /// [`HwPolicy::device`], except that the preference asks only where
    /// the hardware is the faster road; see [`hardware_wins`]. A named
    /// device is asked for whatever the stream.
    pub fn device_for(self, codec: ffmpeg::codec::Id, format: Pixel) -> Option<HwDevice> {
        match self {
            HwPolicy::Preference => {
                hardware_device().filter(|device| hardware_wins(*device, codec, format))
            }
            HwPolicy::Software | HwPolicy::Device(_) => self.device(),
        }
    }
}

/// Whether `device` decodes a stream of `codec` in `format` faster than
/// the CPU does, counting the copy back to memory every hardware frame
/// still pays (see the module's last section).
///
/// Measured on an M5, 4K frames a second, software on every core against
/// VideoToolbox: H.264 114 against 56, 8-bit HEVC 164 against 132, 10-bit
/// HEVC 58 against 117, ProRes 422 78 against 108. H.264 is so cheap in
/// software that the chip, plus the copy, loses by half, and 1080p the same
/// (493 against 144). Everything heavier wins on the hardware, and even at
/// parity the hardware leaves the cores to the rest of the app: 8-bit HEVC
/// took 0.9 of a core on the chip and 6.8 on the CPU. So the chip takes
/// everything but 8-bit H.264; a codec it has no decoder for goes to
/// software regardless, as before.
///
/// A phone's cores are no match for its decoder, and MediaCodec takes
/// everything [`mediacodec_decoder`] has a decoder for.
pub fn hardware_wins(device: HwDevice, codec: ffmpeg::codec::Id, format: Pixel) -> bool {
    if device == HwDevice::MediaCodec {
        return mediacodec_decoder(codec, format).is_some();
    }
    // SAFETY: a descriptor points into libavutil's static table, and every
    // pixel format has at least one component.
    let deep = format
        .descriptor()
        .is_some_and(|descriptor| unsafe { (*descriptor.as_ptr()).comp[0].depth } > 8);
    codec != ffmpeg::codec::Id::H264 || deep
}

/// The libavcodec decoder that drives MediaCodec for a stream of `codec`
/// in `format`, or `None` where the stream stays in software.
///
/// MediaCodec is not a hwaccel the way the desktop devices are: FFmpeg's
/// own H.264 and HEVC decoders know nothing of it, and a device context
/// handed to them changes nothing. It is a set of separate decoders, one
/// per codec, opened by name, which feed the packets to the phone's chip
/// and, with no output surface, hand back each picture in memory as NV12
/// or planar 4:2:0 with the chip's stride and crop already undone -
/// frames the filtergraph takes as it takes a software decoder's.
///
/// Eight-bit 4:2:0 only. Ten-bit HEVC comes back from the chip as P010,
/// which FFmpeg's wrapper has no mapping for (it fails), or squeezed to
/// eight bits by some vendors (which would quietly lose the HDR the deep
/// path keeps); it stays in software until that is settled on a phone.
/// VP8, MPEG-4 Part 2 and MPEG-2 have wrappers too, but are rare on a
/// phone and cheap in software. AV1 goes to the chip, or to the
/// platform's own software decoder where the chip has none: this FFmpeg
/// has no AV1 decoder of its own.
pub fn mediacodec_decoder(codec: ffmpeg::codec::Id, format: Pixel) -> Option<&'static str> {
    use ffmpeg::codec::Id;
    if crate::astra::enabled(crate::astra::P010)
        && codec == Id::HEVC && matches!(format, Pixel::YUV420P10LE | Pixel::P010LE)
    {
        return Some("hevc_mediacodec");
    }
    if !matches!(format, Pixel::YUV420P | Pixel::YUVJ420P) {
        return None;
    }
    match codec {
        Id::H264 => Some("h264_mediacodec"),
        Id::HEVC => Some("hevc_mediacodec"),
        Id::VP9 => Some("vp9_mediacodec"),
        Id::AV1 => Some("av1_mediacodec"),
        _ => None,
    }
}

/// Readers decoding on MediaCodec at once, at most, when the platform has
/// not said better; the rest decode in software.
///
/// A phone has a fixed budget of decoder sessions - a count, and under it
/// a ceiling on pixels a second across all of them, which a mid-range
/// chip spends on two or three 4K streams. Past it, `configure` fails and
/// the reader falls back anyway, but only after the attempt; and every
/// session spent on a reader sitting idle in the pool is one the camera,
/// the export's MediaCodec encoder or another app cannot have. Concat
/// keeps up to eight warm readers plus the filmstrip's and the export's,
/// while what a person watches needs few at once: the clip under the
/// playhead, the next one ready at a cut, and one more for a layer over
/// them or a scrub elsewhere. So three; the fourth reader on decodes on
/// the CPU as before, and a seat comes free when its reader closes or
/// falls back.
///
/// The count is a guess about the least a phone has. The platform's own
/// codec list knows the real one - the S23 Ultra says 16 - and
/// [`set_mediacodec_readers`] passes it on at start, keeping this when
/// the list says nothing usable.
pub const MEDIACODEC_READERS: usize = 3;

/// Readers decoding on MediaCodec at once, at most, whatever the platform
/// reports; see [`set_mediacodec_readers`]. A codec that answers with a
/// number for everything (`Int.MAX_VALUE`, as the emulator's does) gets no
/// more than a phone's share of sessions.
pub const MEDIACODEC_AT_MOST: usize = 6;

/// Sources smaller than this, in pixels, are decoded in software even on
/// a phone: the CPU decodes them in no time, and on the chip they took the
/// seats from the picture the editor plays. Measured on the source, not on
/// the picture asked of it: a scrub copy of a 4K file is a 4K decode. About
/// 640 by 360.
pub const MEDIACODEC_SMALLEST: u64 = 640 * 360;

/// A bounded count of readers holding something scarce.
pub(crate) struct Seats {
    taken: AtomicUsize,
    /// The most taken at once since this process started: the profile's
    /// ceiling turned into evidence of what it was actually spent on.
    peak: AtomicUsize,
    limit: AtomicUsize,
    ceiling: AtomicUsize,
}

impl Seats {
    pub(crate) const fn new(limit: usize) -> Self {
        Self {
            taken: AtomicUsize::new(0),
            peak: AtomicUsize::new(0),
            limit: AtomicUsize::new(limit),
            ceiling: AtomicUsize::new(limit),
        }
    }

    /// The bound, as it stands now.
    pub(crate) fn limit(&self) -> usize {
        self.limit.load(Ordering::Acquire)
    }

    /// Restarts the bound. Called once at start, before the first reader
    /// takes a seat: readers already holding one keep it, and the next
    /// `take` answers to the new count.
    pub(crate) fn set_limit(&self, limit: usize) {
        self.ceiling.store(limit, Ordering::Release);
        self.limit.store(limit, Ordering::Release);
    }

    /// A seat, or `None` when all of them are taken. The seat is given
    /// back when it drops.
    ///
    /// The reservation is one atomic step, and the seat is a guard: an
    /// open that fails after taking it, or a decoder that falls back to
    /// software after its first frame, gives it back on the way out, so a
    /// real refusal reduces the count instead of leaking it.
    pub(crate) fn take(&'static self) -> Option<Seat> {
        let limit = self.limit();
        self.taken
            .fetch_update(Ordering::AcqRel, Ordering::Acquire, |taken| {
                (taken < limit).then_some(taken + 1)
            })
            .ok()
            .map(|taken| {
                self.peak.fetch_max(taken + 1, Ordering::AcqRel);
                Seat { seats: self, mime: None }
            })
    }

    /// How many seats are taken right now.
    #[cfg(test)]
    pub(crate) fn taken(&self) -> usize {
        self.taken.load(Ordering::Acquire)
    }

    /// The most seats taken at once since the process started: what each
    /// profile's ceiling was actually spent on. For the record.
    #[cfg(test)]
    pub(crate) fn peak(&self) -> usize {
        self.peak.load(Ordering::Acquire)
    }

    /// How many seats are taken right now, and the bound: for the
    /// performance log, which says which reader got which seat.
    pub(crate) fn usage(&self) -> (usize, usize) {
        (self.taken.load(Ordering::Acquire), self.limit())
    }
}

/// One taken seat; see [`Seats`].
pub(crate) struct Seat {
    seats: &'static Seats,
    mime: Option<&'static Seats>,
}

impl Seat {
    fn with_mime(mut self, pool: &'static Seats) -> Option<Self> {
        let token = pool.take()?;
        self.mime = Some(token.seats);
        std::mem::forget(token);
        Some(self)
    }

    pub(crate) fn refused(&self) {
        if let Some(pool) = self.mime {
            let limit = pool.taken.load(Ordering::Acquire).saturating_sub(1).max(1);
            let old = pool.limit.fetch_min(limit, Ordering::AcqRel);
            if old > limit && (crate::perf::enabled(crate::perf::SEAT_RECOVER) || crate::perf::logging()) {
                note_mime_limit(pool, old, limit);
            }
        }
    }

    pub(crate) fn opened(&self) {
        if !crate::perf::enabled(crate::perf::SEAT_RECOVER) {
            return;
        }
        if let Some(pool) = self.mime
            && let Ok(old) = pool.limit.fetch_update(Ordering::AcqRel, Ordering::Acquire, |limit| {
                (limit < pool.ceiling.load(Ordering::Acquire)).then(|| limit + 1)
            })
        {
            note_mime_limit(pool, old, old + 1);
        }
    }
}

fn note_mime_limit(pool: &Seats, old: usize, new: usize) {
    if let Some(mime) = MIME_SEATS.iter().position(|slot| std::ptr::eq(slot, pool)) {
        if crate::perf::logging() {
            log::info!("perf seats mime={mime} limit={new} taken={}", pool.taken.load(Ordering::Acquire));
        } else {
            log::info!("MediaCodec mime={mime} seats {old} -> {new}");
        }
    }
}

impl Drop for Seat {
    fn drop(&mut self) {
        if let Some(pool) = self.mime { pool.taken.fetch_sub(1, Ordering::AcqRel); }
        self.seats.taken.fetch_sub(1, Ordering::AcqRel);
    }
}

impl Seat {
    /// How many seats are taken right now, this one included, and the
    /// bound in force: for the performance log.
    pub(crate) fn usage(&self) -> (usize, usize) {
        self.seats.usage()
    }
}

impl std::fmt::Debug for Seat {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.write_str("Seat")
    }
}

/// The readers on MediaCodec; see [`MEDIACODEC_READERS`].
static MEDIACODEC_SEATS: Seats = Seats::new(MEDIACODEC_READERS);

/// The largest picture the chip's decoder for each MediaCodec wrapper is
/// said to take, as the phone's codec list reports it: H.264, HEVC, AV1 and
/// VP9, in that order, and `(0, 0)` where the list said nothing.
///
/// FFmpeg's wrappers are opened by type (`createDecoderByType`), so the
/// platform picks the decoder it lists first; the limits here are the widest
/// any hardware decoder for that kind reports, which keeps the engine from
/// skipping the chip when one capable decoder exists. The rectangle is an
/// upper bound, not a guarantee - Android also refuses some shapes inside it,
/// and that refusal is still handled by the caller's software fallback.
static MEDIACODEC_LIMITS: Mutex<[(u32, u32); 4]> = Mutex::new([(0, 0); 4]);

/// Where `codec` sits in [`MEDIACODEC_LIMITS`], or `None` for a codec no
/// MediaCodec wrapper here decodes.
fn limit_index(codec: ffmpeg::codec::Id) -> Option<usize> {
    use ffmpeg::codec::Id;
    match codec {
        Id::H264 => Some(0),
        Id::HEVC => Some(1),
        Id::AV1 => Some(2),
        Id::VP9 => Some(3),
        _ => None,
    }
}

/// Sets the largest picture each wrapper's chip decoder is said to take, in
/// the order H.264, HEVC, AV1, VP9; `(0, 0)` where the platform's list said
/// nothing. Called once at start, before the first reader opens. See
/// [`mediacodec_takes`].
pub fn set_mediacodec_limits(limits: [(u32, u32); 4]) {
    let mut held = MEDIACODEC_LIMITS
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    *held = limits;
    log::info!(
        "MediaCodec limits: h264 {}x{}, hevc {}x{}, av1 {}x{}, vp9 {}x{}",
        limits[0].0,
        limits[0].1,
        limits[1].0,
        limits[1].1,
        limits[2].0,
        limits[2].1,
        limits[3].0,
        limits[3].1
    );
}

/// Whether the chip's decoder for `codec` is said to take a picture of
/// `width` by `height`. Unknown limits - the list said nothing, the codec is
/// not one MediaCodec wraps, or the size is not known yet - answer yes: the
/// chip is tried as it always was, and a refusal is handled by the caller.
///
/// Sizes compare by their longer side, since a portrait file is the same
/// decoder as its landscape one.
pub fn mediacodec_takes(codec: ffmpeg::codec::Id, width: u32, height: u32) -> bool {
    let Some(index) = limit_index(codec) else {
        return true;
    };
    let limits = *MEDIACODEC_LIMITS
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    takes_within(limits[index], width, height)
}

/// [`mediacodec_takes`]'s comparison, on limits handed in: the pure half,
/// so a test needs no process-wide state.
fn takes_within(limit: (u32, u32), width: u32, height: u32) -> bool {
    let (limit_width, limit_height) = limit;
    if limit_width == 0 || limit_height == 0 || width == 0 || height == 0 {
        return true;
    }
    let long = width.max(height);
    let short = width.min(height);
    let limit_long = limit_width.max(limit_height);
    let limit_short = limit_width.min(limit_height);
    // A vendor that reports nonsense - a decoder "up to" a thumbnail -
    // answers as if it had said nothing: the chip is tried, as before.
    // A 720p report is the smallest that is believed.
    if limit_long < 1280 || limit_short < 720 {
        return true;
    }
    long <= limit_long && short <= limit_short
}

/// The readers the platform's report turns into: nothing usable reported -
/// a refused or failed query, a codec without a count - keeps the default
/// [`MEDIACODEC_READERS`]; anything else is at most [`MEDIACODEC_AT_MOST`].
fn readers_for(reported: usize) -> usize {
    match reported {
        0 => MEDIACODEC_READERS,
        count => count.min(MEDIACODEC_AT_MOST),
    }
}

/// Sets how many readers may decode on MediaCodec at once, from what the
/// phone's codec list says its chip holds ([`MEDIACODEC_AT_MOST`] at most;
/// [`MEDIACODEC_READERS`] when the list says nothing usable). Called once
/// at start, before the first reader opens.
pub fn set_mediacodec_readers(reported: usize) {
    let used = readers_for(reported);
    MEDIACODEC_SEATS.set_limit(used);
    log::info!("MediaCodec seats: {reported} reported, {used} used");
}

/// The readers allowed to decode on MediaCodec at once right now; see
/// [`MEDIACODEC_READERS`]. What the app's startup line reports after the
/// phone's codec list was applied.
pub fn mediacodec_readers() -> usize {
    MEDIACODEC_SEATS.limit()
}

/// A seat on MediaCodec for a reader about to open one of its decoders,
/// or `None` when the limit already has one - said once a process, since
/// a busy timeline says it all the time.
static MIME_SEATS: [Seats; 4] = [const { Seats::new(MEDIACODEC_AT_MOST) }; 4];

/// Hardware instance ceilings in AVC, HEVC, AV1 and VP9 order, set at startup.
pub fn set_mime_readers(counts: [usize; 4]) {
    for (pool, count) in MIME_SEATS.iter().zip(counts) {
        pool.set_limit(count.clamp(1, MEDIACODEC_AT_MOST));
    }
}

pub(crate) fn mediacodec_seat(codec: ffmpeg::codec::Id) -> Option<Seat> {
    let seat = MEDIACODEC_SEATS.take();
    if seat.is_none() {
        static ONCE: Once = Once::new();
        ONCE.call_once(|| {
            log::info!(
                "{} readers already decode on MediaCodec; more decode in software",
                MEDIACODEC_SEATS.limit()
            );
        });
    }
    seat?.with_mime(&MIME_SEATS[limit_index(codec)?])
}

/// How long a MediaCodec decoder has to give its first picture the first
/// time it is tried. A phone's chip gives it in tens of milliseconds and
/// the platform's software decoders in a few hundred; the wait is only
/// ever spent in full on a decoder that is never going to answer.
pub const MEDIACODEC_FIRST_PICTURE: Duration = Duration::from_secs(2);

/// What each MediaCodec decoder did the first time this process tried
/// it: gave a picture, or did not.
///
/// The first try matters because a platform decoder that wedges does not
/// fail, it hangs: FFmpeg's wrapper waits for an input or an output
/// buffer that never comes, in a loop inside `avcodec_send_packet` that
/// nothing outside it can break. The emulator's own goldfish H.264
/// decoder does exactly that with no host GPU, and a reader that met it
/// froze the preview for good. So each decoder is tried once, off to the
/// side with a deadline (see [`MEDIACODEC_FIRST_PICTURE`]), before any
/// reader trusts it.
pub(crate) struct Verdicts {
    said: Mutex<Vec<(&'static str, bool)>>,
}

impl Verdicts {
    pub(crate) const fn new() -> Self {
        Self {
            said: Mutex::new(Vec::new()),
        }
    }

    /// Whether `name` works: what it did when first tried, or, the first
    /// time, what `try_it` finds - once, with every other reader asking
    /// meanwhile waiting for the answer rather than trying it again.
    pub(crate) fn works(&self, name: &'static str, try_it: impl FnOnce() -> bool) -> bool {
        let mut said = self
            .said
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        if let Some(&(_, works)) = said.iter().find(|(said, _)| *said == name) {
            return works;
        }
        let works = try_it();
        said.push((name, works));
        works
    }

    /// Records what a try found after its deadline had passed: a decoder
    /// that was only slow the first time - a phone just woken, a codec
    /// service starting cold - is trusted from here on. Waits for the
    /// first verdict to be written, so the late one is the one that stays.
    pub(crate) fn amend(&self, name: &'static str, works: bool) {
        let mut said = self
            .said
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        match said.iter_mut().find(|(said, _)| *said == name) {
            Some(verdict) => verdict.1 = works,
            None => said.push((name, works)),
        }
    }
}

/// Every MediaCodec decoder's first try; see [`Verdicts`].
static MEDIACODEC_VERDICTS: Verdicts = Verdicts::new();

pub(crate) fn mediacodec_known(name: &str) -> bool {
    MEDIACODEC_VERDICTS.said.try_lock().is_ok_and(|said| said.iter().any(|(codec, _)| *codec == name))
}

/// Whether MediaCodec's `name` can be trusted with a reader: what it did
/// the first time `try_it` tried it in this process. A decoder that did
/// not give a picture in time is said once and not tried again, unless
/// that first try answers late; see [`mediacodec_answered`].
pub(crate) fn mediacodec_works(name: &'static str, try_it: impl FnOnce() -> bool) -> bool {
    MEDIACODEC_VERDICTS.works(name, || {
        let works = try_it();
        if !works {
            log::warn!(
                "MediaCodec's {name} gave no picture within {:?}; that codec decodes in software",
                MEDIACODEC_FIRST_PICTURE
            );
        }
        works
    })
}

/// What a first try of `name` found once it finished, deadline or not;
/// see [`Verdicts::amend`].
pub(crate) fn mediacodec_answered(name: &'static str, works: bool) {
    MEDIACODEC_VERDICTS.amend(name, works);
}

/// Writes down, once per decoder, that a reader really is decoding on the
/// platform's decoder through `name`: the chip is said to be in use only
/// once a codec has opened on it.
pub(crate) fn note_wrapped(device: HwDevice, name: &'static str) {
    static SAID: Mutex<Vec<&'static str>> = Mutex::new(Vec::new());
    let mut said = SAID.lock().unwrap_or_else(|poisoned| poisoned.into_inner());
    if !said.contains(&name) {
        said.push(name);
        log::info!("video decode on {} through {name}", device.label());
    }
}

/// The process-wide preference: `0` for software, else one past the
/// device's index in [`HwDevice::ALL`]. An atomic rather than a lock
/// because every `Decoder::open` reads it.
static PREFERENCE: AtomicU8 = AtomicU8::new(0);

/// Turns hardware decode on or off for every reader opened from now on
/// that follows the preference, which is all of them unless they say
/// otherwise. On means the platform's own device, so on Linux it means
/// nothing until [`set_hardware_device`] names one. Readers already open
/// keep whatever they opened with.
pub fn set_hardware_decode(on: bool) {
    set_hardware_device(if on {
        HwDevice::platform_default()
    } else {
        None
    });
}

/// Whether the preference is currently for a device.
pub fn hardware_decode() -> bool {
    hardware_device().is_some()
}

/// Names the device readers that follow the preference should use, or
/// `None` for software. The way to opt into VAAPI.
pub fn set_hardware_device(device: Option<HwDevice>) {
    let code = device.map_or(0, |device| {
        HwDevice::ALL
            .iter()
            .position(|candidate| *candidate == device)
            .map_or(0, |index| index as u8 + 1)
    });
    PREFERENCE.store(code, Ordering::Relaxed);
}

/// The device the preference names, or `None` for software.
pub fn hardware_device() -> Option<HwDevice> {
    match PREFERENCE.load(Ordering::Relaxed) {
        0 => None,
        code => HwDevice::ALL.get(usize::from(code) - 1).copied(),
    }
}

/// One created device context: a reference to libavutil's
/// `AVHWDeviceContext`, shared by every reader on the device.
pub(crate) struct Device {
    kind: HwDevice,
    context: *mut sys::AVBufferRef,
}

// SAFETY: an AVBufferRef's count is atomic and the device context behind
// it is immutable once created; libavcodec itself shares one device across
// its decoding threads. The reference is only ever cloned or dropped here
// and read by the codec.
unsafe impl Send for Device {}
unsafe impl Sync for Device {}

impl Device {
    fn create(kind: HwDevice) -> Result<Self, ffmpeg::Error> {
        let mut context: *mut sys::AVBufferRef = ptr::null_mut();
        // SAFETY: the out-pointer is a valid local; a null device name and
        // no options ask for the platform's default device, which is the
        // only one a laptop has.
        let ret = unsafe {
            sys::av_hwdevice_ctx_create(
                &mut context,
                kind.av_type(),
                ptr::null(),
                ptr::null_mut(),
                0,
            )
        };
        if ret < 0 || context.is_null() {
            return Err(ffmpeg::Error::from(ret));
        }
        Ok(Self { kind, context })
    }

    /// Which device this is.
    pub(crate) fn kind(&self) -> HwDevice {
        self.kind
    }

    /// The pixel format `codec` decodes to on this device, if it can
    /// decode on it at all.
    fn pixel_format(&self, codec: &ffmpeg::Codec) -> Option<Pixel> {
        hardware_format(codec.as_ptr(), self.kind.av_type()).map(Pixel::from)
    }

    /// Hands the codec context this device, before it opens. Returns the
    /// device's pixel format when the codec can decode on it, and `None`,
    /// having touched nothing, when it cannot: that codec is a software
    /// one whatever the preference.
    pub(crate) fn attach(&self, context: &mut ffmpeg::codec::Context) -> Option<Pixel> {
        let codec = decoder::find(context.id())?;
        let format = self.pixel_format(&codec)?;
        // SAFETY: the context is not opened yet. The codec takes its own
        // reference to the device and releases it when it closes.
        unsafe {
            let raw = context.as_mut_ptr();
            (*raw).hw_device_ctx = sys::av_buffer_ref(self.context);
            if (*raw).hw_device_ctx.is_null() {
                return None;
            }
            (*raw).get_format = Some(pick_format);
        }
        Some(format)
    }
}

impl Clone for Device {
    fn clone(&self) -> Self {
        // SAFETY: a new reference to a live buffer; null only when out of
        // memory, which is not a case this process survives anyway.
        let context = unsafe { sys::av_buffer_ref(self.context) };
        assert!(!context.is_null(), "out of memory cloning a device context");
        Self {
            kind: self.kind,
            context,
        }
    }
}

impl Drop for Device {
    fn drop(&mut self) {
        // SAFETY: our own reference, released once.
        unsafe { sys::av_buffer_unref(&mut self.context) };
    }
}

/// The devices created so far, one per kind, and the kinds that could not
/// be: a device that failed once is not tried again, and not logged again.
static DEVICES: Mutex<Option<HashMap<HwDevice, Option<Device>>>> = Mutex::new(None);

/// The process's device of this kind, created on first use, or `None`
/// when the platform has none to give.
pub(crate) fn device(kind: HwDevice) -> Option<Device> {
    crate::ffi::init();
    let mut guard = DEVICES
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    let devices = guard.get_or_insert_with(HashMap::new);
    devices
        .entry(kind)
        .or_insert_with(|| match Device::create(kind) {
            Ok(device) => {
                log::info!("video decode on {}", kind.label());
                Some(device)
            }
            Err(error) => {
                log::warn!(
                    "{} is not available, decoding in software: {error}",
                    kind.label()
                );
                None
            }
        })
        .clone()
}

/// The pixel format `codec` decodes to on a device of type `kind`, from
/// its table of hardware configurations, or `None` when the table has no
/// entry for the device.
fn hardware_format(
    codec: *const sys::AVCodec,
    kind: sys::AVHWDeviceType,
) -> Option<sys::AVPixelFormat> {
    if codec.is_null() {
        return None;
    }
    let mut index = 0;
    loop {
        // SAFETY: the codec is a static libavcodec table entry, and the
        // config table is walked by index until a null ends it.
        let config = unsafe { sys::avcodec_get_hw_config(codec, index) };
        if config.is_null() {
            return None;
        }
        // SAFETY: non-null, and static like the codec.
        let config = unsafe { &*config };
        if config.device_type == kind
            && config.methods & sys::AV_CODEC_HW_CONFIG_METHOD_HW_DEVICE_CTX.0 as libc::c_int != 0
        {
            return Some(config.pix_fmt);
        }
        index += 1;
    }
}

/// The codec's `get_format`: the device's pixel format when the codec
/// offers it, else what libavcodec would have picked on its own. The
/// codec calls this again, without the device's format, when setting the
/// device up for the stream failed, and that second call is how a stream
/// the hardware refuses ends up decoding in software with no help from us.
unsafe extern "C" fn pick_format(
    context: *mut sys::AVCodecContext,
    formats: *const sys::AVPixelFormat,
) -> sys::AVPixelFormat {
    // SAFETY: libavcodec hands a live context and a NONE-terminated list.
    unsafe {
        let device = (*context).hw_device_ctx;
        let wanted = if device.is_null() {
            None
        } else {
            let kind = (*((*device).data as *const sys::AVHWDeviceContext)).type_;
            hardware_format((*context).codec, kind)
        };
        if let Some(wanted) = wanted {
            let mut cursor = formats;
            while *cursor != sys::AVPixelFormat::NONE {
                if *cursor == wanted {
                    return wanted;
                }
                cursor = cursor.add(1);
            }
        }
        sys::avcodec_default_get_format(context, formats)
    }
}

/// Copies a frame out of the device's memory into a fresh software frame,
/// in whatever format the device hands back (NV12, for the most part), with
/// its timestamp and colour tags intact.
pub(crate) fn download(frame: &Video) -> Result<Video, ffmpeg::Error> {
    let mut copy = Video::empty();
    // SAFETY: both frames are live; the destination is empty, so the
    // transfer allocates it in the device's first software format.
    unsafe {
        let ret = sys::av_hwframe_transfer_data(copy.as_mut_ptr(), frame.as_ptr(), 0);
        if ret < 0 {
            return Err(ffmpeg::Error::from(ret));
        }
        let ret = sys::av_frame_copy_props(copy.as_mut_ptr(), frame.as_ptr());
        if ret < 0 {
            return Err(ffmpeg::Error::from(ret));
        }
    }
    Ok(copy)
}

/// Writes down, once per process, that a reader gave up on the hardware
/// and why. Once, because the reason is the same for every file after the
/// first and the log is a person's, not a profiler's.
pub(crate) fn note_fallback(device: HwDevice, stage: &str, detail: &str) {
    static ONCE: Once = Once::new();
    ONCE.call_once(|| {
        log::warn!(
            "{} could not {stage}; decoding in software from here on: {detail}",
            device.label()
        );
    });
}

/// The name libavutil gives a device type.
#[cfg(test)]
fn type_name(kind: HwDevice) -> String {
    // SAFETY: a pointer to a static string, or null for an unknown type.
    let raw = unsafe { sys::av_hwdevice_get_type_name(kind.av_type()) };
    if raw.is_null() {
        return kind.name().to_owned();
    }
    // SAFETY: checked non-null; a NUL-terminated static string.
    unsafe { std::ffi::CStr::from_ptr(raw) }
        .to_string_lossy()
        .into_owned()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn mime_refusal_returns_both_reservations() {
        static GLOBAL: Seats = Seats::new(4);
        static HEVC: Seats = Seats::new(2);
        let reserve = || GLOBAL.take()?.with_mime(&HEVC);
        let a = reserve().unwrap();
        let b = reserve().unwrap();
        assert!(reserve().is_none());
        b.refused();
        drop(b);
        assert!(reserve().is_none());
        drop(a);
        assert_eq!(GLOBAL.taken.load(Ordering::Acquire), 0);
        assert_eq!(HEVC.taken.load(Ordering::Acquire), 0);
        assert!(reserve().is_some());
    }

    /// The CPU keeps 8-bit H.264, which it decodes faster than the chip
    /// can hand frames back; everything heavier goes to the chip, and a
    /// phone sends it everything.
    #[test]
    fn the_hardware_takes_what_it_decodes_faster() {
        use ffmpeg::codec::Id;
        let vt = HwDevice::VideoToolbox;
        assert!(!hardware_wins(vt, Id::H264, Pixel::YUV420P));
        assert!(!hardware_wins(HwDevice::D3d11va, Id::H264, Pixel::YUV420P));
        assert!(hardware_wins(vt, Id::H264, Pixel::YUV420P10LE));
        assert!(hardware_wins(vt, Id::HEVC, Pixel::YUV420P));
        assert!(hardware_wins(vt, Id::HEVC, Pixel::YUV420P10LE));
        assert!(hardware_wins(vt, Id::PRORES, Pixel::YUV422P10LE));
        let phone = HwDevice::MediaCodec;
        assert!(hardware_wins(phone, Id::H264, Pixel::YUV420P));
        assert!(hardware_wins(phone, Id::HEVC, Pixel::YUVJ420P));
        assert!(hardware_wins(phone, Id::AV1, Pixel::YUV420P));
        // Ten bits and 4:2:2 stay on the CPU, and so do codecs it has no
        // decoder for here.
        assert!(!hardware_wins(phone, Id::HEVC, Pixel::YUV420P10LE));
        assert!(!hardware_wins(phone, Id::H264, Pixel::YUV422P));
        assert!(!hardware_wins(phone, Id::PRORES, Pixel::YUV422P10LE));
        assert!(!hardware_wins(phone, Id::MPEG4, Pixel::YUV420P));
    }

    /// MediaCodec's decoders are opened by name, never found by codec id:
    /// the built-in H.264 decoder has no MediaCodec entry at all, which is
    /// how every phone decoded on its CPU while the log said otherwise.
    #[test]
    fn mediacodec_eligibility_and_decoder_selection() {
        use ffmpeg::codec::Id;
        for (codec, format, expected) in [
            (Id::H264, Pixel::YUV420P, Some("h264_mediacodec")),
            (Id::HEVC, Pixel::YUV420P, Some("hevc_mediacodec")),
            (Id::HEVC, Pixel::YUV420P10LE, None),
            (Id::VP9, Pixel::YUV420P, Some("vp9_mediacodec")),
            (Id::AV1, Pixel::YUV420P, Some("av1_mediacodec")),
        ] {
            assert_eq!(mediacodec_decoder(codec, format), expected, "{codec:?}/{format:?}");
            assert_eq!(hardware_wins(HwDevice::MediaCodec, codec, format), expected.is_some());
        }
        // astra_main10_is_opt_in covers the scoped P010 exception for HEVC.
        // Decoder::open also requires full decoding (not keyframes-only),
        // source area >= MEDIACODEC_SMALLEST (640x360), dimensions within
        // the chip's per-codec limit (including 4K), and a free seat.
        crate::ffi::init();
        let h264 = decoder::find(Id::H264).expect("an H.264 decoder");
        assert_eq!(
            hardware_format(h264.as_ptr(), sys::AVHWDeviceType::MEDIACODEC),
            None,
            "the built-in decoder has grown a MediaCodec hwaccel; revisit"
        );
    }

    #[test]
    fn a_mime_limit_recovers_after_success_only_with_the_flag() {
        static GLOBAL: Seats = Seats::new(8);
        static HEVC: Seats = Seats::new(4);
        let _guard = crate::perf::TEST_MASK.lock().unwrap();
        let reserve = || GLOBAL.take().unwrap().with_mime(&HEVC).unwrap();

        for taken in (2..=4).rev() {
            let readers: Vec<_> = (0..taken).map(|_| reserve()).collect();
            readers.last().unwrap().refused();
        }
        assert_eq!(HEVC.limit(), 1);
        reserve().opened();
        assert_eq!(HEVC.limit(), 1);

        crate::perf::set(crate::perf::SEAT_RECOVER);
        let recovery = [(); 4].map(|()| {
            reserve().opened();
            HEVC.limit()
        });
        crate::perf::set(0);
        assert_eq!(recovery, [2, 3, 4, 4]);
        assert_eq!(GLOBAL.limit(), 8);
    }

    #[test]
    fn seats_run_out_and_come_back() {
        static SEATS: Seats = Seats::new(2);
        let first = SEATS.take().expect("a seat");
        let second = SEATS.take().expect("a second seat");
        assert!(SEATS.take().is_none(), "two is the limit");
        assert_eq!(SEATS.taken(), 2);
        drop(first);
        assert_eq!(SEATS.taken(), 1);
        let third = SEATS.take().expect("the freed seat");
        assert!(SEATS.take().is_none());
        drop((second, third));
        assert_eq!(SEATS.taken(), 0);
    }

    /// Whatever the platform's codec list reports becomes the count of
    /// MediaCodec seats: nothing usable - a refused or failed query - keeps
    /// the built-in default, and a count is capped, however huge the chip
    /// says it is.
    #[test]
    fn the_reported_instances_become_the_seat_limit() {
        assert_eq!(readers_for(0), MEDIACODEC_READERS);
        assert_eq!(readers_for(1), 1);
        assert_eq!(readers_for(3), 3);
        assert_eq!(readers_for(MEDIACODEC_AT_MOST), MEDIACODEC_AT_MOST);
        assert_eq!(readers_for(MEDIACODEC_AT_MOST + 1), MEDIACODEC_AT_MOST);
        assert_eq!(readers_for(16), MEDIACODEC_AT_MOST);
        assert_eq!(readers_for(usize::MAX), MEDIACODEC_AT_MOST);
    }

    /// A chip decoder's reported size keeps a source too large for it off
    /// the chip, where it would spend one of the few seats and then fail
    /// anyway; a portrait file is the same decoder as its landscape one, and
    /// limits the list never gave leave the chip to be tried as before.
    #[test]
    fn a_picture_past_the_chip_is_skipped() {
        // A 1080p decoder: 4K stays in software, 1080p does not.
        assert!(!takes_within((1920, 1088), 3840, 2160));
        assert!(takes_within((1920, 1088), 1920, 1080));
        // A 4K decoder takes 4K either way round; a portrait 4K file is
        // 2160 by 3840 coded, and is still one picture of the same chip.
        assert!(takes_within((4096, 2176), 3840, 2160));
        assert!(takes_within((4096, 2176), 2160, 3840));
        // The shorter side is the rectangle's other bound, not just the
        // longer one: a 4096-wide decoder that stops at 1088 high cannot
        // take a 3840 by 2160 picture.
        assert!(!takes_within((4096, 1088), 3840, 2160));
        // Nothing known: try the chip, as the engine always did.
        assert!(takes_within((0, 0), 3840, 2160));
        assert!(takes_within((4096, 2176), 0, 0));
        // A report too small to be a video decoder is not trusted either:
        // the chip is tried and its own answer is the one that counts.
        assert!(takes_within((320, 240), 3840, 2160));
        // A 720p decoder is credible, and a 1080p source is past it.
        assert!(!takes_within((1280, 720), 1920, 1080));
    }

    /// Every wrapper has its own limit, and a codec no wrapper decodes has
    /// none to answer to.
    #[test]
    fn the_limits_are_per_wrapper() {
        use ffmpeg::codec::Id;
        assert_eq!(limit_index(Id::H264), Some(0));
        assert_eq!(limit_index(Id::HEVC), Some(1));
        assert_eq!(limit_index(Id::AV1), Some(2));
        assert_eq!(limit_index(Id::VP9), Some(3));
        assert_eq!(limit_index(Id::VP8), None);
        assert_eq!(limit_index(Id::MPEG4), None);
    }

    /// The limit moves once at start and the seats answer to it: the
    /// count taken climbs to the new bound and no further, and a bound
    /// moved under taken seats lets them go before new ones are given.
    #[test]
    fn seats_answer_to_a_limit_set_at_start() {
        static SEATS: Seats = Seats::new(3);
        assert_eq!(SEATS.limit(), 3);
        SEATS.set_limit(MEDIACODEC_AT_MOST);
        assert_eq!(SEATS.limit(), MEDIACODEC_AT_MOST);
        let seats: Vec<_> = (0..MEDIACODEC_AT_MOST)
            .map(|_| SEATS.take())
            .collect();
        assert!(
            seats.iter().all(Option::is_some),
            "the report raised the bound"
        );
        assert!(SEATS.take().is_none(), "no further than the bound");
        drop(seats);
        SEATS.set_limit(1);
        let one = SEATS.take().expect("the seat the lower bound allows");
        assert!(SEATS.take().is_none(), "the lower bound holds");
        drop(one);
        assert!(SEATS.take().is_some(), "a freed seat again");
    }

    /// A decoder is tried once; its verdict stands, good or bad, and the
    /// readers asking at the same time wait for it rather than each
    /// trying it again.
    #[test]
    fn a_decoder_is_tried_once_and_the_verdict_stands() {
        static VERDICTS: Verdicts = Verdicts::new();
        let tries = AtomicUsize::new(0);
        let try_it = |answer: bool| {
            let tries = &tries;
            move || {
                tries.fetch_add(1, Ordering::SeqCst);
                std::thread::sleep(Duration::from_millis(20));
                answer
            }
        };
        std::thread::scope(|scope| {
            for _ in 0..4 {
                scope.spawn(|| assert!(!VERDICTS.works("wedged", try_it(false))));
            }
        });
        assert_eq!(tries.load(Ordering::SeqCst), 1);
        assert!(VERDICTS.works("fine", try_it(true)));
        assert!(
            VERDICTS.works("fine", try_it(false)),
            "the first verdict stands"
        );
        assert!(!VERDICTS.works("wedged", try_it(true)));
        assert_eq!(tries.load(Ordering::SeqCst), 2);

        // A try that answers after its deadline is believed from then on.
        VERDICTS.amend("wedged", true);
        assert!(VERDICTS.works("wedged", try_it(false)));
        assert_eq!(tries.load(Ordering::SeqCst), 2);
    }

    #[test]
    fn seats_hold_under_contention() {
        static SEATS: Seats = Seats::new(3);
        let peak = std::sync::Arc::new(AtomicUsize::new(0));
        let threads: Vec<_> = (0..8)
            .map(|_| {
                let peak = std::sync::Arc::clone(&peak);
                std::thread::spawn(move || {
                    for _ in 0..2000 {
                        if let Some(seat) = SEATS.take() {
                            peak.fetch_max(SEATS.taken(), Ordering::AcqRel);
                            drop(seat);
                        }
                    }
                })
            })
            .collect();
        for thread in threads {
            thread.join().expect("joins");
        }
        assert!(peak.load(Ordering::Acquire) <= 3);
        assert_eq!(SEATS.taken(), 0);
    }

    /// Thirty-two readers asking at once never pass the ceiling, whatever
    /// the profile set it to - one to four here, the range the app's
    /// profiles give - and every seat comes back when they are done.
    #[test]
    fn thirty_two_readers_never_pass_the_limit() {
        for limit in 1..=4usize {
            let seats: &'static Seats = Box::leak(Box::new(Seats::new(limit)));
            let seen = AtomicUsize::new(0);
            std::thread::scope(|scope| {
                for _ in 0..32 {
                    let seen = &seen;
                    scope.spawn(move || {
                        for _ in 0..64 {
                            if let Some(seat) = seats.take() {
                                seen.fetch_max(seats.taken(), Ordering::AcqRel);
                                std::thread::yield_now();
                                drop(seat);
                            } else {
                                std::thread::yield_now();
                            }
                        }
                    });
                }
            });
            assert!(
                seen.load(Ordering::Acquire) <= limit,
                "limit {limit}: more seats were held at once"
            );
            assert!(
                seats.peak() <= limit,
                "limit {limit}: the recorded peak {}",
                seats.peak()
            );
            assert_eq!(seats.taken(), 0, "limit {limit}: every seat came back");
        }
    }

    /// A seat taken for a decoder that then fails - at the open, or after its
    /// first frame when it falls back to software - is given back, and can be
    /// taken again for the reopen. Nothing is leaked by a real refusal.
    #[test]
    fn a_seat_comes_back_on_error_and_on_fallback() {
        static SEATS: Seats = Seats::new(1);
        let admit = |fails: bool| -> Result<Option<Seat>, &'static str> {
            let seat = SEATS.take().ok_or("busy")?;
            if fails {
                // The open failed: the guard drops here.
                return Err("no picture");
            }
            Ok(Some(seat))
        };
        // An initial failure gives the seat back.
        assert!(admit(true).is_err());
        assert_eq!(SEATS.taken(), 0, "a failed open leaks no seat");
        // A decoder that ran, then fell back after its first frame, drops
        // its hardware (and the seat with it).
        let held = admit(false).expect("a seat").expect("an open decoder");
        assert_eq!(SEATS.taken(), 1);
        drop(held);
        assert_eq!(SEATS.taken(), 0, "the fallback gives the seat back");
        // And the freed seat serves the reopen.
        let reopened = admit(false).expect("the seat again").expect("reopened");
        drop(reopened);
        assert_eq!(SEATS.taken(), 0);
    }

    #[test]
    fn the_platform_default_is_never_vaapi() {
        assert_ne!(HwDevice::platform_default(), Some(HwDevice::Vaapi));
        if cfg!(target_os = "macos") {
            assert_eq!(HwDevice::platform_default(), Some(HwDevice::VideoToolbox));
        }
    }

    #[test]
    fn the_preference_round_trips() {
        // Other tests in this process read the preference through their
        // own readers, so this one only sets what it found.
        let before = hardware_device();
        set_hardware_device(Some(HwDevice::Vaapi));
        assert_eq!(hardware_device(), Some(HwDevice::Vaapi));
        assert_eq!(HwPolicy::Preference.device(), Some(HwDevice::Vaapi));
        assert_eq!(HwPolicy::Software.device(), None);
        assert_eq!(
            HwPolicy::Device(HwDevice::D3d11va).device(),
            Some(HwDevice::D3d11va)
        );
        set_hardware_device(before);
        assert_eq!(hardware_device(), before);
    }

    #[test]
    fn the_names_match_libavutil() {
        for device in HwDevice::ALL {
            assert_eq!(type_name(device), device.name(), "{device:?}");
        }
    }

    #[test]
    fn a_device_the_library_lacks_is_not_created() {
        // The linked FFmpeg on a Mac has VideoToolbox and nothing else;
        // asking for a device it lacks is a clean None, once.
        let absent = HwDevice::ALL.into_iter().find(|device| !device.linked());
        if let Some(absent) = absent {
            assert!(device(absent).is_none());
            assert!(device(absent).is_none());
        }
    }

    #[cfg(target_os = "macos")]
    #[test]
    fn videotoolbox_decodes_h264_and_not_jpeg() {
        assert!(HwDevice::VideoToolbox.linked());
        let device = device(HwDevice::VideoToolbox).expect("a Mac has VideoToolbox");
        assert_eq!(device.kind(), HwDevice::VideoToolbox);
        let h264 = decoder::find(ffmpeg::codec::Id::H264).expect("an H.264 decoder");
        assert_eq!(device.pixel_format(&h264), Some(Pixel::VIDEOTOOLBOX));
        let jpeg = decoder::find(ffmpeg::codec::Id::MJPEG).expect("a JPEG decoder");
        assert_eq!(device.pixel_format(&jpeg), None);
    }
}

#[test]
fn astra_main10_is_opt_in() {
    use ffmpeg::codec::Id;
    assert_eq!(mediacodec_decoder(Id::HEVC, Pixel::YUV420P10LE), None);
    crate::astra::scoped(crate::astra::P010, || {
        assert_eq!(mediacodec_decoder(Id::HEVC, Pixel::YUV420P10LE), Some("hevc_mediacodec"));
        assert_eq!(mediacodec_decoder(Id::H264, Pixel::YUV420P10LE), None);
    });
}
