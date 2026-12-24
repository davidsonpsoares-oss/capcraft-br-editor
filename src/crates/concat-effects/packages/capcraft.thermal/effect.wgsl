struct Params { amount: f32, contrast: f32 }

// Thermal camera. The picture's light, read softly from nine places as a
// coarse sensor would, looked up on a scale of heat: near black, indigo,
// magenta, orange, yellow, white. The contrast spreads the scale about its
// middle, and a slow shimmer keeps the levels alive.

/// The colour of heat `h`, 0 the coldest and 1 the hottest.
fn heat(h: f32) -> vec3<f32> {
    var scale = array<vec3<f32>, 7>(
        vec3<f32>(0.02, 0.01, 0.12),
        vec3<f32>(0.16, 0.05, 0.52),
        vec3<f32>(0.55, 0.05, 0.62),
        vec3<f32>(0.9, 0.16, 0.36),
        vec3<f32>(1.0, 0.5, 0.08),
        vec3<f32>(1.0, 0.87, 0.2),
        vec3<f32>(1.0, 1.0, 0.92),
    );
    let at = clamp(h, 0.0, 1.0) * 6.0;
    let i = min(i32(at), 5);
    return mix(scale[i], scale[i + 1], at - f32(i));
}

fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let aspect = frame.size.x / max(frame.size.y, 1.0);
    let reach = vec2<f32>(0.0045 / aspect, 0.0045);
    var level = luma(c.rgb) * 2.0;
    for (var i = 0; i < 8; i++) {
        let a = f32(i) * 0.7854;
        level += luma(sample(uv + vec2<f32>(cos(a), sin(a)) * reach * (1.0 + 0.8 * f32(i % 2))).rgb);
    }
    level = level / 10.0;
    let shimmer = sin(uv.y * 9.0 + frame.time * 1.7) * sin(uv.x * 7.0 - frame.time * 1.1) * 0.015;
    let spread = 0.6 + params.contrast / 100.0 * 1.2;
    let shown = heat((level - 0.45) * spread + 0.47 + shimmer);
    // light past white stays past it
    let past = 1.0 + 0.6 * max(level - 1.0, 0.0);
    return vec4<f32>(mix(c.rgb, shown * past, params.amount / 100.0), c.a);
}
