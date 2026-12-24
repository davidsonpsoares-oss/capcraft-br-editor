struct Params { bleed: f32 }

// Ink Spread: five drops land one after another and grow into one stain.
// The stain's edge is feathered by two sizes of noise, the way wet paper
// draws ink along its fibres. The rim is nearly black, and behind it the
// ink thins out to the incoming shot.

// The frame measured from its middle, its shorter side one unit long, so a
// shape keeps its form upright, square or wide.
fn plane(uv: vec2<f32>) -> vec2<f32> {
    return (uv - vec2<f32>(0.5)) * frame.size / min(frame.size.x, frame.size.y);
}

fn unplane(q: vec2<f32>) -> vec2<f32> {
    return q * min(frame.size.x, frame.size.y) / frame.size + vec2<f32>(0.5);
}

fn cloud(p: vec2<f32>, seed: f32) -> f32 {
    let i = floor(p);
    let f = p - i;
    let w = f * f * (3.0 - 2.0 * f);
    let top = mix(hash(i, seed), hash(i + vec2<f32>(1.0, 0.0), seed), w.x);
    let low = mix(hash(i + vec2<f32>(0.0, 1.0), seed), hash(i + vec2<f32>(1.0, 1.0), seed), w.x);
    return mix(top, low, w.y);
}

fn transition(uv: vec2<f32>, progress: f32) -> vec4<f32> {
    if (progress <= 0.0) {
        return from_at(uv);
    }
    if (progress >= 1.0) {
        return to_at(uv);
    }
    let q = plane(uv);
    let half_frame = plane(vec2<f32>(1.0));
    let bleed = params.bleed / 100.0;
    let slow = cloud(q * 3.0 + vec2<f32>(9.0), 3.0) - 0.5;
    let mid = cloud(q * 9.0 + vec2<f32>(slow * 3.0), 5.0) - 0.5;
    let fine = cloud(q * 34.0 + vec2<f32>(mid * 4.0), 7.0) - 0.5;
    let feather = slow * 0.22 + (mid * 0.16 + fine * 0.07) * (0.25 + bleed);
    let reach = length(half_frame) + 0.3;
    // How far the point is inside the stain, below zero outside it.
    var depth = -10.0;
    for (var i = 0; i < 5; i++) {
        let n = f32(i);
        let late = n * 0.075;
        let t = clamp((progress - late) / (1.0 - late), 0.0, 1.0);
        let spot = vec2<f32>(hash(vec2<f32>(n, 1.0), 11.0) - 0.5, hash(vec2<f32>(n, 2.0), 13.0) - 0.5)
            * 1.5 * half_frame * min(n, 1.0);
        let grown = t * (0.42 + 0.58 * t) * reach - 0.03;
        let here = select(-10.0, grown - length(q - spot) * 0.92, t > 0.0);
        // A soft union, so two drops run together instead of overlapping.
        let k = 0.12;
        let h = clamp(0.5 + 0.5 * (here - depth) / k, 0.0, 1.0);
        depth = mix(depth, here, h) + k * h * (1.0 - h);
    }
    // The feathering arrives with the drops and is spent by the end.
    let wet = smoothstep(0.0, 0.12, progress);
    depth = depth + feather * wet - 0.04 * (1.0 - progress);
    let ink = vec3<f32>(0.006, 0.008, 0.02);
    let band = 0.1 + 0.16 * bleed;
    let a = from_at(uv + feather * 0.05 * smoothstep(-0.12, 0.0, depth) * texel() * min(frame.size.x, frame.size.y));
    let b = to_at(uv);
    // Damp paper just ahead of the rim, then the rim, then the clearing ink.
    let damp = 1.0 - 0.45 * smoothstep(-0.07, 0.0, depth) * wet;
    let covered = smoothstep(-0.006, 0.006, depth);
    let clear = smoothstep(band * 0.2, band, depth + mid * 0.08);
    let density = mix(b.rgb * vec3<f32>(0.28, 0.32, 0.5), b.rgb, smoothstep(band * 0.6, band * 1.8, depth));
    let inked = mix(ink, density, clear);
    return vec4<f32>(mix(a.rgb * damp, inked, covered), mix(a.a, b.a, covered));
}
