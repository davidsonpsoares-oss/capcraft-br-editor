struct Params { amount: f32 }

// A tint for the darks and one for the lights, both nothing at black and at
// white: paper stays white and black stays black.
fn toned(rgb: vec3<f32>, dark: vec3<f32>, light: vec3<f32>) -> vec3<f32> {
    let l = clamp(luma(rgb), 0.0, 1.0);
    return rgb + mix(dark, light, l) * (l * (1.0 - l) * 6.75);
}

// Brighter, or darker below zero, with the colour's own proportions kept.
// It lets go as a channel nears white, so nothing is pushed past it.
fn lifted(rgb: vec3<f32>, amount: f32) -> vec3<f32> {
    let top = clamp(max(max(rgb.r, rgb.g), rgb.b), 0.0, 1.0);
    return rgb * (1.0 + amount * (1.0 - top));
}

// Colour negative film, a stop over: open shadows, creamy lights, gentle greens.
// Mixed in by the amount, so none of it is as shot.
fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    var out = hsl_band(c.rgb, 110.0, 60.0, 0.0, 0.76, 1.03);
    out = lifted(out, 0.26);
    out = toned(out, vec3<f32>(-0.011, 0.011, 0.014), vec3<f32>(0.028, 0.011, -0.020));
    out = matte(out, 0.035, 0.985);
    return vec4<f32>(mix(c.rgb, out, k), c.a);
}
