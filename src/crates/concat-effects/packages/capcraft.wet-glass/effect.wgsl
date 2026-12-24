struct Params { amount: f32, speed: f32, size: f32 }

// Wet glass, in light. The window is misted: the scene behind is eight
// readings blurred together and a little grey. On it stand beads of two
// sizes that swell and dry, and in tall cells sliding down the frame larger
// drops run in fits and starts, wiping the mist behind them. Through a
// drop the scene is sharp and bent, as through a lens; each has a glint.

/// Smooth noise in 0..1, a hill or a hollow to each unit of `p`.
fn hills(p: vec2<f32>, seed: f32) -> f32 {
    let cell = floor(p);
    let f = p - cell;
    let u = f * f * (vec2<f32>(3.0) - 2.0 * f);
    let top = mix(hash(cell, seed), hash(cell + vec2<f32>(1.0, 0.0), seed), u.x);
    let foot = mix(hash(cell + vec2<f32>(0.0, 1.0), seed), hash(cell + vec2<f32>(1.0, 1.0), seed), u.x);
    return mix(top, foot, u.y);
}

/// A drop `d` from its middle, 1 at its rim: the bend in xy, how much it
/// covers in z and its glint in w.
fn drop_at(d: vec2<f32>) -> vec4<f32> {
    let far = length(d);
    let cover = 1.0 - smoothstep(0.86, 1.0, far);
    let glint = 1.0 - smoothstep(0.08, 0.26, length(d - vec2<f32>(-0.36, -0.42)));
    return vec4<f32>(d * far * cover, cover, glint * cover);
}

/// Beads that stand where they are, in cells `rows` down the frame.
fn beads(p: vec2<f32>, rows: f32, t: f32, seed: f32) -> vec4<f32> {
    let at = p * rows;
    let cell = floor(at);
    let life = fract(t * 0.35 + hash(cell, seed) * 7.0);
    let which = cell + vec2<f32>(0.0, 57.0 * floor(t * 0.35 + hash(cell, seed) * 7.0));
    let grown = smoothstep(0.0, 0.12, life) * (1.0 - smoothstep(0.7, 1.0, life));
    let r = (0.1 + 0.15 * hash(which, seed + 1.0)) * grown * (0.5 + params.size / 100.0);
    if (hash(which, seed + 2.0) > 0.3 + 0.45 * params.amount / 100.0 || r < 0.01) {
        return vec4<f32>(0.0);
    }
    let middle = vec2<f32>(0.4 + 0.2 * hash(which, seed + 3.0), 0.4 + 0.2 * hash(which, seed + 4.0));
    return drop_at((at - cell - middle) / r);
}

fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    let t = frame.time * (0.15 + params.speed / 100.0 * 0.9);
    let aspect = frame.size.x / max(frame.size.y, 1.0);
    let p = vec2<f32>(uv.x * aspect, uv.y);
    // the runners: tall cells, each column at a height of its own
    let lane = floor(p.x * 7.0);
    let tall = p.y * 1.4 - t * (0.16 + 0.12 * hash(vec2<f32>(lane, 1.5), 341.0)) + hash(vec2<f32>(lane, 2.5), 341.0) * 9.0;
    let cell = vec2<f32>(lane, floor(tall));
    let beat = t * 1.6 + hash(cell, 343.0) * 6.2832;
    let head = 0.7 + 0.17 * (sin(beat) + 0.4 * sin(beat * 2.0));
    let weave = (hills(vec2<f32>(tall * 5.0, lane), 345.0) - 0.5) * 0.3;
    let runs = step(hash(cell, 347.0), 0.35 + 0.5 * k);
    let r = (0.017 + 0.01 * hash(cell, 349.0)) * (0.5 + params.size / 100.0);
    let aside = (p.x * 7.0 - lane - 0.5 - weave) / 7.0;
    let down = (tall - cell.y - head) / 1.4;
    let runner = drop_at(vec2<f32>(aside, down * select(1.0, 0.72, down < 0.0)) / r) * runs;
    let wiped = runs * (1.0 - smoothstep(r * 0.45, r * 0.8, abs(aside))) * step(down, 0.0) * smoothstep(0.02, 0.5, tall - cell.y);
    let large = beads(p, 11.0, t, 351.0);
    let small = beads(p + vec2<f32>(0.37, 0.21), 24.0, t * 0.7, 361.0);
    var d = select(small, large, large.z > small.z);
    d = select(d, runner, runner.z > d.z);
    var mist = vec4<f32>(0.0);
    for (var i = 0; i < 8; i++) {
        let a = f32(i) * 2.39996;
        let away = sqrt((f32(i) + 0.6) / 8.0) * 0.016 * k;
        mist += sample_premultiplied(uv + vec2<f32>(cos(a) / aspect, sin(a)) * away);
    }
    let fogged = mix(mist.rgb / max(mist.a, 1e-5), vec3<f32>(0.3, 0.33, 0.36), 0.16 * k);
    // the scene stands on its head in a drop: the bend reaches across it
    let through = sample(clamp(uv - d.xy * vec2<f32>(1.0 / aspect, 1.0) * 0.085 * min(k * 2.0, 1.0), vec2<f32>(0.0), vec2<f32>(1.0)));
    let rim = 1.0 - 0.45 * smoothstep(0.35, 0.95, length(d.xy)) * d.z;
    let clear = clamp(max(d.z, wiped * 0.85), 0.0, 1.0);
    let glass = mix(fogged, through.rgb * mix(1.0, rim, d.z), clear) + vec3<f32>(0.75, 0.8, 0.85) * d.w * 0.6;
    return vec4<f32>(mix(c.rgb, glass, min(k * 2.5, 1.0)), c.a);
}
