//! Mobile SDR resolve of the planar BT.2020 picture. Match concat-render's
//! DEEP_SHADER before effects, without a GPU readback or a second deep frame.
use concat_core::frame::Signal;
use std::sync::OnceLock;

fn pq_nits(x: f64) -> f64 {
    let e = x.powf(1.0 / 78.84375);
    10000.0 * ((e - 0.8359375).max(0.0) / (18.8515625 - 18.6875 * e)).powf(1.0 / 0.1593017578125)
}

fn pq_code(nits: f64) -> f64 {
    let y = (nits / 10000.0).powf(0.1593017578125);
    ((0.8359375 + 18.8515625 * y) / (1.0 + 18.6875 * y)).powf(78.84375)
}

// BT.2390, 1000 nit master to 203 nit white. Use one gain for all
// channels. Above the master peak the mapped value stays at white.
fn gain(peak: f64) -> f32 {
    let master = pq_code(1000.0);
    let top = pq_code(203.0) / master;
    let knee = 1.5 * top - 0.5;
    let e = pq_code(peak) / master;
    if e <= knee {
        return 1.0 / 203.0;
    }
    let t = (e.min(1.0) - knee) / (1.0 - knee);
    let roll = knee + (1.0 - knee) * t * (1.0 - t).powi(2) + (top - knee) * t * t * (3.0 - 2.0 * t);
    (pq_nits(roll * master) / (peak * 203.0)) as f32
}

struct Tables {
    linear: Vec<f32>,
    gain: Vec<f32>,
    ootf: Vec<f32>,
    gamma: Vec<u8>,
}

const N: usize = 4096;

impl Tables {
    fn new(hlg: bool) -> Self {
        let grid = (0..=N).map(|i| i as f64 / N as f64);
        let linear = grid
            .clone()
            .map(|x| {
                if !hlg {
                    pq_nits(x)
                } else if x <= 0.5 {
                    x * x / 3.0
                } else {
                    (((x - 0.55991073) / 0.17883277).exp() + 0.28466892) / 12.0
                }
            })
            .map(|x| x as f32)
            .collect();
        Self {
            linear,
            gain: grid
                .clone()
                .map(|x| gain(if hlg { 1000.0 * x } else { pq_nits(x) }))
                .collect(),
            ootf: grid.map(|x| x.max(1e-6).powf(0.2) as f32).collect(),
            gamma: (0..=65535)
                .map(|i| (255.0 * (i as f64 / 65535.0).powf(1.0 / 2.4)).round() as u8)
                .collect(),
        }
    }

    /// One BT.2020 Y'CbCr sample, normalised, as SDR BT.709 RGBA.
    #[inline(always)]
    fn pixel(&self, hlg: bool, l: f32, cb: f32, cr: f32) -> [u8; 4] {
        let encode = |x: f32| self.gamma[(x * 65535.0 + 0.5) as u16 as usize];
        let code = |x: f32| ((x * N as f32 + 0.5) as usize).min(N);
        let [r, g, b] = [
            l + 1.4746 * cr,
            l - 0.164553 * cb - 0.571353 * cr,
            l + 1.8814 * cb,
        ]
        .map(code);
        let peak = r.max(g).max(b);
        let [r, g, b] = [r, g, b].map(|i| self.linear[i]);
        let scale = if hlg {
            let y = 0.2627 * r + 0.6780 * g + 0.0593 * b;
            let light = self.ootf[((y * N as f32 + 0.5) as usize).min(N)];
            let index = (self.linear[peak] * light * N as f32 + 0.5) as usize;
            1000.0 * light * self.gain[index.min(N)]
        } else {
            self.gain[peak]
        };
        [
            encode((1.660491 * r - 0.5876411 * g - 0.07284986 * b) * scale),
            encode((-0.12455048 * r + 1.1328999 * g - 0.00834942 * b) * scale),
            encode((-0.01815076 * r - 0.1005789 * g + 1.1187297 * b) * scale),
            255,
        ]
    }
}

