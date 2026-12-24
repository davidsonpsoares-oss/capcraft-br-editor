struct Params { amount: f32, speed: f32, size: f32 }

// Cherry petals. Three layers of cells slide down and across the frame, each
// column of cells a little out of step with the next; some cells hold a
// petal. A petal is a rounded leaf with a nick at its tip, darker at its
// foot; it turns in the frame and rolls about its length, narrowing to its
// edge and showing a paler back. The nearest layer is large and soft, as
// it is too close to be sharp.

/// One layer's petal at `p`: its colour, and how much of it covers.
fn petal(p: vec2<f32>, rows: f32, t: f32, soft: f32, seed: f32) -> vec4<f32> {
    let slid = vec2<f32>(p.x * rows - t * 0.45, p.y * rows);
    let column = floor(slid.x);
    let at = vec2<f32>(slid.x, slid.y - t + hash(vec2<f32>(column, 0.5), seed) * 5.0);
    let cell = floor(at);
    if (hash(cell, seed + 1.0) >= 0.12 + 0.5 * params.amount / 100.0) {
        return vec4<f32>(0.0);
    }
    let phase = hash(cell, seed + 2.0) * 6.2832;
    let rate = 0.7 + hash(cell, seed + 3.0);
    let sway = sin(frame.time * rate * 1.3 + phase) * 0.12;
    let middle = vec2<f32>(0.5 + sway, 0.42 + 0.16 * hash(cell, seed + 4.0));
    let turn = phase + sin(frame.time * rate + phase) * 1.2 + frame.time * 0.3 * rate;
    let roll = cos(frame.time * rate * 1.7 + phase * 2.0);
    let size = (0.13 + 0.06 * hash(cell, seed + 5.0)) * (0.55 + 0.9 * params.size / 100.0);
    let d = (at - cell - middle) / size;
    let along = d.x * cos(turn) + d.y * sin(turn);
    let across = (d.y * cos(turn) - d.x * sin(turn)) / (0.25 + 0.75 * abs(roll));
    // the outline: round, fuller towards the tip, nicked at its end
    let half = 0.66 * sqrt(max(1.0 - along * along, 0.0)) * (0.8 + 0.3 * along);
    let nick = 0.99 - 0.3 * max(1.0 - abs(across) / 0.24, 0.0);
    let edge = clamp(soft + rows / (frame.size.y * size), 0.02, 0.6);
    let ends = 1.0 - smoothstep(1.0 - edge, 1.0, abs(along));
    let cover = ends * (1.0 - smoothstep(-edge, edge * 0.5, abs(across) - half)) * (1.0 - smoothstep(-edge, edge * 0.5, along - nick));
    let front = mix(vec3<f32>(0.93, 0.5, 0.64), vec3<f32>(1.0, 0.83, 0.89), smoothstep(-0.9, 0.5, along));
    let vein = 1.0 - 0.07 * (1.0 - smoothstep(0.0, 0.12, abs(across)));
    let tone = mix(vec3<f32>(1.0, 0.9, 0.93), front, step(0.0, roll)) * vein * (0.8 + 0.2 * abs(roll));
    return vec4<f32>(tone, cover);
}

fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = min(params.amount / 100.0 * 2.0, 1.0);
    let t = frame.time * (0.15 + params.speed / 100.0 * 1.1);
    let aspect = frame.size.x / max(frame.size.y, 1.0);
    let p = vec2<f32>(uv.x * aspect, uv.y);
    let far = petal(p, 9.0, t * 1.2, 0.1, 71.0);
    let mid = petal(p + vec2<f32>(0.31, 0.0), 6.0, t, 0.02, 81.0);
    let near = petal(p + vec2<f32>(0.17, 0.0), 3.4, t * 0.9, 0.42, 91.0);
    var rgb = mix(c.rgb, far.rgb * 0.94, far.a * 0.85 * k);
    rgb = mix(rgb, mid.rgb, mid.a * k);
    rgb = mix(rgb, near.rgb, near.a * 0.8 * k);
    return vec4<f32>(rgb, c.a);
}
