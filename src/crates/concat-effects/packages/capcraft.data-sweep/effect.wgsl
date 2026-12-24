struct Params { direction: f32, length: f32 }

// Data Sweep: a front crosses the frame in thin lanes, each a little ahead
// of or behind its neighbours. In the stretch behind the front a lane's
// pixels are sorted: six are read along it, three from each shot, put in
// order of brightness and drawn out into a smooth streak.
fn transition(uv: vec2<f32>, progress: f32) -> vec4<f32> {
    if (progress <= 0.0) {
        return from_at(uv);
    }
    if (progress >= 1.0) {
        return to_at(uv);
    }
    let pick = i32(round(params.direction));
    let along_x = pick < 2;
    let backwards = pick == 1 || pick == 3;
    var s = select(uv.y, uv.x, along_x);
    s = select(s, 1.0 - s, backwards);
    let across = select(uv.x, uv.y, along_x);
    let wide = select(frame.size.x, frame.size.y, along_x) / min(frame.size.x, frame.size.y);

    // Thin lanes gathered in bundles of three sizes.
    let lane = floor(across * wide * 240.0);
    let lead = hash(vec2<f32>(lane, 1.0), 91.0) * 0.09
        + hash(vec2<f32>(floor(lane / 5.0), 2.0), 92.0) * 0.13
        + hash(vec2<f32>(floor(lane / 23.0), 3.0), 93.0) * 0.18;
    let zone = params.length / 100.0 * 1.1 * (0.45 + 0.55 * hash(vec2<f32>(floor(lane / 3.0), 4.0), 94.0))
        * smoothstep(0.0, 0.25, progress) * (1.0 - smoothstep(0.75, 1.0, progress)) + 0.002;
    let ease = mix(progress, progress * progress * (3.0 - 2.0 * progress), 0.4);
    let front = ease * 1.42 - 0.41 + lead;
    if (s >= front) {
        return from_at(uv);
    }
    if (s <= front - zone) {
        return to_at(uv);
    }
    let t = (s - (front - zone)) / zone;
    var streak: array<vec4<f32>, 6>;
    let cross = (lane + 0.5) / (wide * 240.0);
    for (var i = 0; i < 6; i++) {
        let read = clamp(front - zone + zone * (f32(i) + 0.5) / 6.0, 0.0, 1.0);
        let a = select(read, 1.0 - read, backwards);
        let at = select(vec2<f32>(cross, a), vec2<f32>(a, cross), along_x);
        if (i % 2 == 0) {
            streak[i] = to_at(at);
        } else {
            streak[i] = from_at(at);
        }
    }
    // Darkest first, brightest at the front.
    for (var i = 0; i < 5; i++) {
        for (var j = 0; j < 5 - i; j++) {
            if (luma(streak[j].rgb) > luma(streak[j + 1].rgb)) {
                let swap = streak[j];
                streak[j] = streak[j + 1];
                streak[j + 1] = swap;
            }
        }
    }
    let place = t * 5.0;
    let low = clamp(i32(floor(place)), 0, 4);
    let sorted = mix(streak[low], streak[low + 1], clamp(place - f32(low), 0.0, 1.0));
    // A hot line where the front is reading, brighter on some lanes.
    let hot = smoothstep(0.93, 1.0, t) * hash(vec2<f32>(lane, 5.0), 95.0) * smoothstep(0.01, 0.05, zone);
    let settle = smoothstep(0.0, 0.14, t);
    let shown = mix(to_at(uv), sorted, settle);
    return vec4<f32>(shown.rgb * (1.0 + 0.9 * hot) + vec3<f32>(0.05, 0.16, 0.2) * hot, shown.a);
}
