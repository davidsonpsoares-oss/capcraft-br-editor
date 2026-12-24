struct Params { amount: f32 }

// A tint for the darks and one for the lights, both nothing at black and at
// white: paper stays white and black stays black.
fn toned(rgb: vec3<f32>, dark: vec3<f32>, light: vec3<f32>) -> vec3<f32> {
    let l = clamp(luma(rgb), 0.0, 1.0);
    return rgb + mix(dark, light, l) * (l * (1.0 - l) * 6.75);
}

// A beach postcard from an old drawer: cyan skies, cream paper, blacks gone soft.
// Mixed in by the amount, so none of it is as shot.
fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    var out = hsl_band(c.rgb, 215.0, 60.0, 16.0, 0.82, 1.02);
    out = saturation(out, 0.86);
    out = matte(out, 0.08, 0.96);
    out = toned(out, vec3<f32>(0.005, 0.010, -0.002), vec3<f32>(0.026, 0.014, -0.036));
    return vec4<f32>(mix(c.rgb, out, k), c.a);
}
