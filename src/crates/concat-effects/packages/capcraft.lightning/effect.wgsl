struct Params { amount: f32, speed: f32 }

// Lightning, in light. The scene is dimmed and cooled as a storm dims it,
// and at every turn of a clock that starts with the clip a bolt falls: a
// line down the frame bent by noise of four sizes, with two forks leaving
// it, there for a blink and a second, weaker blink. Its flash lifts the
// picture itself, brightest near the bolt.

/// Noise along a line, -1..1, bent sharply as a bolt is.
fn jag(y: f32, seed: f32) -> f32 {
    let cell = floor(y);
    return mix(hash(vec2<f32>(cell, 1.0), seed), hash(vec2<f32>(cell + 1.0, 1.0), seed), y - cell) * 2.0 - 1.0;
}

/// Where a bolt stands across the frame at height `y`, from its middle.
fn path(y: f32, seed: f32) -> f32 {
    return jag(y * 3.0, seed) * 0.11 + jag(y * 8.0, seed + 1.0) * 0.045
        + jag(y * 19.0, seed + 2.0) * 0.018 + jag(y * 43.0, seed + 3.0) * 0.008;
}

/// The light of a channel `d` away and `w` wide.
fn channel(d: f32, w: f32) -> f32 {
    return (1.0 - smoothstep(w * 0.5, w, d)) * 5.0 + exp(-d / (w * 4.0)) * 0.9 + exp(-d * 9.0) * 0.12;
}

fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    let period = mix(4.5, 1.1, params.speed / 100.0);
    // the first strike a third of a second in
    let clock = frame.clip_time + period - 0.3;
    let strike = floor(clock / period);
    let since = clock - strike * period;
    let blink = exp(-since * 13.0) + 0.55 * exp(-max(since - 0.16, 0.0) * 8.0) * step(0.16, since);
    let aspect = frame.size.x / max(frame.size.y, 1.0);
    let x = uv.x * aspect;
    let seed = 7.0 + strike * 17.0;
    let narrow = min(aspect, 1.0);
    let foot = 0.55 + 0.5 * hash(vec2<f32>(strike, 2.0), 3.0);
    let middle = aspect * (0.25 + 0.5 * hash(vec2<f32>(strike, 3.0), 3.0));
    let from_bolt = abs(x - middle - path(uv.y, seed) * narrow);
    // thinner as it comes down, and gone below its foot
    let there = 1.0 - smoothstep(foot - 0.06, foot, uv.y);
    var bolt = channel(from_bolt, 0.0055 * (1.2 - 0.7 * uv.y)) * there;
    for (var i = 0; i < 2; i++) {
        let n = f32(i);
        let start = 0.12 + 0.2 * n + 0.14 * hash(vec2<f32>(strike, n), 5.0);
        let run = 0.2 + 0.18 * hash(vec2<f32>(strike, n), 6.0);
        let lean = select(-1.0, 1.0, (hash(vec2<f32>(strike, 0.0), 8.0) < 0.5) == (i == 0));
        let down = uv.y - start;
        let fork = middle + (path(start, seed) + lean * down * 0.75 + path(down, seed + 40.0 + n * 10.0) - path(0.0, seed + 40.0 + n * 10.0)) * narrow;
        let on = smoothstep(-0.004, 0.0, down) * (1.0 - smoothstep(run * 0.4, run, down));
        bolt += channel(abs(x - fork), 0.003) * on * 0.6;
    }
    let sheet = blink * (0.35 + 0.65 * exp(-from_bolt * 2.2));
    let storm = c.rgb * mix(vec3<f32>(1.0), vec3<f32>(0.42, 0.5, 0.66), k);
    let lit = storm * (1.0 + 2.6 * sheet * k) + vec3<f32>(0.045, 0.06, 0.11) * sheet * k;
    return vec4<f32>(lit + vec3<f32>(0.62, 0.74, 1.0) * bolt * min(blink, 1.0) * min(k * 1.7, 1.2), c.a);
}
