struct Params { amount: f32, speed: f32 }

// Hologram. The picture's light alone, thrown in blue-cyan: its outlines
// glow, fine lines run down it and a brighter band climbs through it, a few
// slices slip sideways for an instant, and the whole of it flickers.
// Distances are in frame heights, so every size of frame shows the same.

fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    let t = frame.time * (0.3 + params.speed / 100.0 * 1.4);
    let aspect = frame.size.x / max(frame.size.y, 1.0);
    // a slice slips where two draws agree, ten times a second
    let beat = floor(t * 10.0);
    let slice = floor(uv.y * 26.0);
    let slips = step(0.93, hash(vec2<f32>(slice, beat), 261.0)) * step(0.55, hash(vec2<f32>(beat, 1.0), 263.0));
    let shift = (hash(vec2<f32>(slice, beat), 265.0) - 0.5) * 0.1 * slips * k;
    let at = vec2<f32>(uv.x + shift / aspect, uv.y);
    let step_x = vec2<f32>(0.0022 / aspect, 0.0);
    let step_y = vec2<f32>(0.0, 0.0022);
    let right = sample(at + step_x);
    let left = sample(at - step_x);
    let down = sample(at + step_y);
    let up = sample(at - step_y);
    let gx = luma(right.rgb) - luma(left.rgb);
    let gy = luma(down.rgb) - luma(up.rgb);
    let outline = clamp(sqrt(gx * gx + gy * gy) * 2.6, 0.0, 1.0);
    let level = (luma(right.rgb) + luma(left.rgb) + luma(down.rgb) + luma(up.rgb)) * 0.25;
    let ramp = mix(vec3<f32>(0.0, 0.04, 0.12), vec3<f32>(0.1, 0.62, 0.95), smoothstep(0.0, 0.65, level));
    let body = mix(ramp, vec3<f32>(0.78, 0.98, 1.0), smoothstep(0.55, 1.05, level));
    let lines = 0.8 + 0.2 * sin((uv.y * 170.0 - t * 1.5) * 6.2832);
    let climb = fract(uv.y + t * 0.22);
    let band = exp(-climb * 9.0) * 0.28 + exp(-(1.0 - climb) * 60.0) * 0.28;
    let flicker = 0.93 + 0.07 * hash(vec2<f32>(floor(t * 18.0), 3.0), 267.0);
    let glow = (body * lines + vec3<f32>(0.25, 0.85, 1.0) * (outline * 0.75 + band * (0.35 + clamp(level, 0.0, 1.2)))) * flicker;
    // light past white stays past it
    let past = 1.0 + 0.6 * max(level - 1.0, 0.0);
    return vec4<f32>(mix(c.rgb, glow * past, min(k * 1.5, 1.0)), c.a);
}
