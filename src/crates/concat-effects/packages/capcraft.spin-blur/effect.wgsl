struct Params { angle: f32, direction: f32 }

// Spin Blur: one turn shared by both shots. The outgoing one speeds up from
// rest and the incoming one carries the turn on and slows to a stop. Ten
// samples along the arc smear the picture by how fast it is turning, and a
// slight push in at the fastest moment hides the corners.

// Past its edge a picture carries on as its own reflection.
fn folded(uv: vec2<f32>) -> vec2<f32> {
    return vec2<f32>(1.0) - abs(fract(uv * 0.5) * 2.0 - vec2<f32>(1.0));
}

fn turn_at(p: f32) -> f32 {
    let t = clamp(p, 0.0, 1.0);
    let rise = 8.0 * t * t * t * t;
    let rest = 1.0 - t;
    return select(1.0 - 8.0 * rest * rest * rest * rest, rise, t < 0.5);
}

fn transition(uv: vec2<f32>, progress: f32) -> vec4<f32> {
    if (progress <= 0.0) {
        return from_at(uv);
    }
    if (progress >= 1.0) {
        return to_at(uv);
    }
    let whole = radians(params.angle) * select(-1.0, 1.0, params.direction > 0.5);
    let done = turn_at(progress);
    let late = progress >= 0.5;
    let angle = whole * select(done, done - 1.0, late);
    let speed = whole * (turn_at(progress + 0.02) - turn_at(progress - 0.02));
    let bell = sin(3.14159265 * progress);
    let grow = 1.0 + 0.45 * bell * bell * bell;
    let c = (uv - vec2<f32>(0.5)) * frame.size / grow;
    let smear = clamp(speed * 1.5, -0.9, 0.9);
    let jitter = hash(floor(uv * frame.size), 81.0);
    var sum = vec4<f32>(0.0);
    for (var i = 0; i < 10; i++) {
        let a = angle + smear * ((f32(i) + jitter) / 10.0 - 0.5);
        let co = cos(a);
        let si = sin(a);
        let at = folded(vec2<f32>(c.x * co - c.y * si, c.x * si + c.y * co) / frame.size + vec2<f32>(0.5));
        if (late) {
            sum += to_at(at);
        } else {
            sum += from_at(at);
        }
    }
    return sum / 10.0;
}
