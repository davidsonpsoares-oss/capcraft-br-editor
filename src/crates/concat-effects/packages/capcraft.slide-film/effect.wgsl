struct Params { amount: f32 }

// A tint for the darks and one for the lights, both nothing at black and at
// white: paper stays white and black stays black.
fn toned(rgb: vec3<f32>, dark: vec3<f32>, light: vec3<f32>) -> vec3<f32> {
    let l = clamp(luma(rgb), 0.0, 1.0);
    return rgb + mix(dark, light, l) * (l * (1.0 - l) * 6.75);
}

// Slide film held to the light: deep blacks, dense colour, blues and greens that sing.
// Mixed in by the amount, so none of it is as shot.
fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    let skin = skin_mask(c.rgb);
    var out = vibrance(c.rgb, mix(0.42, 0.10, skin));
    out = toned(out, vec3<f32>(-0.006, -0.002, 0.012), vec3<f32>(0.010, 0.004, -0.006));
    out = s_curve(out, 0.45);
    return vec4<f32>(mix(c.rgb, out, k), c.a);
}
