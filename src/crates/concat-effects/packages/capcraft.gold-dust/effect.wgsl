struct Params { amount: f32, speed: f32, size: f32 }

// Gold dust, in light. Four layers of fine cells wander on slow currents,
// each holding one grain that glints as it turns; the layers are thinned by
// a swirl of noise, so the dust gathers in drifts and leaves clear air
// between. A few near grains are out of focus, big and faint.

/// Smooth noise in 0..1, a hill or a hollow to each unit of `p`.
fn hills(p: vec2<f32>, seed: f32) -> f32 {
    let cell = floor(p);
    let f = p - cell;
    let u = f * f * (vec2<f32>(3.0) - 2.0 * f);
    let top = mix(hash(cell, seed), hash(cell + vec2<f32>(1.0, 0.0), seed), u.x);
    let foot = mix(hash(cell + vec2<f32>(0.0, 1.0), seed), hash(cell + vec2<f32>(1.0, 1.0), seed), u.x);
    return mix(top, foot, u.y);
}

/// The grains of one layer of `rows` cells, `r` across in cells.
fn grains(p: vec2<f32>, rows: f32, r: f32, seed: f32) -> f32 {
    let at = p * rows;
    let cell = floor(at);
    let lit = hash(cell, seed);
    let phase = lit * 97.0;
    let middle = vec2<f32>(0.5) + vec2<f32>(sin(frame.time * 0.6 + phase), cos(frame.time * 0.5 + phase * 1.7)) * 0.2;
    let d = length(at - cell - middle);
    let glint = 0.5 + 0.5 * sin(frame.time * (1.5 + 3.0 * hash(cell, seed + 1.0)) + phase * 3.0);
    let grain = (1.0 - smoothstep(r * 0.4, r, d)) + 0.12 * max(1.0 - d / 0.28, 0.0) * max(1.0 - d / 0.28, 0.0);
    return grain * (0.12 + 0.88 * glint * glint * glint * glint) * smoothstep(0.35, 1.0, lit);
}

fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    let t = frame.time * (0.01 + params.speed / 100.0 * 0.09);
    let aspect = frame.size.x / max(frame.size.y, 1.0);
    let p = vec2<f32>(uv.x * aspect, uv.y);
    let fold = hills(p * 2.0 + vec2<f32>(t * 2.0, -t), 131.0);
    let drift = hills(p * 2.6 + vec2<f32>(fold * 1.8 - t * 3.0, fold * 1.5 + t * 2.0), 137.0);
    let thick = smoothstep(0.22, 0.75, drift);
    let r = 0.09 * (0.5 + params.size / 100.0);
    let dust = grains(p + vec2<f32>(t, -t * 0.6), 46.0, r * 1.5, 141.0) * 0.9 * thick
        + grains(p + vec2<f32>(t * 1.4, t * 0.5), 29.0, r * 1.25, 151.0) * 1.6 * thick
        + grains(p + vec2<f32>(-t * 0.8, -t * 1.2), 17.0, r, 161.0) * 2.4 * (0.25 + 0.75 * thick)
        + grains(p + vec2<f32>(t * 2.0, -t * 1.6), 6.0, r * 2.4, 171.0) * 0.22;
    let gold = mix(vec3<f32>(1.0, 0.42, 0.07), vec3<f32>(1.0, 0.74, 0.32), clamp(dust * 0.4, 0.0, 1.0));
    let haze = vec3<f32>(1.0, 0.5, 0.13) * thick * 0.05;
    let warm = c.rgb * mix(vec3<f32>(1.0), vec3<f32>(1.03, 0.96, 0.84), k);
    return vec4<f32>(warm + (gold * dust * 1.5 + haze) * min(k * 1.5, 1.3), c.a);
}
