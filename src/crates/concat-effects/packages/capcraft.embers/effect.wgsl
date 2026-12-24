struct Params { amount: f32, speed: f32, size: f32 }

// Embers, in light. Three layers of square cells climb the frame, the near
// ones bigger and faster; some cells hold a spark, stretched a little along
// its climb, that sways, flickers and cools from yellow to deep red as it
// nears the top. Below, the fire itself is only a breathing orange glow.

/// Smooth noise in 0..1, a hill or a hollow to each unit of `p`.
fn hills(p: vec2<f32>, seed: f32) -> f32 {
    let cell = floor(p);
    let f = p - cell;
    let u = f * f * (vec2<f32>(3.0) - 2.0 * f);
    let top = mix(hash(cell, seed), hash(cell + vec2<f32>(1.0, 0.0), seed), u.x);
    let foot = mix(hash(cell + vec2<f32>(0.0, 1.0), seed), hash(cell + vec2<f32>(1.0, 1.0), seed), u.x);
    return mix(top, foot, u.y);
}

/// The sparks of one layer: how bright in x, how hot in y.
fn sparks(p: vec2<f32>, rows: f32, climb: f32, seed: f32) -> vec2<f32> {
    let sway = (hills(vec2<f32>(p.y * 3.0 + climb * 0.4, seed), seed) - 0.5) * 0.16;
    let at = vec2<f32>((p.x + sway) * rows, p.y * rows + climb * rows);
    let cell = floor(at);
    if (hash(cell, seed) >= 0.2 + 0.45 * params.amount / 100.0) {
        return vec2<f32>(0.0);
    }
    let middle = vec2<f32>(0.35 + 0.3 * hash(cell, seed + 1.0), 0.35 + 0.3 * hash(cell, seed + 2.0));
    let d = (at - cell - middle) * vec2<f32>(1.0, 0.6);
    let r = (0.035 + 0.05 * hash(cell, seed + 3.0)) * (0.5 + params.size / 100.0);
    let reach = length(d);
    // a hard bright heart in a halo that is gone before the cell's edge
    let heart = 1.0 - smoothstep(r * 0.5, r, reach);
    let halo = max(1.0 - reach / 0.2, 0.0);
    let flicker = 0.65 + 0.35 * sin(frame.time * (5.0 + 6.0 * hash(cell, seed + 4.0)) + hash(cell, seed + 5.0) * 6.2832);
    return vec2<f32>((heart * 3.0 + halo * halo * halo * 0.6) * flicker, heart);
}

fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    let t = frame.time * (0.06 + params.speed / 100.0 * 0.3);
    let aspect = frame.size.x / max(frame.size.y, 1.0);
    let p = vec2<f32>(uv.x * aspect, uv.y);
    let sum = sparks(p, 15.0, t * 0.7, 31.0) * 0.6 + sparks(p, 10.0, t, 41.0) + sparks(p, 6.0, t * 1.5, 51.0);
    // a spark is hottest low down and dies near the top
    let heat = smoothstep(0.02, 0.9, uv.y);
    let ember = mix(vec3<f32>(1.0, 0.1, 0.01), vec3<f32>(1.0, 0.5, 0.1), clamp(heat * 0.7 + sum.y * 0.4, 0.0, 1.0));
    let breath = hills(vec2<f32>(p.x * 2.5 + t, frame.time * 0.9), 61.0);
    let fire = smoothstep(0.45, 1.15, uv.y) * (0.35 + 0.65 * breath);
    let light = ember * sum.x * (0.15 + 0.85 * heat) + vec3<f32>(1.0, 0.24, 0.03) * fire * 0.5;
    return vec4<f32>(c.rgb * (1.0 - 0.2 * k) + light * min(k * 1.6, 1.3), c.a);
}
