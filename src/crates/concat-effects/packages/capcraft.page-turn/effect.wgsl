struct Params { direction: f32, curl: f32 }

// Page Turn: the outgoing shot is a sheet rolling over a cylinder that
// travels from a lower corner to the far side. Every pixel looks down on
// the cylinder and finds the topmost layer of the sheet over it: the back
// of the page coming over, the front climbing the roll, or nothing, where
// the incoming shot lies in the roll's shadow.

// The frame measured from its middle, its shorter side one unit long, so a
// shape keeps its form upright, square or wide.
fn plane(uv: vec2<f32>) -> vec2<f32> {
    return (uv - vec2<f32>(0.5)) * frame.size / min(frame.size.x, frame.size.y);
}

fn unplane(q: vec2<f32>) -> vec2<f32> {
    return q * min(frame.size.x, frame.size.y) / frame.size + vec2<f32>(0.5);
}

// How far a point lies off the sheet, 0 on it.
fn off_sheet(q: vec2<f32>, half_frame: vec2<f32>) -> f32 {
    return length(max(abs(q) - half_frame, vec2<f32>(0.0)));
}

fn transition(uv: vec2<f32>, progress: f32) -> vec4<f32> {
    if (progress <= 0.0) {
        return from_at(uv);
    }
    if (progress >= 1.0) {
        return to_at(uv);
    }
    let side = select(1.0, -1.0, params.direction > 0.5);
    let q = plane(uv);
    let half_frame = plane(vec2<f32>(1.0));
    // The way the roll faces: away from the corner it picked up, turning
    // square to the frame as the page goes over.
    let ease = mix(progress, progress * progress * (3.0 - 2.0 * progress), 0.45);
    let lean = mix(0.75, 0.12, ease);
    let dir = vec2<f32>(side * cos(lean), sin(lean));
    let across = dot(abs(dir), half_frame);
    let radius = mix(0.05, 0.24, params.curl / 100.0);
    let spill = 0.18;
    let axis = mix(across + 0.001, -across - radius - spill, ease);
    let d = dot(q, dir) - axis;
    let pi = 3.14159265;
    let soft = 0.75 / min(frame.size.x, frame.size.y);

    // The incoming shot, dimmed beside the roll.
    let below = to_at(uv);
    let shade = 1.0 - smoothstep(0.0, spill, max(d - radius, 0.0));
    let lit = smoothstep(0.0, 0.06, progress);
    var out = vec4<f32>(below.rgb * (1.0 - 0.6 * shade * shade * lit), below.a);
    if (d >= radius) {
        return out;
    }
    let turn = asin(clamp(d / radius, 0.0, 1.0));
    // The front of the sheet: flat behind the axis, climbing past it.
    let front_at = q + dir * (select(d, radius * turn, d > 0.0) - d);
    let front_off = off_sheet(front_at, half_frame);
    // The back of it, over the top of the roll and lying down behind.
    let over = select(radius * pi - d, radius * (pi - turn), d > 0.0);
    let back_at = q + dir * (over - d);
    let back_off = off_sheet(back_at, half_frame);
    if (front_off <= soft) {
        let c = from_at(unplane(front_at));
        let climb = 1.0 - 0.55 * smoothstep(0.0, 1.0, max(d, 0.0) / radius);
        let under_flap = 1.0 - 0.5 * (1.0 - smoothstep(0.0, 0.1, back_off)) * lit;
        out = vec4<f32>(c.rgb * climb * under_flap, c.a);
    }
    let on_back = 1.0 - smoothstep(0.0, soft * 2.0, back_off);
    if (on_back > 0.0) {
        let c = from_at(unplane(back_at));
        // White stock with the print showing faintly through, and a sheen
        // where the roll bends towards the light.
        let bend = clamp((d + radius * 0.5) / (radius * 1.5), 0.0, 1.0);
        let sheen = 1.0 + 0.25 * exp(-pow((bend - 0.35) * 5.0, 2.0)) - 0.55 * bend * bend;
        let stock = mix(vec3<f32>(0.74, 0.73, 0.7), c.rgb, 0.16) * sheen;
        out = mix(out, vec4<f32>(stock, c.a), on_back);
    }
    return out;
}
