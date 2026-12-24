struct Params { size: f32, glow: f32 }

// Hexagons: the frame is a honeycomb. A wave runs out from the middle; as it
// reaches a tile the tile's rim lights up, it turns over about its upright
// axis and lands showing the incoming shot, and its rim goes out.

// The frame measured from its middle, its shorter side one unit long, so a
// shape keeps its form upright, square or wide.
fn plane(uv: vec2<f32>) -> vec2<f32> {
    return (uv - vec2<f32>(0.5)) * frame.size / min(frame.size.x, frame.size.y);
}

fn unplane(q: vec2<f32>) -> vec2<f32> {
    return q * min(frame.size.x, frame.size.y) / frame.size + vec2<f32>(0.5);
}

fn transition(uv: vec2<f32>, progress: f32) -> vec4<f32> {
    if (progress <= 0.0) {
        return from_at(uv);
    }
    if (progress >= 1.0) {
        return to_at(uv);
    }
    let q = plane(uv);
    let cell = max(params.size, 1.0) / 100.0;
    // Two brick grids of rectangles; the nearer middle is the tile's.
    let pitch = vec2<f32>(1.0, 1.7320508);
    let g = q / cell;
    let one = floor(g / pitch + vec2<f32>(0.5));
    let two = floor(g / pitch);
    let off_one = g - one * pitch;
    let off_two = g - (two + vec2<f32>(0.5)) * pitch;
    let first = dot(off_one, off_one) < dot(off_two, off_two);
    let off = select(off_two, off_one, first);
    let name = select(two * 2.0 + vec2<f32>(1.0), one * 2.0, first);
    let middle = (g - off) * cell;

    let reach = length(plane(vec2<f32>(1.0))) + cell;
    let late = (length(middle) / reach * 0.8 + hash(name + vec2<f32>(300.0), 101.0) * 0.2) * 0.62;
    let t = clamp((progress - late) / 0.38, 0.0, 1.0);
    let ease = t * t * (3.0 - 2.0 * t);
    let c = cos(ease * 3.14159265);
    let s = sin(ease * 3.14159265);
    let thin = max(abs(c), 0.02);
    // On the turning tile: across it, stretched back by how far it is
    // turned, and a little smaller while it is up.
    let up = 1.0 - 0.12 * s;
    let on = vec2<f32>(off.x / thin, off.y) / up;
    let h = max(dot(abs(on), vec2<f32>(0.5, 0.8660254)), abs(on.x));
    let soft = 1.0 / (cell * min(frame.size.x, frame.size.y));
    let there = select(smoothstep(0.5 + soft, 0.5 - soft, h), 1.0, s <= 0.001);
    let at = unplane(middle + on * cell * mix(1.0, up, s));
    let late_side = c < 0.0;
    let shot = select(from_at(at), to_at(at), late_side);
    let accent = mix(vec3<f32>(0.02, 0.55, 1.0), vec3<f32>(0.5, 0.12, 1.0), smoothstep(0.0, 1.0, length(middle) / reach));
    let power = params.glow / 100.0;
    let lit = smoothstep(0.0, 0.25, t) * (1.0 - smoothstep(0.6, 1.0, t));
    let rim = smoothstep(0.5 - 0.05 - soft, 0.5, h) * lit;
    let bloom = smoothstep(0.2, 0.5, h) * lit;
    let body = shot.rgb * (1.0 - 0.55 * s) + accent * (rim * 1.5 + bloom * bloom * 0.35 + 0.06 * s) * power;
    // Between the tiles while they turn: dark, with the light of the rims.
    let gap = vec3<f32>(0.004, 0.006, 0.012) + accent * 0.1 * power * lit;
    return mix(vec4<f32>(gap, 1.0), vec4<f32>(body, shot.a), there);
}
