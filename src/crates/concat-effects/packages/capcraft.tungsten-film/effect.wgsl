struct Params { amount: f32 }

// A tint for the darks and one for the lights, both nothing at black and at
// white: paper stays white and black stays black.
fn toned(rgb: vec3<f32>, dark: vec3<f32>, light: vec3<f32>) -> vec3<f32> {
    let l = clamp(luma(rgb), 0.0, 1.0);
    return rgb + mix(dark, light, l) * (l * (1.0 - l) * 6.75);
}

// Indoor film stock used after dark: cyan-blue air, with lamps and faces staying warm.
// Mixed in by the amount, so none of it is as shot.
fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    let warm = hue_mask(c.rgb, 35.0, 50.0);
    var out = toned(c.rgb, vec3<f32>(-0.065, 0.011, 0.072) * (1.0 - 0.9 * warm), vec3<f32>(-0.025, 0.018, 0.032) * (1.0 - warm));
    out = saturation(out, 0.92);
    out = film_curve(out, 0.30, 0.30);
    return vec4<f32>(mix(c.rgb, out, k), c.a);
}
