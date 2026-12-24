struct Params { amount: f32, speed: f32, height: f32 }

// Fog. Two sheets of noise drift past each other, the second folded by the
// first, so the banks curl and never repeat; where they add up thickly the
// picture is veiled in a cool white. The veil thins towards the top, from a
// height the knob sets. Nothing but the pixel itself is read.

/// Smooth noise in 0..1, a hill or a hollow to each unit of `p`.
fn hills(p: vec2<f32>, seed: f32) -> f32 {
    let cell = floor(p);
    let f = p - cell;
    let u = f * f * (vec2<f32>(3.0) - 2.0 * f);
    let top = mix(hash(cell, seed), hash(cell + vec2<f32>(1.0, 0.0), seed), u.x);
    let foot = mix(hash(cell + vec2<f32>(0.0, 1.0), seed), hash(cell + vec2<f32>(1.0, 1.0), seed), u.x);
    return mix(top, foot, u.y);
}

/// Three sizes of noise laid together, 0..1.
fn cloud(p: vec2<f32>, seed: f32) -> f32 {
    return hills(p, seed) * 0.55
        + hills(p * 2.1 + vec2<f32>(3.7, 1.9), seed + 1.0) * 0.3
        + hills(p * 4.3 + vec2<f32>(8.1, 5.3), seed + 2.0) * 0.15;
}

fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    let t = frame.time * (0.05 + params.speed / 100.0 * 0.6);
    let aspect = frame.size.x / max(frame.size.y, 1.0);
    let p = vec2<f32>(uv.x * aspect, uv.y * 1.7);
    let far = cloud(p * 2.2 + vec2<f32>(t * 0.5, t * 0.06), 11.0);
    let near = cloud(p * 1.6 + vec2<f32>(-t * 0.8, far * 1.4 - t * 0.04), 23.0);
    // the ground end always holds some fog, the top only what the knob lets up
    let top = 1.0 - params.height / 100.0 * 1.3;
    let depth = smoothstep(top - 0.25, top + 0.6, uv.y);
    let bank = smoothstep(0.28, 0.72, far * 0.45 + near * 0.55);
    let veil = clamp(depth * (0.25 + 0.95 * bank) * k * 1.25, 0.0, 0.94);
    let mist = mix(vec3<f32>(0.66, 0.71, 0.77), vec3<f32>(0.93, 0.95, 0.97), bank);
    return vec4<f32>(mix(c.rgb, mist, veil), c.a);
}
