struct Params { amount: f32 }

// A tint for the darks and one for the lights, both nothing at black and at
// white: paper stays white and black stays black.
fn toned(rgb: vec3<f32>, dark: vec3<f32>, light: vec3<f32>) -> vec3<f32> {
    let l = clamp(luma(rgb), 0.0, 1.0);
    return rgb + mix(dark, light, l) * (l * (1.0 - l) * 6.75);
}

// Field-and-dust epic: greens turned to dry olive, lights to old gold.
// Mixed in by the amount, so none of it is as shot.
fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    var out = hsl_band(c.rgb, 105.0, 70.0, 22.0, 0.72, 0.97);
    out = hsl_band(out, 215.0, 55.0, 0.0, 0.74, 0.98);
    out = toned(out, vec3<f32>(0.005, 0.005, -0.015), vec3<f32>(0.050, 0.027, -0.053));
    out = s_curve(out, 0.28);
    return vec4<f32>(mix(c.rgb, out, k), c.a);
}
