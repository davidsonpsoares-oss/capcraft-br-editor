struct Params { amount: f32, speed: f32, size: f32 }

// Bokeh. Three layers of large cells drift slowly over the frame, and in
// some of them a light so far out of focus that it is a flat disc, a little
// brighter at its rim as a lens draws it. Each breathes on its own time and
// takes one of five warm colours. The discs are light: screened on.

/// One layer of discs, `rows` down the frame.
fn discs(p: vec2<f32>, rows: f32, soft: f32, seed: f32) -> vec3<f32> {
    let row = floor(p.y * rows);
    let at = vec2<f32>(p.x * rows + hash(vec2<f32>(row, 0.5), seed) * 3.0, p.y * rows);
    let cell = floor(at);
    if (hash(cell, seed + 1.0) >= 0.3 + 0.35 * params.amount / 100.0) {
        return vec3<f32>(0.0);
    }
    let phase = hash(cell, seed + 2.0) * 6.2832;
    let r = (0.13 + 0.12 * hash(cell, seed + 3.0)) * (0.5 + params.size / 100.0);
    // as far from the middle as leaves the whole disc in its cell
    let room = max(0.47 - r, 0.0);
    let middle = vec2<f32>(0.5) + vec2<f32>(sin(frame.time * 0.31 + phase), cos(frame.time * 0.23 + phase * 2.0)) * room;
    let d = length(at - cell - middle) / r;
    let edge = clamp(soft + rows / (frame.size.y * r), 0.02, 0.5);
    let disc = (1.0 - smoothstep(1.0 - edge, 1.0, d)) * (0.55 + 0.45 * smoothstep(0.55, 1.0 - edge * 0.5, d));
    let breath = 0.45 + 0.55 * (0.5 + 0.5 * sin(frame.time * (0.5 + 0.7 * hash(cell, seed + 4.0)) + phase * 3.0));
    var colours = array<vec3<f32>, 5>(
        vec3<f32>(1.0, 0.72, 0.32),
        vec3<f32>(1.0, 0.52, 0.28),
        vec3<f32>(1.0, 0.86, 0.6),
        vec3<f32>(1.0, 0.42, 0.45),
        vec3<f32>(0.95, 0.62, 0.8),
    );
    return colours[min(i32(hash(cell, seed + 5.0) * 5.0), 4)] * disc * breath;
}

fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    let t = frame.time * params.speed / 100.0 * 0.12;
    let aspect = frame.size.x / max(frame.size.y, 1.0);
    let p = vec2<f32>(uv.x * aspect, uv.y);
    let light = discs(p + vec2<f32>(t * 0.4, t * 0.5), 7.0, 0.06, 181.0) * 0.55
        + discs(p + vec2<f32>(-t * 0.6, t * 0.8), 4.5, 0.1, 191.0) * 0.55
        + discs(p + vec2<f32>(t, t * 1.1), 2.6, 0.24, 201.0) * 0.4;
    let base = c.rgb * (1.0 - 0.12 * k);
    return vec4<f32>(screen(base, clamp(light * k * 1.35, vec3<f32>(0.0), vec3<f32>(0.95))), c.a);
}
