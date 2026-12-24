struct Params { palette: f32, direction: f32 }

// Color Stripes: the frame is cut into slanted lanes, and down each one runs
// a train of four coloured ribbons with the incoming shot behind them. The
// lanes start at their own moments, and every ribbon drops a thin shadow on
// the one ahead of it.

// The frame measured from its middle, its shorter side one unit long, so a
// shape keeps its form upright, square or wide.
fn plane(uv: vec2<f32>) -> vec2<f32> {
    return (uv - vec2<f32>(0.5)) * frame.size / min(frame.size.x, frame.size.y);
}

fn unplane(q: vec2<f32>) -> vec2<f32> {
    return q * min(frame.size.x, frame.size.y) / frame.size + vec2<f32>(0.5);
}

fn paint(which: i32, step_in: i32) -> vec3<f32> {
    var warm = array<vec3<f32>, 4>(vec3<f32>(1.0, 0.78, 0.3), vec3<f32>(1.0, 0.48, 0.25), vec3<f32>(0.93, 0.22, 0.38), vec3<f32>(0.42, 0.16, 0.5));
    if (which == 1) {
        warm = array<vec3<f32>, 4>(vec3<f32>(0.1, 0.98, 0.92), vec3<f32>(0.98, 0.95, 0.15), vec3<f32>(1.0, 0.16, 0.62), vec3<f32>(0.4, 0.14, 0.98));
    } else if (which == 2) {
        warm = array<vec3<f32>, 4>(vec3<f32>(0.86, 0.97, 0.95), vec3<f32>(0.3, 0.82, 0.82), vec3<f32>(0.1, 0.5, 0.78), vec3<f32>(0.06, 0.2, 0.44));
    } else if (which == 3) {
        warm = array<vec3<f32>, 4>(vec3<f32>(1.0, 0.9, 0.74), vec3<f32>(1.0, 0.76, 0.78), vec3<f32>(0.78, 0.74, 0.96), vec3<f32>(0.66, 0.88, 0.9));
    }
    return from_display(warm[step_in]);
}

fn transition(uv: vec2<f32>, progress: f32) -> vec4<f32> {
    if (progress <= 0.0) {
        return from_at(uv);
    }
    if (progress >= 1.0) {
        return to_at(uv);
    }
    let side = select(1.0, -1.0, params.direction > 0.5);
    let q = plane(uv) * vec2<f32>(side, 1.0);
    let half_frame = plane(vec2<f32>(1.0));
    let dir = normalize(vec2<f32>(1.0, -0.62));
    let reach = dot(abs(dir), half_frame);
    let s = dot(q, dir);
    let tall = dot(abs(dir.yx), half_frame);
    let lane_at = (dot(q, vec2<f32>(-dir.y, dir.x)) / tall * 0.5 + 0.5) * 7.0;
    let lane = clamp(floor(lane_at), 0.0, 6.0);
    let late = hash(vec2<f32>(lane, 1.0), 111.0) * 0.24;
    let soft = 0.75 / min(frame.size.x, frame.size.y);

    // The front runs first and each ribbon's tail follows it.
    let shift = progress * progress * (3.0 - 2.0 * progress) * 0.03;
    var out = from_at(unplane((q + dir * -shift) * vec2<f32>(side, 1.0)));
    for (var i = 0; i < 5; i++) {
        let start = late + f32(i) * 0.085;
        let t = clamp((progress - start) / 0.42, 0.0, 1.0);
        let eased = t * t * (3.0 - 2.0 * t);
        let front = mix(-reach - 0.1, reach + 0.1, eased);
        let ahead = s - front;
        if (t <= 0.0) {
            continue;
        }
        let shadow = (1.0 - smoothstep(0.0, 0.07, ahead)) * 0.35;
        out = vec4<f32>(out.rgb * (1.0 - shadow), out.a);
        let on = smoothstep(soft, -soft, ahead);
        if (i < 4) {
            // A ribbon is a little deeper along one side of its lane.
            let fold = 1.0 - 0.16 * smoothstep(0.7, 1.0, lane_at - lane);
            out = mix(out, vec4<f32>(paint(i32(round(params.palette)), i) * fold, 1.0), on);
        } else {
            out = mix(out, to_at(uv), on);
        }
    }
    return out;
}
