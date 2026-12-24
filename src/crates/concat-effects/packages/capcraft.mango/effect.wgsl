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

// Ripe summer colour: coral and golden lights over fresh green shade.
// Mixed in by the amount, so none of it is as shot.
fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    var out = lifted(c.rgb, 0.18);
    out = toned(out, vec3<f32>(0.006, 0.018, -0.015), vec3<f32>(0.069, 0.024, -0.051));
    out = vibrance(out, 0.16 * (1.0 - skin_mask(c.rgb)));
    out = matte(out, 0.02, 1.0);
    return vec4<f32>(mix(c.rgb, out, k), c.a);
}
