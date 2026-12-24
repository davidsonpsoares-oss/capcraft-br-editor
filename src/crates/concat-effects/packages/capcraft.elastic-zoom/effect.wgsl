struct Params { bounce: f32, shake: f32 }

// Elastic Zoom: the outgoing shot is rushed at, ever faster. At the cut the
// incoming one swings past its size and back like a spring, trembling as
// it lands. Eight samples along the zoom smear the picture by its speed.

// Past its edge a picture carries on as its own reflection.
fn folded(uv: vec2<f32>) -> vec2<f32> {
    return vec2<f32>(1.0) - abs(fract(uv * 0.5) * 2.0 - vec2<f32>(1.0));
}

// The size of the picture on screen at a moment of the cut.
fn size_at(p: f32) -> f32 {
    let cut = 0.42;
    if (p < cut) {
        let t = clamp(p / cut, 0.0, 1.0);
        return 1.0 - 0.06 * sin(3.14159265 * min(t * 2.0, 1.0)) + 1.5 * t * t * t * t;
    }
    let t = clamp((p - cut) / (1.0 - cut), 0.0, 1.0);
    let spring = exp(-3.4 * t) * cos(t * 15.0) * (1.0 - t);
    let plain = pow(1.0 - t, 4.0);
    return 1.0 - mix(plain, spring, params.bounce / 100.0) * 0.42;
}

fn transition(uv: vec2<f32>, progress: f32) -> vec4<f32> {
    if (progress <= 0.0) {
        return from_at(uv);
    }
    if (progress >= 1.0) {
        return to_at(uv);
    }
    let cut = 0.42;
    let landed = progress >= cut;
    let size = size_at(progress);
    let span = 0.018;
    let before = select(size_at(progress - span), size, landed && progress - span < cut);
    let after = select(size_at(progress + span), size, !landed && progress + span >= cut);
    let speed = (after - before) / max(size, 0.1);
    // The tremble starts at the cut and dies away.
    let t = clamp((progress - cut) / (1.0 - cut), 0.0, 1.0);
    let force = select(0.0, exp(-5.0 * t) * (1.0 - t), landed) * params.shake / 100.0;
    let jolt = vec2<f32>(sin(t * 71.0 + 1.0), sin(t * 57.0 + 2.0)) * 0.05 * force
        * min(frame.size.x, frame.size.y) / frame.size;
    let tilt = sin(t * 43.0) * 0.05 * force;
    let c = (uv - vec2<f32>(0.5)) * frame.size;
    let leaned = vec2<f32>(c.x * cos(tilt) - c.y * sin(tilt), c.x * sin(tilt) + c.y * cos(tilt)) / frame.size;

    let smear = clamp(abs(speed) * 1.3, 0.0, 0.5);
    let jitter = hash(floor(uv * frame.size), 71.0);
    var sum = vec4<f32>(0.0);
    for (var i = 0; i < 8; i++) {
        let k = (f32(i) + jitter) / 8.0 - 0.5;
        let at = folded(vec2<f32>(0.5) + (leaned + jolt) / size * (1.0 + smear * k));
        if (landed) {
            sum += to_at(at);
        } else {
            sum += from_at(at);
        }
    }
    return sum / 8.0;
}
