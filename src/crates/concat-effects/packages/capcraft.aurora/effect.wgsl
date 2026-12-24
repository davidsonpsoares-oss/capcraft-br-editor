struct Params { amount: f32, speed: f32 }

// Aurora. Three curtains hang across the upper half, each a line that waves
// with noise: bright and sharp along its foot, fading upward from green
// through teal to violet, and combed into fine upright rays that shimmer
// along it. The sky is dimmed a little so the light reads, and the light is
// screened on, so a dark sky takes it best and a white one hardly.

/// Smooth noise in 0..1, a hill or a hollow to each unit of `p`.
fn hills(p: vec2<f32>, seed: f32) -> f32 {
    let cell = floor(p);
    let f = p - cell;
    let u = f * f * (vec2<f32>(3.0) - 2.0 * f);
    let top = mix(hash(cell, seed), hash(cell + vec2<f32>(1.0, 0.0), seed), u.x);
    let foot = mix(hash(cell + vec2<f32>(0.0, 1.0), seed), hash(cell + vec2<f32>(1.0, 1.0), seed), u.x);
    return mix(top, foot, u.y);
}

/// One curtain's light at `p`, hung at height `hang` and `tall` high.
fn curtain(p: vec2<f32>, hang: f32, tall: f32, t: f32, seed: f32) -> vec3<f32> {
    let bend = hills(vec2<f32>(p.x * 1.6 + t * 0.35, t * 0.25), seed) * 0.22
        + hills(vec2<f32>(p.x * 4.5 - t * 0.3, t * 0.4), seed + 1.0) * 0.07;
    let up = hang + bend - p.y;
    if (up < -0.05) {
        return vec3<f32>(0.0);
    }
    let rays = hills(vec2<f32>(p.x * 26.0 + bend * 30.0, t * 1.4), seed + 2.0) * 0.5
        + hills(vec2<f32>(p.x * 9.0 - t * 0.6, t * 0.5), seed + 3.0) * 0.5;
    let lift = max(up, 0.0) / tall;
    let glow = smoothstep(-0.045, 0.015, up) * exp(-lift * 1.7) * (0.25 + 1.15 * rays * rays * 1.4);
    let hue = mix(vec3<f32>(0.12, 1.0, 0.5), vec3<f32>(0.1, 0.65, 0.85), smoothstep(0.05, 0.4, lift));
    return mix(hue, vec3<f32>(0.68, 0.24, 1.0), smoothstep(0.25, 0.95, lift)) * glow;
}

fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    let t = frame.time * (0.1 + params.speed / 100.0 * 0.9);
    let aspect = frame.size.x / max(frame.size.y, 1.0);
    let p = vec2<f32>(uv.x * aspect, uv.y);
    let light = curtain(p, 0.14, 0.2, t, 101.0) * 0.6
        + curtain(p + vec2<f32>(2.3, 0.0), 0.22, 0.27, t * 0.8, 111.0) * 0.85
        + curtain(p + vec2<f32>(5.1, 0.0), 0.31, 0.32, t * 1.15, 121.0) * 0.7;
    let sky = 1.0 - smoothstep(0.1, 0.9, uv.y);
    let night = c.rgb * mix(vec3<f32>(1.0), vec3<f32>(0.62, 0.68, 0.8), k * (0.35 + 0.65 * sky));
    return vec4<f32>(screen(night, clamp(light * k * 1.35, vec3<f32>(0.0), vec3<f32>(0.96))), c.a);
}