// FFmpeg handles layout, rotation and scaling only. Read the original
// 4:2:0 layout, with independent row strides and rounded-up chroma sizes. Never reinterpret a vendor buffer as an AVFrame plane.
pub(super) fn convert(
    planes: [(&[u8], usize); 3],
    width: u32,
    height: u32,
    signal: Signal,
    full: bool,
) -> Vec<u8> {
    static PQ: OnceLock<Tables> = OnceLock::new();
    static HLG: OnceLock<Tables> = OnceLock::new();
    let hlg = signal == Signal::Hlg;
    let tables = if hlg { &HLG } else { &PQ }.get_or_init(|| Tables::new(hlg));
    let mut out = Vec::with_capacity(width as usize * height as usize * 4);
    let (black, span, chroma) = if full {
        (0., 1023., 1023.)
    } else {
        (64., 876., 896.)
    };
    for y in 0..height as usize {
        let row = |plane: usize, y: usize, w: usize| {
            let (p, stride) = planes[plane];
            &p[y * stride..y * stride + w * 2]
        };
        let w = width as usize;
        let luma = row(0, y, w);
        let u = row(1, y / 2, w.div_ceil(2));
        let v = row(2, y / 2, w.div_ceil(2));
        let sample = |p: &[u8], x: usize| u16::from_le_bytes([p[x * 2], p[x * 2 + 1]]) as f32;
        for x in 0..w {
            let (l, u, v) = (sample(luma, x), sample(u, x / 2), sample(v, x / 2));
            out.extend_from_slice(&tables.pixel(
                hlg,
                (l - black) / span,
                (u - 512.) / chroma,
                (v - 512.) / chroma,
            ));
        }
    }
    out
}

