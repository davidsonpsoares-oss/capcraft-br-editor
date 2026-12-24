struct Params { amount: f32 }

// A tint for the darks and one for the lights, both nothing at black and at
// white: paper stays white and black stays black.
fn toned(rgb: vec3<f32>, dark: vec3<f32>, light: vec3<f32>) -> vec3<f32> {
    let l = clamp(luma(rgb), 0.0, 1.0);
    return rgb + mix(dark, light, l) * (l * (1.0 - l) * 6.75);
}

// Dense green after the rain: deep leaves, sunlit tips, a humid shade.
// Mixed in by the amount, so none of it is as shot.
fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    var out = hsl_band(c.rgb, 95.0, 65.0, -7.0, 1.20, 0.95);
    out = toned(out, vec3<f32>(-0.022, 0.010, 0.002), vec3<f32>(0.022, 0.019, -0.019));
    out = s_curve(out, 0.36);
    return vec4<f32>(mix(c.rgb, out, k), c.a);
}
