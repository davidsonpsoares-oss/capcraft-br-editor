struct Params { amount: f32 }

// Brighter, or darker below zero, with the colour's own proportions kept.
// It lets go as a channel nears white, so nothing is pushed past it.
fn lifted(rgb: vec3<f32>, amount: f32) -> vec3<f32> {
    let top = clamp(max(max(rgb.r, rgb.g), rgb.b), 0.0, 1.0);
    return rgb * (1.0 + amount * (1.0 - top));
}

// Skin as the eye sees it, in every tone: a gentle lift, orange casts eased, the rest left calm.
// Mixed in by the amount, so none of it is as shot.
fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    let skin = skin_mask(c.rgb);
    var out = lifted(c.rgb, 0.16 + 0.12 * skin);
    out = saturation(out, 1.0 - 0.10 * skin * smoothstep(0.2, 0.5, chroma_of(c.rgb)));
    out = s_curve(out, 0.12);
    return vec4<f32>(mix(c.rgb, out, k), c.a);
}
