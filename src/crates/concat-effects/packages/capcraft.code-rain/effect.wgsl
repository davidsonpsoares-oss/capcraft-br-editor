struct Params { amount: f32, speed: f32, size: f32 }

// Code rain. The frame is cut into cells a little taller than wide, and each
// column runs a trail of signs down it at a pace of its own: a white head,
// then green fading behind. A sign is made up, not lettered: of eight
// strokes on a small grid, the cell's draw keeps some, and draws again every
// so often. The picture is dimmed to green and lights the signs over it.

/// How far `p` is from the stroke between `a` and `b`.
fn stroke(p: vec2<f32>, a: vec2<f32>, b: vec2<f32>) -> f32 {
    let ab = b - a;
    return length(p - a - ab * clamp(dot(p - a, ab) / dot(ab, ab), 0.0, 1.0));
}

/// How far `p`, 0..1 across its cell, is from the nearest stroke of a sign.
fn sign_at(p: vec2<f32>, cell: vec2<f32>, draw: f32) -> f32 {
    var strokes = array<vec4<f32>, 8>(
        vec4<f32>(0.22, 0.2, 0.78, 0.2),
        vec4<f32>(0.22, 0.48, 0.78, 0.48),
        vec4<f32>(0.22, 0.8, 0.78, 0.8),
        vec4<f32>(0.5, 0.2, 0.5, 0.8),
        vec4<f32>(0.24, 0.2, 0.24, 0.52),
        vec4<f32>(0.76, 0.2, 0.76, 0.8),
        vec4<f32>(0.74, 0.22, 0.26, 0.8),
        vec4<f32>(0.3, 0.5, 0.74, 0.8),
    );
    // one stroke always, so that no sign is blank
    let first = min(i32(hash(cell, draw) * 8.0), 7);
    var near = 1.0;
    for (var i = 0; i < 8; i++) {
        if (i == first || hash(cell + vec2<f32>(f32(i) * 131.0, 0.0), draw + 1.0) < 0.36) {
            near = min(near, stroke(p, strokes[i].xy, strokes[i].zw));
        }
    }
    return near;
}

fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    let aspect = frame.size.x / max(frame.size.y, 1.0);
    let rows = mix(52.0, 18.0, params.size / 100.0);
    let at = vec2<f32>(uv.x * aspect * rows * 1.25, uv.y * rows);
    let cell = floor(at);
    let column = vec2<f32>(cell.x, 0.5);
    let pace = (4.0 + 9.0 * hash(column, 271.0)) * (0.3 + 1.4 * params.speed / 100.0);
    let trail = 16.0 + 20.0 * hash(column, 273.0);
    // how many cells behind the column's head this one is, whole cells only
    let head = floor(frame.time * pace) + hash(column, 275.0) * 97.0;
    let round = rows + trail * 0.6;
    let gap = floor(head - cell.y);
    let behind = gap - round * floor(gap / round);
    let bright = max(1.0 - behind / trail, 0.0);
    let draw = 277.0 + floor(frame.time * (0.6 + 2.5 * hash(cell, 279.0)) + hash(cell, 281.0) * 7.0);
    let near = sign_at(at - cell, cell, draw);
    let px = clamp(rows / frame.size.y, 0.01, 0.15);
    let ink = 1.0 - smoothstep(0.055, 0.055 + px, near);
    let halo = exp(-near * 7.0) * 0.28;
    let lead = 1.0 - step(1.0, behind);
    let level = clamp(luma(c.rgb), 0.0, 1.0);
    let green = mix(vec3<f32>(0.05, 0.95, 0.35), vec3<f32>(0.82, 1.0, 0.88), lead * ink);
    let signs = green * (ink + halo) * bright * bright * (0.45 + 0.75 * level + 0.4 * lead);
    let under = mix(c.rgb, vec3<f32>(0.05, 0.6, 0.22) * level * (0.35 + 0.5 * level) + vec3<f32>(0.0, 0.02, 0.01), min(k * 1.5, 1.0) * 0.92);
    return vec4<f32>(screen(under, clamp(signs * min(k * 1.6, 1.0), vec3<f32>(0.0), vec3<f32>(0.98))), c.a);
}
