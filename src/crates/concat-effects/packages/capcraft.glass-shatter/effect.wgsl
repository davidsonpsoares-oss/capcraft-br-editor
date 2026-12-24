struct Params { pieces: f32 }

// Glass Shatter: the outgoing shot is a pane cut into irregular cells. The
// cracks run out from the point of impact first. Then the pane bursts. Its
// shards are dealt into three depths, each flying at the viewer and falling
// at its own pace, and every shard tumbles about its own middle and catches
// the light. A pixel asks the nearest depth first and stops at a shard.

// The frame measured from its middle, its shorter side one unit long, so a
// shape keeps its form upright, square or wide.
fn plane(uv: vec2<f32>) -> vec2<f32> {
    return (uv - vec2<f32>(0.5)) * frame.size / min(frame.size.x, frame.size.y);
}

fn unplane(q: vec2<f32>) -> vec2<f32> {
    return q * min(frame.size.x, frame.size.y) / frame.size + vec2<f32>(0.5);
}

struct Shard { here: f32, colour: vec4<f32> }

fn shard_at(q: vec2<f32>, depth: f32, burst: f32, progress: f32) -> Shard {
    let hit = vec2<f32>(0.06, -0.08);
    let edge = plane(vec2<f32>(1.0));
    // The pane as this depth has carried it: closer, and further down.
    let t = clamp((burst - depth * 0.1) / 0.8, 0.0, 1.0);
    let near = 1.0 + t * (1.1 - 0.35 * depth);
    let pane = hit + (q - hit) / near + vec2<f32>(0.0, 0.1 * t - (2.3 * edge.y + 0.1) * t * t);
    let cells = max(params.pieces, 1.0);
    // Stretched a little, so the pieces are slivers rather than tiles.
    let grain = vec2<f32>(cells * 0.86, cells * 0.62);
    let g = pane * grain + vec2<f32>(50.0);
    let base = floor(g);
    var seeds: array<vec2<f32>, 9>;
    var best = 0;
    var least = 1e6;
    for (var i = 0; i < 9; i++) {
        let cell = base + vec2<f32>(f32(i % 3) - 1.0, f32(i / 3) - 1.0);
        seeds[i] = cell + vec2<f32>(hash(cell, 51.0), hash(cell, 52.0));
        let gap = seeds[i] - g;
        let d = dot(gap, gap);
        if (d < least) {
            least = d;
            best = i;
        }
    }
    let own = base + vec2<f32>(f32(best % 3) - 1.0, f32(best / 3) - 1.0);
    let luck = hash(own, 53.0);
    if (t > 0.0 && floor(luck * 2.999) != depth) {
        return Shard(0.0, vec4<f32>(0.0));
    }
    let seed = seeds[best];
    let lean = vec2<f32>(hash(own, 54.0), hash(own, 55.0)) - vec2<f32>(0.5);
    // Tumbling narrows a shard along its own axis, never widens it.
    let axis = normalize(lean + vec2<f32>(0.01, 0.0));
    let thin = max(abs(cos(t * (1.5 + 7.5 * fract(luck * 7.3)))), 0.12);
    let local = g - seed;
    let along = dot(local, axis);
    let on = seed + local + axis * along * (1.0 / thin - 1.0);
    var rim = 10.0;
    for (var i = 0; i < 9; i++) {
        let gap = seeds[i] - seed;
        if (i != best) {
            rim = min(rim, dot((seeds[i] + seed) * 0.5 - on, gap / max(length(gap), 1e-4)));
        }
    }
    let small = min(frame.size.x, frame.size.y);
    let line = cells / small / near;
    // The cracks reach a shard before it goes.
    let from_hit = length((seed - vec2<f32>(50.0)) / grain - hit);
    let cracked = smoothstep(0.0, 0.1, progress * 6.5 - from_hit) * smoothstep(0.0, 0.03, progress);
    let look_at = (on - vec2<f32>(50.0)) / grain;
    let on_pane = step(abs(look_at.x), edge.x + 1e-4) * step(abs(look_at.y), edge.y + 1e-4);
    let here = mix(1.0, smoothstep(-line * 0.5, line * 0.5, rim), smoothstep(0.0, 0.04, t)) * on_pane;
    let c = from_at(clamp(unplane(look_at + lean * 0.035 * cracked), vec2<f32>(0.0), vec2<f32>(1.0)));
    // Its tilt lights one side of it, and its cut edge is bright.
    let slope = dot(lean, on - seed) * 1.2 + lean.y * 1.2;
    let glint = pow(1.0 - clamp(abs(along * 1.5 + lean.x * 2.0 - sin(t * 9.0 + luck * 6.0)), 0.0, 1.0), 6.0) * smoothstep(0.0, 0.1, t);
    let bevel = (1.0 - smoothstep(0.0, 0.02 + line * 1.4, rim)) * cracked;
    let lit = c.rgb * (1.0 + slope * 0.5 * cracked) * (0.55 + 0.45 * thin) * (1.0 - 0.4 * bevel)
        + vec3<f32>(0.75, 0.88, 1.0) * (bevel * (0.2 + 0.4 * max(slope, 0.0)) + glint * 0.3);
    return Shard(here, vec4<f32>(max(lit, vec3<f32>(0.0)), c.a));
}

fn transition(uv: vec2<f32>, progress: f32) -> vec4<f32> {
    if (progress <= 0.0) {
        return from_at(uv);
    }
    if (progress >= 1.0) {
        return to_at(uv);
    }
    let burst = clamp((progress - 0.18) / 0.82, 0.0, 1.0);
    let q = plane(uv);
    let below = to_at(uv);
    let out = vec4<f32>(below.rgb * mix(0.45, 1.0, smoothstep(0.1, 0.8, burst)), below.a);
    var clear = 1.0;
    var sum = vec4<f32>(0.0);
    for (var i = 0; i < 3; i++) {
        let piece = shard_at(q, f32(i), burst, progress);
        sum += piece.colour * piece.here * clear;
        clear *= 1.0 - piece.here;
        if (clear < 0.01) {
            break;
        }
    }
    return sum + out * clear;
}
