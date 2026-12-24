struct Params { fibre: f32 }

// Paper Tear: a ragged line runs down the outgoing shot. The rip runs
// down it first, then the two halves lean and slide away to the sides. Each
// half shows a rough strip of white paper at the tear and drops a shadow
// on the incoming shot underneath.

// The frame measured from its middle, its shorter side one unit long, so a
// shape keeps its form upright, square or wide.
fn plane(uv: vec2<f32>) -> vec2<f32> {
    return (uv - vec2<f32>(0.5)) * frame.size / min(frame.size.x, frame.size.y);
}

fn unplane(q: vec2<f32>) -> vec2<f32> {
    return q * min(frame.size.x, frame.size.y) / frame.size + vec2<f32>(0.5);
}

fn cloud(p: vec2<f32>, seed: f32) -> f32 {
    let i = floor(p);
    let f = p - i;
    let w = f * f * (3.0 - 2.0 * f);
    let top = mix(hash(i, seed), hash(i + vec2<f32>(1.0, 0.0), seed), w.x);
    let low = mix(hash(i + vec2<f32>(0.0, 1.0), seed), hash(i + vec2<f32>(1.0, 1.0), seed), w.x);
    return mix(top, low, w.y);
}

fn tear_line(v: f32) -> f32 {
    return (cloud(vec2<f32>(v * 2.6 + 4.0, 1.0), 21.0) - 0.5) * 0.3
        + (cloud(vec2<f32>(v * 11.0 + 4.0, 2.0), 22.0) - 0.5) * 0.07
        + (cloud(vec2<f32>(v * 48.0 + 4.0, 3.0), 23.0) - 0.5) * 0.018;
}

fn transition(uv: vec2<f32>, progress: f32) -> vec4<f32> {
    if (progress <= 0.0) {
        return from_at(uv);
    }
    if (progress >= 1.0) {
        return to_at(uv);
    }
    let q = plane(uv);
    let far = plane(vec2<f32>(1.0)).x + 0.4;
    // The rip runs down the sheet first; above its tip the halves lean
    // apart like two stiff cards, and once it is through they are gone.
    let foot = plane(vec2<f32>(1.0)).y;
    let tip = mix(-foot - 0.05, foot + 0.55, clamp(progress / 0.4, 0.0, 1.0));
    let away = clamp((progress - 0.25) / 0.75, 0.0, 1.0);
    let lean = 0.05 * smoothstep(0.0, 0.15, progress) + 0.6 * away * away;
    let above = max(tip - q.y, 0.0);
    let gone = lean * above + away * away * (0.55 + 0.45 * away) * far;
    let torn = smoothstep(0.0, 0.03, gone);
    let sway = lean * smoothstep(0.0, 0.5, above);
    let stiff = 1.0 / sqrt(1.0 + sway * sway);
    let left_at = vec2<f32>((q.x + gone) * stiff, (q.y + 0.6 * sway * q.x) * stiff);
    let right_at = vec2<f32>((q.x - gone) * stiff, (q.y - 0.6 * sway * q.x) * stiff);
    let left_gap = left_at.x - tear_line(left_at.y);
    let right_gap = tear_line(right_at.y) - right_at.x;
    let rough = 0.35 + 0.9 * cloud(vec2<f32>(left_at.y * 30.0 + 40.0, 5.0), 24.0);
    let rough_too = 0.2 + 0.9 * cloud(vec2<f32>(right_at.y * 24.0 + 40.0, 6.0), 25.0);
    let strip = params.fibre / 100.0 * 0.085 * torn;
    let soft = 0.75 / min(frame.size.x, frame.size.y);

    let under = to_at(uv);
    // Both halves shade what lies just past their torn edges.
    let near = min(max(left_gap, 0.0), max(right_gap, 0.0));
    let shadow = 1.0 - smoothstep(0.0, 0.16, near);
    var out = vec4<f32>(under.rgb * (1.0 - 0.6 * shadow * shadow), under.a);

    let grain = 0.86 + 0.14 * cloud(q * 90.0 + vec2<f32>(200.0), 26.0);
    let left_on = smoothstep(soft, -soft, left_gap);
    let right_on = select(smoothstep(soft, -soft, right_gap), 1.0, gone <= 0.0);
    if (right_on > 0.0) {
        let c = from_at(unplane(right_at));
        let bare = smoothstep(-soft, soft, right_gap + strip * rough_too * 0.55) * torn;
        // The sheet lifts a little and catches light as it goes.
        let body = mix(c.rgb * (1.0 - 0.18 * torn * smoothstep(-0.3, 0.0, right_gap)), vec3<f32>(0.78, 0.76, 0.71) * grain, bare);
        out = mix(out, vec4<f32>(body, c.a), right_on);
    }
    if (left_on > 0.0 && gone > 0.0) {
        let c = from_at(unplane(left_at));
        let bare = smoothstep(-soft, soft, left_gap + strip * rough) * torn;
        let body = mix(c.rgb * (1.0 - 0.18 * torn * smoothstep(-0.3, 0.0, left_gap)), vec3<f32>(0.9, 0.88, 0.84) * grain, bare);
        out = mix(out, vec4<f32>(body, c.a), left_on);
    }
    return out;
}
