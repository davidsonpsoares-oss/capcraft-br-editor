struct Params { amount: f32, grain: f32 }

// Night vision. The picture's light alone, its shadows raised hard, spread a
// little by four readings about the pixel, and shown in a phosphor's green;
// over it noise that changes twenty times a second in specks of one size on
// every frame, faint lines, and the dark round edge of the eyepiece.

fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    let aspect = frame.size.x / max(frame.size.y, 1.0);
    let reach = vec2<f32>(0.007 / aspect, 0.007);
    let spread = (luma(sample(uv + reach).rgb) + luma(sample(uv - reach).rgb)
        + luma(sample(uv + reach * vec2<f32>(1.0, -1.0)).rgb) + luma(sample(uv + reach * vec2<f32>(-1.0, 1.0)).rgb)) * 0.25;
    let own = clamp(luma(c.rgb), 0.0, 1.5);
    // the tube lifts the dark and glows round what is bright
    let lifted = pow(own, 0.62) * 0.8 + smoothstep(0.55, 1.1, spread) * 0.35;
    let speck = floor(vec2<f32>(uv.x * aspect, uv.y) * 420.0);
    let tick = floor(frame.time * 20.0);
    let n = hash(speck, 291.0 + tick) - 0.5;
    let flash = step(0.9975, hash(speck, 1291.0 + tick));
    let noisy = max(lifted + (n * 0.3 * (1.15 - min(lifted, 1.0)) + flash * 0.4) * params.grain / 100.0 + 0.03, 0.0);
    let lines = 0.94 + 0.06 * sin(uv.y * 240.0 * 6.2832);
    let phosphor = mix(vec3<f32>(0.03, 0.62, 0.14), vec3<f32>(0.72, 1.0, 0.68), smoothstep(0.5, 1.15, noisy)) * noisy * lines;
    let from_middle = (uv - vec2<f32>(0.5)) * vec2<f32>(aspect, 1.0) / max(min(aspect, 1.0), 0.01);
    // round for a tall frame or a wide one, and wide enough to keep the scene
    let tube = 1.0 - smoothstep(0.5, 0.95, length(from_middle * mix(vec2<f32>(1.0), vec2<f32>(min(1.0 / aspect, 1.0), min(aspect, 1.0)), 0.75)));
    return vec4<f32>(mix(c.rgb, phosphor * (0.06 + 0.94 * tube), k), c.a);
}
