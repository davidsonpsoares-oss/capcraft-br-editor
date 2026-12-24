struct Params { direction: f32, blur: f32 }

// Camera Rush: a tall strip of four frames - the outgoing shot, its
// reflection, the incoming one's, and the incoming shot - runs past the
// camera. It winds up, flies and overshoots, then settles; the blur along
// the way is as long as the strip is fast.

fn travel(p: f32) -> f32 {
    let t = clamp(p, 0.0, 1.0);
    // The wind-up and the overshoot, each gone at both ends.
    let start = -0.07 * sin(3.14159265 * clamp(t / 0.3, 0.0, 1.0)) * (1.0 - clamp(t / 0.3, 0.0, 1.0));
    let u = clamp((t - 0.72) / 0.28, 0.0, 1.0);
    let settle = 0.1 * sin(6.2831853 * u) * (1.0 - u) * (1.0 - u);
    let run = clamp((t - 0.06) / 0.74, 0.0, 1.0);
    return 3.0 * run * run * run * (run * (run * 6.0 - 15.0) + 10.0) + start + settle;
}

fn strip(x: f32, y: f32) -> vec4<f32> {
    let tile = floor(y);
    let v = y - tile;
    let step_of = i32(tile);
    // Frames 0 and 3 are the shots themselves; their neighbours are turned
    // over, so each picture runs on across its edge.
    if (step_of < 2) {
        return from_at(vec2<f32>(x, select(v, 1.0 - v, abs(step_of) % 2 == 1)));
    }
    return to_at(vec2<f32>(x, select(v, 1.0 - v, step_of % 2 == 0)));
}

fn transition(uv: vec2<f32>, progress: f32) -> vec4<f32> {
    if (progress <= 0.0) {
        return from_at(uv);
    }
    if (progress >= 1.0) {
        return to_at(uv);
    }
    let way = select(1.0, -1.0, params.direction > 0.5);
    let y = select(1.0 - uv.y, uv.y, way > 0.0);
    let here = travel(progress);
    let speed = travel(progress + 0.012) - travel(progress - 0.012);
    let reach = speed * 1.6 * params.blur / 100.0;
    // Mirrored in, mirrored out: the strip is always read the one way up.
    let upright = way > 0.0;
    var sum = vec4<f32>(0.0);
    if (abs(reach) * frame.size.y < 1.0) {
        return strip_way(uv.x, y + here, upright);
    }
    // A pixel's own share of a step keeps ten samples from banding.
    let jitter = hash(floor(uv * frame.size), 61.0);
    for (var i = 0; i < 10; i++) {
        let k = (f32(i) + 0.2 + jitter * 0.6) / 10.0 - 0.5;
        sum += strip_way(uv.x, y + here + reach * k, upright);
    }
    return sum / 10.0;
}

fn strip_way(x: f32, y: f32, upright: bool) -> vec4<f32> {
    if (upright) {
        return strip(x, y);
    }
    let tile = floor(y);
    return strip(x, tile + 1.0 - (y - tile));
}
