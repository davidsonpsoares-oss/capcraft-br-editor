struct Params { embers: f32 }

// Burn Through: the outgoing shot burns like a sheet of paper lit from
// behind. A ragged hole grows from the middle. Ahead of it the picture
// browns and turns to char; the very edge glows; loose embers flicker in
// the char, and the fire's light falls on the incoming shot inside.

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
    let reach = length(plane(vec2<f32>(1.0)));
    let glow = params.embers / 100.0;
    let big = cloud(q * 3.2 + vec2<f32>(20.0), 31.0);
    let mid = cloud(q * 9.0 + vec2<f32>(40.0), 32.0);
    let fine = cloud(q * 38.0 + vec2<f32>(80.0), 33.0);
    // When the fire arrives: 0 at the middle, just over 1 at the corners.
    let arrival = length(q) / reach * 0.72 + big * 0.24 + mid * 0.1 + fine * 0.035;
    let heat = mix(-0.18, 1.24, progress) - arrival;
    let a = from_at(uv);
    let b = to_at(uv);

    let brown = smoothstep(-0.2, -0.05, heat);
    let char_level = smoothstep(-0.075, -0.012, heat);
    let grey = luma(a.rgb);
    var sheet = mix(a.rgb, vec3<f32>(0.42, 0.17, 0.045) * (grey * 1.3 + 0.03), brown * 0.85);
    sheet = mix(sheet, vec3<f32>(0.004, 0.003, 0.002) + vec3<f32>(0.012) * fine, char_level);
    // Embers come and go in the char while the edge moves on.
    let flicker = cloud(q * 26.0 + vec2<f32>(progress * 9.0, 60.0), 34.0);
    let spark = smoothstep(0.62, 0.9, flicker) * char_level;
    let edge = exp(-abs(heat) * mix(170.0, 70.0, glow));
    let fire = (vec3<f32>(1.0, 0.2, 0.018) * (edge * 1.5 + spark * 0.55)
        + vec3<f32>(1.0, 0.62, 0.16) * edge * edge) * (0.25 + 1.1 * glow) * smoothstep(-0.12, 0.0, heat);

    let hole = smoothstep(-0.004, 0.004, heat);
    let warmth = 1.0 - smoothstep(0.0, 0.11, heat);
    let lit = b.rgb * (1.0 - 0.45 * warmth) + vec3<f32>(1.0, 0.2, 0.02) * warmth * warmth * 0.35 * glow;
    let burnt = mix(sheet, lit, hole);
    let ember = fire * (1.0 - smoothstep(0.0, 0.06, heat));
    return vec4<f32>(burnt + ember, mix(a.a, b.a, hole));
}
