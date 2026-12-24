struct Params { glow: f32 }

// TV Off: an old tube switched off and on. The outgoing shot is squashed to
// a line across the middle and burns brighter as it goes; the line shrinks
// to a dot. Then the dot draws out into a line again and opens on the
// incoming shot, its scan lines settling as the tube warms.

// The frame measured from its middle, its shorter side one unit long, so a
// shape keeps its form upright, square or wide.
fn plane(uv: vec2<f32>) -> vec2<f32> {
    return (uv - vec2<f32>(0.5)) * frame.size / min(frame.size.x, frame.size.y);
}

fn unplane(q: vec2<f32>) -> vec2<f32> {
    return q * min(frame.size.x, frame.size.y) / frame.size + vec2<f32>(0.5);
}

fn ease_to(a: f32, b: f32, x: f32) -> f32 {
    let t = clamp((x - a) / (b - a), 0.0, 1.0);
    return t * t * (3.0 - 2.0 * t);
}

fn transition(uv: vec2<f32>, progress: f32) -> vec4<f32> {
    if (progress <= 0.0) {
        return from_at(uv);
    }
    if (progress >= 1.0) {
        return to_at(uv);
    }
    let late = progress >= 0.5;
    let line = 0.005;
    // How tall and how wide the lit part of the tube is, as shares.
    let shut = ease_to(0.0, 0.36, progress);
    let woke = ease_to(0.56, 0.98, progress);
    let tall = mix(line, 1.0, select((1.0 - shut) * (1.0 - shut), woke * sqrt(woke), late));
    let wide = max(select(1.0 - ease_to(0.32, 0.48, progress), ease_to(0.51, 0.61, progress), late), 0.004);
    let c = uv - vec2<f32>(0.5);
    let at = c / vec2<f32>(wide, tall) + vec2<f32>(0.5);
    let burn = pow(1.0 - (tall - line) / (1.0 - line), 3.0);
    let power = params.glow / 100.0;

    let unit = frame.size / min(frame.size.x, frame.size.y);
    let past = max(abs(c) - vec2<f32>(wide, tall) * 0.5, vec2<f32>(0.0)) * unit;
    let away = length(past);
    let pixel = 1.0 / min(frame.size.x, frame.size.y);
    let there = 1.0 - smoothstep(0.0, pixel, away);
    let shot = select(from_at(clamp(at, vec2<f32>(0.0), vec2<f32>(1.0))), to_at(clamp(at, vec2<f32>(0.0), vec2<f32>(1.0))), late);
    // The beam packs the same light into less glass.
    let white = vec3<f32>(0.86, 0.95, 1.0);
    let rows = 0.5 + 0.5 * cos(uv.y * unit.y * 6.2831853 * 150.0);
    let scan = 1.0 - 0.3 * rows * smoothstep(0.0, 0.25, burn);
    let picture = mix(shot.rgb * (1.0 + 1.6 * burn) * scan, white, smoothstep(0.35, 1.0, burn) * 0.92);
    // Light around the line, gone while the picture fills the tube, with a
    // last glimmer of the dot at the moment of the cut.
    let faint = smoothstep(0.004, 0.2, wide) * 0.8 + 0.2;
    let halo = (exp(-away * 60.0) * 0.6 + exp(-away * 14.0) * 0.16) * burn * faint * power;
    let dark = vec3<f32>(0.0015, 0.0018, 0.0022);
    let glass = dark + vec3<f32>(0.35, 0.65, 1.0) * halo;
    let tint = picture + white * halo * 0.4;
    return vec4<f32>(mix(glass, tint, there), mix(1.0, shot.a, there));
}
