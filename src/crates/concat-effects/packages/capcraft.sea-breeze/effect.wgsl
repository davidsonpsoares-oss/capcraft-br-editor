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

// Light, airy and a little minty, with skin kept warm.
// Mixed in by the amount, so none of it is as shot.
fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    let skin = skin_mask(c.rgb);
    var out = lifted(c.rgb, 0.30);
    out = saturation(out, mix(0.84, 0.98, skin));
    out = toned(out, vec3<f32>(-0.027, 0.020, 0.020) * (1.0 - 0.9 * skin), vec3<f32>(-0.020, 0.017, 0.017) * (1.0 - skin));
    out = matte(out, 0.03, 1.0);
    return vec4<f32>(mix(c.rgb, out, k), c.a);
}
