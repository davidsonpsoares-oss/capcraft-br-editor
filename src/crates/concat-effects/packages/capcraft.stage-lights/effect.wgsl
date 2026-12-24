struct Params { amount: f32 }

// Brighter, or darker below zero, with the colour's own proportions kept.
// It lets go as a channel nears white, so nothing is pushed past it.
fn lifted(rgb: vec3<f32>, amount: f32) -> vec3<f32> {
    let top = clamp(max(max(rgb.r, rgb.g), rgb.b), 0.0, 1.0);
    return rgb * (1.0 + amount * (1.0 - top));
}

// For concerts and worship: harsh LED colour calmed, faces lifted, the dark kept deep.
// Mixed in by the amount, so none of it is as shot.
fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    let led = smoothstep(0.45, 0.95, chroma_of(c.rgb)) * (1.0 - skin_mask(c.rgb));
    var out = saturation(c.rgb, 1.0 - 0.28 * led);
    out = lifted(out, 0.12 + 0.18 * skin_mask(c.rgb));
    out = film_curve(out, 0.34, 0.20);
    return vec4<f32>(mix(c.rgb, out, k), c.a);
}