/// Where a 4:2:0 ten-bit picture keeps its chroma.
#[derive(Clone, Copy)]
pub(super) enum Chroma<'a> {
    /// Two planes of samples, as FFmpeg's own decoders give them.
    Planar([(&'a [u8], usize); 2]),
    /// One plane of Cb and Cr side by side: P010.
    Pairs((&'a [u8], usize)),
}

/// A ten-bit 4:2:0 picture as decoded, read where it lies.
#[derive(Clone, Copy)]
pub(super) struct Deep<'a> {
    pub luma: (&'a [u8], usize),
    pub chroma: Chroma<'a>,
    /// What brings a sample to ten bits: 1, or 1/64 for P010, whose ten
    /// bits sit in the high end of the word.
    pub unit: f32,
    pub width: usize,
    pub height: usize,
}

/// Which source samples make each output one, along one axis: an area
/// average going down, a linear blend going up.
struct Axis {
    taps: usize,
    first: Vec<u32>,
    weights: Vec<f32>,
}

impl Axis {
    /// `shift` moves the sampling point, in source samples: a quarter for
    /// chroma sited on the left luma sample of its pair.
    fn new(source: usize, target: usize, shift: f64) -> Self {
        let ratio = source as f64 / target as f64;
        let mut first = Vec::with_capacity(target);
        if ratio <= 1.0 {
            let mut weights = Vec::with_capacity(target * 2);
            let taps = source.min(2);
            for i in 0..target {
                let at = ((i as f64 + 0.5) * ratio - 0.5 + shift).clamp(0.0, (source - 1) as f64);
                let base = (at as usize).min(source - taps);
                first.push(base as u32);
                let part = (at - base as f64) as f32;
                weights.push(if taps == 2 { 1.0 - part } else { 1.0 });
                if taps == 2 {
                    weights.push(part);
                }
            }
            return Self { taps, first, weights };
        }
        // A whole ratio lines its cells up with the samples: no tap is spent
        // on the neighbour a cell never reaches.
        let whole = source.is_multiple_of(target);
        let taps = (ratio.ceil() as usize + usize::from(!whole)).min(source);
        let mut weights = Vec::with_capacity(target * taps);
        for i in 0..target {
            let (from, to) = (i as f64 * ratio, (i + 1) as f64 * ratio);
            let base = (from as usize).min(source - taps);
            first.push(base as u32);
            for tap in 0..taps {
                let cell = (base + tap) as f64;
                let cover = (to.min(cell + 1.0) - from.max(cell)).max(0.0);
                weights.push((cover / ratio) as f32);
            }
        }
        Self { taps, first, weights }
    }

    fn at(&self, i: usize) -> (usize, &[f32]) {
        (self.first[i] as usize, &self.weights[i * self.taps..(i + 1) * self.taps])
    }

    /// One row through the axis.
    fn row(&self, source: &[f32], out: &mut [f32]) {
        // The sizes a phone's preview, proxy and export use, with the count
        // known to the compiler: this loop is a third of the resolve.
        match self.taps {
            2 => self.row_of::<2>(source, out),
            3 => self.row_of::<3>(source, out),
            4 => self.row_of::<4>(source, out),
            5 => self.row_of::<5>(source, out),
            8 => self.row_of::<8>(source, out),
            9 => self.row_of::<9>(source, out),
            _ => self.row_any(source, out),
        }
    }

    fn row_of<const TAPS: usize>(&self, source: &[f32], out: &mut [f32]) {
        let (weights, _) = self.weights.as_chunks::<TAPS>();
        for ((out, &first), weights) in out.iter_mut().zip(&self.first).zip(weights) {
            let first = first as usize;
            let samples: &[f32; TAPS] = source[first..first + TAPS].try_into().expect("as many samples as taps");
            let mut sum = 0.0;
            for tap in 0..TAPS {
                sum += samples[tap] * weights[tap];
            }
            *out = sum;
        }
    }

    fn row_any(&self, source: &[f32], out: &mut [f32]) {
        for (i, out) in out.iter_mut().enumerate() {
            let (first, weights) = self.at(i);
            *out = source[first..first + weights.len()]
                .iter()
                .zip(weights)
                .map(|(sample, weight)| sample * weight)
                .sum();
        }
    }
}

fn add_row(sum: &mut [f32], row: &[u8], weight: f32) {
    for (sum, sample) in sum.iter_mut().zip(row.chunks_exact(2)) {
        *sum += f32::from(u16::from_le_bytes([sample[0], sample[1]])) * weight;
    }
}

fn add_pairs(u: &mut [f32], v: &mut [f32], row: &[u8], weight: f32) {
    for ((u, v), pair) in u.iter_mut().zip(v).zip(row.chunks_exact(4)) {
        *u += f32::from(u16::from_le_bytes([pair[0], pair[1]])) * weight;
        *v += f32::from(u16::from_le_bytes([pair[2], pair[3]])) * weight;
    }
}

/// `source` fitted to `width` by `height` and resolved to SDR in one pass,
/// then turned `turn` degrees clockwise (0, 90, 180 or 270). The size is the
/// one before the turn. No library scaler runs on the samples: FFmpeg's
/// bilinear one was where a neutral PQ picture turned magenta.
///
/// `None` when a plane is shorter than its size says.
pub(super) fn resolve(
    source: &Deep<'_>,
    width: usize,
    height: usize,
    turn: i64,
    signal: Signal,
    full: bool,
    threads: usize,
) -> Option<Vec<u8>> {
    static PQ: OnceLock<Tables> = OnceLock::new();
    static HLG: OnceLock<Tables> = OnceLock::new();
    let hlg = signal == Signal::Hlg;
    let tables = if hlg { &HLG } else { &PQ }.get_or_init(|| Tables::new(hlg));
    fit::<4>(source, width, height, turn, full, threads, |[l, u, v], out| {
        for (((out, &l), &u), &v) in out.iter_mut().zip(l).zip(u).zip(v) {
            *out = tables.pixel(hlg, l, u, v);
        }
    })
}

/// `source` fitted and turned as [`resolve`] does it, but left in its own
/// signal: sixteen-bit R'G'B'A, little-endian, for the compositor's
/// `DEEP_SHADER` to resolve. The colour is most of the work on the CPU, and
/// next to nothing on a GPU.
pub(super) fn signal_rgb(
    source: &Deep<'_>,
    width: usize,
    height: usize,
    turn: i64,
    full: bool,
    threads: usize,
) -> Option<Vec<u8>> {
    fit::<8>(source, width, height, turn, full, threads, |[l, u, v], out| {
        for (((out, &l), &cb), &cr) in out.iter_mut().zip(l).zip(u).zip(v) {
            // The cast saturates, which is the clamp.
            let code = |x: f32| u64::from((x * 65535.0 + 0.5) as u16);
            let r = code(l + 1.4746 * cr);
            let g = code(l - 0.164553 * cb - 0.571353 * cr);
            let b = code(l + 1.8814 * cb);
            *out = (r | g << 16 | b << 32 | 0xffff << 48).to_le_bytes();
        }
    })
}

/// The fit both share: each output row's Y, Cb and Cr, normalised, go to
/// `write` with the `BYTES`-wide cells it fills.
fn fit<const BYTES: usize>(
    source: &Deep<'_>,
    width: usize,
    height: usize,
    turn: i64,
    full: bool,
    threads: usize,
    write: impl Fn([&[f32]; 3], &mut [[u8; BYTES]]) + Sync,
) -> Option<Vec<u8>> {
    let (sw, sh) = (source.width, source.height);
    if sw == 0 || sh == 0 || width == 0 || height == 0 {
        return None;
    }
    let (cw, ch) = (sw.div_ceil(2), sh.div_ceil(2));
    let holds = |(plane, stride): (&[u8], usize), bytes: usize, rows: usize| {
        stride >= bytes && plane.len() >= stride * (rows - 1) + bytes
    };
    let whole = holds(source.luma, sw * 2, sh)
        && match source.chroma {
            Chroma::Planar(planes) => planes.iter().all(|&plane| holds(plane, cw * 2, ch)),
            Chroma::Pairs(plane) => holds(plane, cw * 4, ch),
        };
    if !whole {
        return None;
    }

    let luma_x = Axis::new(sw, width, 0.0);
    let luma_y = Axis::new(sh, height, 0.0);
    let chroma_x = Axis::new(cw, width, 0.25);
    let chroma_y = Axis::new(ch, height, 0.0);
    let (black, span, chroma) = if full {
        (0.0, 1023.0, 1023.0)
    } else {
        (64.0, 876.0, 896.0)
    };
    let unit = source.unit;

    let band = |first: usize, out: &mut [u8]| {
        let mut sums = [vec![0f32; sw], vec![0f32; cw], vec![0f32; cw]];
        let mut rows = [vec![0f32; width], vec![0f32; width], vec![0f32; width]];
        for (y, out) in out.chunks_exact_mut(width * BYTES).enumerate() {
            let y = first + y;
            let [luma, u, v] = &mut sums;
            for sum in [&mut *luma, &mut *u, &mut *v] {
                sum.fill(0.0);
            }
            let (from, weights) = luma_y.at(y);
            for (row, weight) in (from..).zip(weights).filter(|(_, weight)| **weight > 0.0) {
                let (plane, stride) = source.luma;
                add_row(luma, &plane[row * stride..row * stride + sw * 2], weight * unit);
            }
            let (from, weights) = chroma_y.at(y);
            for (row, weight) in (from..).zip(weights).filter(|(_, weight)| **weight > 0.0) {
                match source.chroma {
                    Chroma::Planar([(cb, cb_stride), (cr, cr_stride)]) => {
                        add_row(u, &cb[row * cb_stride..row * cb_stride + cw * 2], weight * unit);
                        add_row(v, &cr[row * cr_stride..row * cr_stride + cw * 2], weight * unit);
                    }
                    Chroma::Pairs((pairs, stride)) => {
                        add_pairs(u, v, &pairs[row * stride..row * stride + cw * 4], weight * unit);
                    }
                }
            }
            luma_x.row(luma, &mut rows[0]);
            chroma_x.row(u, &mut rows[1]);
            chroma_x.row(v, &mut rows[2]);
            for (row, (zero, scale)) in rows.iter_mut().zip([
                (black, 1.0 / span),
                (512.0, 1.0 / chroma),
                (512.0, 1.0 / chroma),
            ]) {
                for sample in row {
                    *sample = (*sample - zero) * scale;
                }
            }
            let (cells, _) = out.as_chunks_mut::<BYTES>();
            write([&rows[0], &rows[1], &rows[2]], cells);
        }
    };

    let mut out = vec![0u8; width * height * BYTES];
    let threads = threads.clamp(1, height);
    if threads == 1 {
        band(0, &mut out);
    } else {
        let rows = height.div_ceil(threads);
        std::thread::scope(|scope| {
            let band = &band;
            for (index, out) in out.chunks_mut(rows * width * BYTES).enumerate() {
                scope.spawn(move || band(index * rows, out));
            }
        });
    }
    Some(turned::<BYTES>(out, width, height, turn))
}

/// `BYTES`-wide `pixels` of `width` by `height`, turned clockwise.
fn turned<const BYTES: usize>(mut pixels: Vec<u8>, width: usize, height: usize, turn: i64) -> Vec<u8> {
    match turn {
        180 => {
            let (cells, _) = pixels.as_chunks_mut::<BYTES>();
            cells.reverse();
            pixels
        }
        90 | 270 => {
            let (cells, _) = pixels.as_chunks::<BYTES>();
            let mut out = vec![0u8; pixels.len()];
            for (y, row) in out.chunks_exact_mut(height * BYTES).enumerate() {
                for (x, out) in row.chunks_exact_mut(BYTES).enumerate() {
                    let cell = if turn == 90 {
                        (height - 1 - x) * width + y
                    } else {
                        x * width + (width - 1 - y)
                    };
                    out.copy_from_slice(&cells[cell]);
                }
            }
            out
        }
        _ => pixels,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn pq_and_hlg_keep_neutrals_primaries_and_padded_rows() {
        for signal in [Signal::Pq, Signal::Hlg] {
            for full in [false, true] {
                let mut planes = [vec![], vec![], vec![]];
                for values in [
                    [0, 512, 512],
                    [502, 512, 512],
                    [1023, 512, 512],
                    [179, 449, 736],
                    [361, 351, 306],
                    [90, 736, 494],
                ] {
                    for (i, c) in values.into_iter().enumerate() {
                        planes[i].extend_from_slice(&u16::to_le_bytes(c));
                        if i == 0 {
                            planes[i].extend_from_slice(&u16::to_le_bytes(c));
                        }
                        planes[i].extend_from_slice(&[99; 6][..2 * i]);
                    }
                }
                let [l, u, v] = &planes;
                let pairs = convert([(l, 2), (u, 4), (v, 6)], 1, 12, signal, full);
                let rgba: Vec<u8> = pairs
                    .chunks_exact(8)
                    .flat_map(|p| &p[..4])
                    .copied()
                    .collect();
                assert_eq!(&rgba[..4], &[0, 0, 0, 255]);
                assert!(rgba[4] > 40 && rgba[4] < 230);
                assert_eq!(&rgba[4..7], &[rgba[4]; 3]);
                assert_eq!(&rgba[8..12], &[255; 4]);
                for (i, p) in rgba[12..].chunks_exact(4).enumerate() {
                    assert!(
                        p[i] > 40 && p[(i + 1) % 3] < 18 && p[(i + 2) % 3] < 18,
                        "{p:?}"
                    );
                }
            }
        }
    }

    /// The same picture, planar and as P010.
    fn planes(w: usize, h: usize, at: impl Fn(usize, usize) -> [u16; 3]) -> ([Vec<u8>; 3], [Vec<u8>; 2]) {
        let (mut y, mut u, mut v) = (vec![], vec![], vec![]);
        let (mut high, mut pairs) = (vec![], vec![]);
        for row in 0..h {
            for x in 0..w {
                let sample = at(x, row)[0];
                y.extend(sample.to_le_bytes());
                high.extend((sample << 6).to_le_bytes());
            }
        }
        for row in 0..h.div_ceil(2) {
            for x in 0..w.div_ceil(2) {
                let [_, cb, cr] = at(x * 2, row * 2);
                u.extend(cb.to_le_bytes());
                v.extend(cr.to_le_bytes());
                pairs.extend((cb << 6).to_le_bytes());
                pairs.extend((cr << 6).to_le_bytes());
            }
        }
        ([y, u, v], [high, pairs])
    }

    #[test]
    fn the_direct_resolve_reads_p010_and_planar_alike_and_keeps_grey_grey() {
        let (w, h) = (64, 36);
        let picture = |x: usize, _: usize| [(64 + x * 13) as u16, 512, 512];
        let ([y, u, v], [high, pairs]) = planes(w, h, picture);
        let planar = Deep {
            luma: (&y, w * 2),
            chroma: Chroma::Planar([(&u, w), (&v, w)]),
            unit: 1.0,
            width: w,
            height: h,
        };
        let p010 = Deep {
            luma: (&high, w * 2),
            chroma: Chroma::Pairs((&pairs, w * 2)),
            unit: 1.0 / 64.0,
            width: w,
            height: h,
        };
        for signal in [Signal::Pq, Signal::Hlg] {
            for (ow, oh) in [(64, 36), (32, 18), (20, 11), (100, 60), (16, 9)] {
                for threads in [1, 3] {
                    let a = resolve(&planar, ow, oh, 0, signal, false, threads).unwrap();
                    let b = resolve(&p010, ow, oh, 0, signal, false, threads).unwrap();
                    assert_eq!(a, b);
                    assert_eq!(a.len(), ow * oh * 4);
                    assert!(a.chunks_exact(4).all(|p| p[0].abs_diff(p[1]) <= 1 && p[1].abs_diff(p[2]) <= 1 && p[3] == 255));
                    assert!(a[0] < 20 && a[ow * 4 - 4] > 200);
                }
            }
        }
    }

    #[test]
    fn the_direct_resolve_matches_the_first_one_at_the_same_size() {
        let (w, h) = (48, 24);
        // flat 16-wide fields, so chroma siting has no edge to move inside them
        let fields = [[179, 449, 736], [361, 351, 306], [90, 736, 494]];
        let ([y, u, v], _) = planes(w, h, |x, _| fields[x / 16]);
        let deep = Deep {
            luma: (&y, w * 2),
            chroma: Chroma::Planar([(&u, w), (&v, w)]),
            unit: 1.0,
            width: w,
            height: h,
        };
        for signal in [Signal::Pq, Signal::Hlg] {
            let old = convert([(&y, w * 2), (&u, w), (&v, w)], w as u32, h as u32, signal, false);
            let new = resolve(&deep, w, h, 0, signal, false, 2).unwrap();
            for field in 0..3 {
                let at = (h / 2 * w + field * 16 + 8) * 4;
                for c in 0..3 {
                    assert!(old[at + c].abs_diff(new[at + c]) <= 1, "{signal:?} {field}");
                }
            }
        }
    }

    #[test]
    fn a_turn_moves_every_corner_and_a_short_plane_is_refused() {
        let cells: Vec<u8> = (0..6u8).flat_map(|i| [i; 4]).collect();
        let at = |turn| turned::<4>(cells.clone(), 3, 2, turn).chunks_exact(4).map(|p| p[0]).collect::<Vec<_>>();
        assert_eq!(at(0), [0, 1, 2, 3, 4, 5]);
        assert_eq!(at(90), [3, 0, 4, 1, 5, 2]);
        assert_eq!(at(180), [5, 4, 3, 2, 1, 0]);
        assert_eq!(at(270), [2, 5, 1, 4, 0, 3]);
        let ([y, u, v], _) = planes(8, 8, |_, _| [500, 512, 512]);
        let deep = Deep {
            luma: (&y[..100], 16),
            chroma: Chroma::Planar([(&u, 8), (&v, 8)]),
            unit: 1.0,
            width: 8,
            height: 8,
        };
        assert!(resolve(&deep, 4, 4, 0, Signal::Pq, false, 1).is_none());
    }

    /// What the GPU is handed is the signal the CPU resolves: the same fit,
    /// a neutral picture neutral to the last bit, and the turn followed.
    #[test]
    fn the_signal_is_the_one_the_resolve_reads() {
        let (_, p010) = planes(64, 36, |x, y| [(64 + (x * 13 + y * 7) % 876) as u16, 512, 512]);
        let deep = Deep {
            luma: (&p010[0], 128),
            chroma: Chroma::Pairs((&p010[1], 128)),
            unit: 1.0 / 64.0,
            width: 64,
            height: 36,
        };
        for signal in [Signal::Pq, Signal::Hlg] {
            let tables = Tables::new(signal == Signal::Hlg);
            for turn in [0, 90, 180, 270] {
                let sdr = resolve(&deep, 32, 18, turn, signal, false, 2).expect("resolves");
                let raw = signal_rgb(&deep, 32, 18, turn, false, 3).expect("fits");
                assert_eq!(raw.len(), sdr.len() * 2);
                for (raw, sdr) in raw.chunks_exact(8).zip(sdr.chunks_exact(4)) {
                    assert_eq!((&raw[0..2], &raw[2..4]), (&raw[2..4], &raw[4..6]), "grey");
                    assert_eq!(&raw[6..8], &[255; 2], "opaque");
                    let code = f32::from(u16::from_le_bytes([raw[0], raw[1]])) / 65535.0;
                    let again = tables.pixel(signal == Signal::Hlg, code, 0.0, 0.0);
                    assert!(again[0].abs_diff(sdr[0]) <= 1, "{again:?} {sdr:?}");
                }
            }
        }
    }

    /// Not a check: `cargo test --release resolve_speed -- --ignored --nocapture`.
    #[test]
    #[ignore = "a measurement"]
    fn resolve_speed() {
        let (_, p010) = planes(3840, 2160, |x, y| [(64 + (x + y) % 876) as u16, 480, 540]);
        let deep = Deep {
            luma: (&p010[0], 3840 * 2),
            chroma: Chroma::Pairs((&p010[1], 3840 * 2)),
            unit: 1.0 / 64.0,
            width: 3840,
            height: 2160,
        };
        for (w, h) in [(960, 540), (1920, 1080), (1280, 720), (3840, 2160)] {
            for threads in [1, 4] {
                let mut times: Vec<_> = (0..9)
                    .map(|_| {
                        let started = std::time::Instant::now();
                        std::hint::black_box(resolve(&deep, w, h, 0, Signal::Pq, false, threads));
                        started.elapsed().as_micros()
                    })
                    .collect();
                times.sort_unstable();
                let mut raw: Vec<_> = (0..9)
                    .map(|_| {
                        let started = std::time::Instant::now();
                        std::hint::black_box(signal_rgb(&deep, w, h, 0, false, threads));
                        started.elapsed().as_micros()
                    })
                    .collect();
                raw.sort_unstable();
                println!("{w}x{h} threads={threads} median_us={} signal_us={}", times[4], raw[4]);
            }
        }
    }
}
