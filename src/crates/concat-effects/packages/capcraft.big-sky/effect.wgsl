struct Params { amount: f32 }

// The sky a deeper, cleaner blue and the clouds with body; faces untouched.
// Mixed in by the amount, so none of it is as shot.
fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    var out = hsl_band(c.rgb, 212.0, 58.0, 0.0, 1.30, 0.93);
    out = vibrance(out, 0.12 * (1.0 - skin_mask(c.rgb)));
    out = s_curve(out, 0.22);
    return vec4<f32>(mix(c.rgb, out, k), c.a);
}
