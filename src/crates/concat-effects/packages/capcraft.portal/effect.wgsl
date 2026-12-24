struct Params { color: f32, glow: f32 }

// Portal: a ring of sparks opens from the middle. Outside it the outgoing
// shot is dragged round and in towards the rim; inside, the incoming one
// arrives small and turning, and settles as the ring passes the corners.

// The frame measured from its middle, its shorter side one unit long, so a
// shape keeps its form upright, square or wide.
fn plane(uv: vec2<f32>) -> vec2<f32> {
    return (uv - vec2<f32>(0.5)) * frame.size / min(frame.size.x, frame.size.y);
}

fn unplane(q: vec2<f32>) -> vec2<f32> {
    return q * min(frame.size.x, frame.size.y) / frame.size + vec2<f32>(0.5);
}

fn cloud(p: vec2<f32>, seed: f32) -> f32 {
    let i = floor(p);
    let f = p - i;
    let w = f * f * (3.0 - 2.0 * f);
    let top = mix(hash(i, seed), hash(i + vec2<f32>(1.0, 0.0), seed), w.x);
    let low = mix(hash(i + vec2<f32>(0.0, 1.0), seed), hash(i + vec2<f32>(1.0, 1.0), seed), w.x);
    return mix(top, low, w.y);
}

fn tone(pick: f32) -> vec3<f32> {
    if (pick < 0.5) {
        return vec3<f32>(1.0, 0.27, 0.03);
    } else if (pick < 1.5) {
        return vec3<f32>(0.05, 0.38, 1.0);
    } else if (pick < 2.5) {
        return vec3<f32>(0.45, 0.07, 1.0);
    }
    return vec3<f32>(0.08, 0.9, 0.2);
}

fn turned(q: vec2<f32>, a: f32) -> vec2<f32> {
    let c = cos(a);
    let s = sin(a);
    return vec2<f32>(q.x * c - q.y * s, q.x * s + q.y * c);
}

fn transition(uv: vec2<f32>, progress: f32) -> vec4<f32> {
    if (progress <= 0.0) {
        return from_at(uv);
    }
    if (progress >= 1.0) {
        return to_at(uv);
    }
    let q = plane(uv);
    let r = length(q);
    let way = q / max(r, 1e-4);
    let open = progress * progress * (3.0 - 2.0 * progress);
    let spin = progress * 7.0;
    // Noise read round a circle, so the ring has no seam.
    let round_at = turned(way, spin);
    let ragged = cloud(round_at * 3.0 + vec2<f32>(10.0, r * 2.0 + 10.0), 41.0) - 0.5;
    let whisk = cloud(round_at * 11.0 + vec2<f32>(40.0, 40.0 + r * 9.0), 42.0);
    let ring = open * (length(plane(vec2<f32>(1.0))) + 0.35) + ragged * 0.055 * smoothstep(0.0, 0.2, open) - 0.01;
    let gap = r - ring;
    let alive = smoothstep(0.0, 0.08, progress) * (1.0 - smoothstep(0.86, 1.0, progress));

    let pull = exp(-max(gap, 0.0) * 5.0) * alive;
    let outer = turned(q, pull * 0.6) * (1.0 - 0.3 * pull);
    let rest = 1.0 - open;
    let inner = turned(q, -rest * rest * 2.2 * (0.4 + r)) * (1.0 + rest * 0.9);
    let inside = smoothstep(0.006, -0.006, gap);
    let a = from_at(unplane(outer));
    let b = to_at(clamp(unplane(inner), vec2<f32>(0.0), vec2<f32>(1.0)));

    let colour = tone(params.color);
    let power = params.glow / 100.0;
    let core = exp(-abs(gap) * 75.0);
    let halo = exp(-abs(gap) * mix(26.0, 9.0, power));
    let streak = smoothstep(0.45, 0.95, whisk) * exp(-abs(gap) * 14.0);
    let light = (colour * (halo * 0.55 + streak * 1.3) + mix(colour, vec3<f32>(1.0), 0.75) * core * 1.2)
        * (0.3 + power) * alive;
    let dark = 1.0 - 0.5 * exp(-abs(gap) * 7.0) * alive;
    let shown = mix(a, b, inside);
    return vec4<f32>(shown.rgb * dark + light, shown.a);
}
