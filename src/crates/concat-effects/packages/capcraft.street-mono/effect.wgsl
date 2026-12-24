struct Params { amount: f32 }

// Brighter, or darker below zero, with the colour's own proportions kept.
// It lets go as a channel nears white, so nothing is pushed past it.
fn lifted(rgb: vec3<f32>, amount: f32) -> vec3<f32> {
    let top = clamp(max(max(rgb.r, rgb.g), rgb.b), 0.0, 1.0);
    return rgb * (1.0 + amount * (1.0 - top));
}

// Reportage black and white: skies darkened, faces clear, blacks that hold.
// Mixed in by the amount, so none of it is as shot.
fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    var out = mono(c.rgb, vec3<f32>(0.62, 0.35, 0.03));
    out = lifted(out, 0.10);
    out = s_curve(out, 0.45);
    return vec4<f32>(mix(c.rgb, out, k), c.a);
}
