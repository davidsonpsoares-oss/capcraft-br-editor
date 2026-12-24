struct Params { amount: f32, speed: f32, spot: f32 }

// Speed lines. The turn about the middle is cut into slices, and in some a
// white wedge runs in from beyond the edge to a point of its own, wide
// outside and sharp within; two sizes of slice are laid over each other and
// drawn afresh several times a second. The middle is left clear as far as
// the knob says, and the outside is darkened so the lines read on white.

/// The wedges of one size: `slices` round the turn.
fn wedges(turn: f32, far: f32, slices: f32, clear: f32, draw: f32) -> f32 {
    let at = turn * slices;
    let slice = floor(at);
    let id = vec2<f32>(slice, slices);
    let kept = step(hash(id, draw), 0.3 + 0.45 * params.amount / 100.0);
    let tip = clear + 0.42 * hash(id, draw + 1.0);
    let wide = (0.12 + 0.36 * hash(id, draw + 2.0)) * smoothstep(tip, tip + 0.75, far);
    let aside = abs(at - slice - 0.5);
    // a pixel, in slices, at this distance from the middle
    let px = clamp(slices / (6.2832 * max(far, 0.05) * frame.size.y), 0.01, 0.5);
    return (1.0 - smoothstep(wide, wide + px, aside)) * kept * smoothstep(tip, tip + 0.05, far);
}

fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = min(params.amount / 100.0 * 1.6, 1.0);
    let aspect = frame.size.x / max(frame.size.y, 1.0);
    let d = (uv - vec2<f32>(0.5)) * vec2<f32>(aspect, 1.0);
    // 1 at the corners of any shape of frame
    let far = length(d) / (0.5 * length(vec2<f32>(aspect, 1.0)));
    let turn = min(atan2(d.y, d.x) / 6.2832 + 0.5, 0.99999);
    let draw = 301.0 + floor(frame.time * (4.0 + params.speed / 100.0 * 14.0)) * 5.0;
    let clear = 0.12 + params.spot / 100.0 * 0.5;
    let lines = max(wedges(turn, far, 62.0, clear, draw), wedges(turn, far, 150.0, clear * 0.92, draw + 2.5));
    let shade = 1.0 - 0.35 * smoothstep(clear, 1.1, far) * k;
    return vec4<f32>(mix(c.rgb * shade, vec3<f32>(1.0), lines * k * 0.96), c.a);
}
