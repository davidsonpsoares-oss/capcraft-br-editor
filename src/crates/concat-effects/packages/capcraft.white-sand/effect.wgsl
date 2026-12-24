struct Params { amount: f32 }

// Brighter, or darker below zero, with the colour's own proportions kept.
// It lets go as a channel nears white, so nothing is pushed past it.
fn lifted(rgb: vec3<f32>, amount: f32) -> vec3<f32> {
    let top = clamp(max(max(rgb.r, rgb.g), rgb.b), 0.0, 1.0);
    return rgb * (1.0 + amount * (1.0 - top));
}

// A bright beach day: turquoise water, sand cleaned of yellow, skin left tanned.
// Mixed in by the amount, so none of it is as shot.
fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    let sand = hue_mask(c.rgb, 42.0, 26.0) * smoothstep(0.45, 0.75, luma(c.rgb));
    var out = saturation(c.rgb, 1.0 - 0.40 * sand);
    out = hsl_band(out, 195.0, 55.0, 8.0, 1.24, 1.02);
    out = lifted(out, 0.20);
    out = s_curve(out, 0.18);
    return vec4<f32>(mix(c.rgb, out, k), c.a);
}
