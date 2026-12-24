struct Params { amount: f32, speed: f32, position: f32 }

// Sun rays, in light. The sun stands above the frame, as far across as the
// knob says. Ten readings are taken from the pixel towards it, and what is
// bright along the way is gathered and carried down as shafts; to them are
// added shafts of the sun's own, noise fanned about it, so a flat picture
// is lit too. The start of each reading is moved by the pixel, which turns
// the steps between the readings into fine grain.

/// Smooth noise in 0..1, a hill or a hollow to each unit of `p`.
fn hills(p: vec2<f32>, seed: f32) -> f32 {
    let cell = floor(p);
    let f = p - cell;
    let u = f * f * (vec2<f32>(3.0) - 2.0 * f);
    let top = mix(hash(cell, seed), hash(cell + vec2<f32>(1.0, 0.0), seed), u.x);
    let foot = mix(hash(cell + vec2<f32>(0.0, 1.0), seed), hash(cell + vec2<f32>(1.0, 1.0), seed), u.x);
    return mix(top, foot, u.y);
}

fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    let t = frame.time * (0.05 + params.speed / 100.0 * 0.8);
    let aspect = frame.size.x / max(frame.size.y, 1.0);
    let sun = vec2<f32>(params.position / 100.0, -0.12);
    let way = sun - uv;
    let start = hash(floor(uv * frame.size), 211.0);
    var gathered = vec3<f32>(0.0);
    for (var i = 0; i < 10; i++) {
        let along = (f32(i) + start) / 10.0;
        let s = sample(clamp(uv + way * along * 0.65, vec2<f32>(0.0), vec2<f32>(1.0)));
        // only what is brighter than a sunlit wall, and no one lamp too much
        let bright = smoothstep(0.35, 1.0, luma(s.rgb)) * s.a;
        gathered += clamp(s.rgb, vec3<f32>(0.0), vec3<f32>(2.0)) * bright * (1.0 - 0.7 * along);
    }
    let d = (uv - sun) * vec2<f32>(aspect, 1.0);
    let far = length(d);
    let angle = atan2(d.x, max(d.y, 0.001));
    let fan = hills(vec2<f32>(angle * 7.0 + t * 0.3, t * 0.4), 221.0) * 0.6
        + hills(vec2<f32>(angle * 19.0 - t * 0.35, t * 0.5), 223.0) * 0.4;
    let shaft = smoothstep(0.42, 0.88, fan) * exp(-far * 1.1);
    let bloom = exp(-far * far * 5.0);
    let sunlight = vec3<f32>(1.0, 0.72, 0.38);
    let light = gathered * 0.11 * vec3<f32>(1.0, 0.86, 0.62) * (0.4 + 0.6 * fan * 1.4)
        + sunlight * (shaft * 0.75 + bloom * 0.4);
    return vec4<f32>(c.rgb * (1.0 - 0.18 * k) + light * k * 1.3, c.a);
}
