struct Params { amount: f32, speed: f32, size: f32 }

// Fireworks, in light. Three launchers fire in turn on a clock that starts
// with the clip. A shot is a rocket climbing to a place of its own, then a
// shell: two rings of spokes, a spark on each, thrown out fast and slowed
// by the air, drooping as they fade, with a tail back towards the middle.
// Only the spoke the pixel lies in is worked out, so a shell of forty
// sparks costs two.

/// One ring of a shell, `d` from its middle, `age` 0..1 through its life.
fn ring(d: vec2<f32>, age: f32, spokes: f32, reach: f32, seed: f32) -> f32 {
    let far = length(d);
    let turn = (atan2(d.y, d.x) / 6.2832 + 0.5) * spokes + hash(vec2<f32>(spokes, 1.0), seed);
    let spoke = floor(turn);
    // the last spoke is the first: the ring closes
    let id = vec2<f32>(spoke - spokes * floor(spoke / spokes), spokes);
    let thrown = reach * (0.62 + 0.38 * hash(id, seed + 1.0)) * (1.0 - pow(1.0 - age, 3.0));
    let aside = (turn - spoke - 0.35 - 0.3 * hash(id, seed + 2.0)) * 6.2832 / spokes * far;
    let behind = thrown - far;
    let size = reach * 0.022 * (1.0 - 0.5 * age);
    let head = exp(-(behind * behind + aside * aside) / (size * size));
    let halo = exp(-(behind * behind + aside * aside) / (size * size * 14.0)) * 0.16;
    let tail = step(0.0, behind) * exp(-max(behind, 0.0) / (reach * 0.13)) * exp(-aside * aside / (size * size * 0.3)) * 0.5;
    let crackle = 0.7 + 0.3 * sin(age * 90.0 + hash(id, seed + 3.0) * 6.2832);
    return (head * 2.6 + halo + tail) * mix(1.0, crackle, smoothstep(0.4, 0.8, age));
}

fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    let aspect = frame.size.x / max(frame.size.y, 1.0);
    let p = vec2<f32>(uv.x * aspect, uv.y);
    let clock = frame.clip_time * (0.25 + params.speed / 100.0 * 0.5);
    var colours = array<vec3<f32>, 6>(
        vec3<f32>(1.0, 0.16, 0.12),
        vec3<f32>(1.0, 0.6, 0.12),
        vec3<f32>(0.2, 0.55, 1.0),
        vec3<f32>(0.25, 1.0, 0.35),
        vec3<f32>(0.85, 0.25, 1.0),
        vec3<f32>(1.0, 0.82, 0.55),
    );
    var light = vec3<f32>(0.0);
    for (var i = 0; i < 3; i++) {
        let n = f32(i);
        let turn = clock + n * 0.37 + 0.12;
        let shot = floor(turn);
        let life = turn - shot;
        let key = vec2<f32>(shot + 1.0, n + 1.0);
        let place = vec2<f32>(aspect * (0.2 + 0.6 * hash(key, 231.0)), 0.16 + 0.3 * hash(key, 233.0));
        let reach = (0.22 + 0.12 * hash(key, 235.0)) * (0.55 + 0.9 * params.size / 100.0) * min(aspect + 0.3, 1.0);
        let pick = min(i32(hash(key, 237.0) * 6.0), 5);
        if (life < 0.25) {
            // the climb, slowing as it nears its place
            let left = 1.0 - life / 0.25;
            let head = mix(place.y, 1.05, left * left);
            let below = p.y - head;
            let wide = (p.x - place.x) / 0.0028;
            light += vec3<f32>(1.0, 0.66, 0.3) * exp(-wide * wide) * step(0.0, below) * exp(-max(below, 0.0) * 16.0) * 1.4;
        } else {
            let age = (life - 0.25) / 0.75;
            let d = p - place - vec2<f32>(0.0, age * age * 0.16);
            let fade_out = (1.0 - age) * (1.0 - age);
            let burst = colours[pick] * ring(d, age, 24.0, reach, 241.0 + key.x)
                + colours[(pick + 2) % 6] * ring(d, age, 15.0, reach * 0.58, 251.0 + key.x);
            let near = exp(-dot(d, d) / (reach * reach * 1.6));
            let blaze = exp(-age * 16.0);
            light += (burst * 1.7 + colours[pick] * near * 0.08 + vec3<f32>(1.0, 0.9, 0.75) * near * blaze) * fade_out;
        }
    }
    return vec4<f32>(c.rgb * (1.0 - 0.35 * k) + light * min(k * 1.6, 1.4), c.a);
}
