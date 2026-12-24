struct Params { amount: f32 }

// A tint for the darks and one for the lights, both nothing at black and at
// white: paper stays white and black stays black.
fn toned(rgb: vec3<f32>, dark: vec3<f32>, light: vec3<f32>) -> vec3<f32> {
    let l = clamp(luma(rgb), 0.0, 1.0);
    return rgb + mix(dark, light, l) * (l * (1.0 - l) * 6.75);
}

// For cars and highways: steel in the shadows, clean sun on the metal, firm contrast.
// Mixed in by the amount, so none of it is as shot.
fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    var out = saturation(c.rgb, 0.90);
    out = toned(out, vec3<f32>(-0.048, 0.003, 0.042) * (1.0 - 0.6 * skin_mask(c.rgb)), vec3<f32>(0.054, 0.022, -0.048));
    out = s_curve(out, 0.42);
    return vec4<f32>(mix(c.rgb, out, k), c.a);
}
