struct Params { amount: f32, speed: f32 }

// Shockwave, in light. On a clock that starts with the clip a ring leaves
// the middle, fast and then slower, weakening as it spreads. Where it
// stands the picture is pushed outward ahead of it and pulled in behind,
// red a little more than blue, and a thin crest catches the light.

fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    let aspect = frame.size.x / max(frame.size.y, 1.0);
    let period = mix(2.4, 0.7, params.speed / 100.0);
    let life = fract(frame.clip_time / period);
    let d = (uv - vec2<f32>(0.5)) * vec2<f32>(aspect, 1.0);
    let far = length(d);
    let corner = 0.5 * length(vec2<f32>(aspect, 1.0));
    let front = (1.0 - (1.0 - life) * (1.0 - life)) * (corner + 0.25);
    let wide = 0.045 + 0.07 * life;
    let from_front = (far - front) / wide;
    let push = from_front * exp(-from_front * from_front) * 2.33;
    // starts from nothing, so the ring opens rather than appears
    let force = (1.0 - life) * smoothstep(0.0, 0.06, life) * k;
    let way = d / max(far, 1e-4) * vec2<f32>(1.0 / aspect, 1.0);
    let bend = way * push * force * 0.075;
    let red = sample(clamp(uv - bend * 1.25, vec2<f32>(0.0), vec2<f32>(1.0)));
    let green = sample(clamp(uv - bend, vec2<f32>(0.0), vec2<f32>(1.0)));
    let blue = sample(clamp(uv - bend * 0.75, vec2<f32>(0.0), vec2<f32>(1.0)));
    let crest = exp(-from_front * from_front * 5.0) * force;
    let lit = vec3<f32>(red.r, green.g, blue.b) * (1.0 + 0.9 * crest) + vec3<f32>(0.55, 0.75, 1.0) * crest * 0.14;
    return vec4<f32>(lit, green.a);
}
