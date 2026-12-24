struct Params { amount: f32, position: f32, width: f32 }

// Miniature, in light. A level band of the frame stays sharp and the rest
// melts away from it, as when a lens is tilted over a model village; the
// colours are pushed as paint is brighter than life. The blur is twelve
// readings on a spiral, turned a little by the pixel so that few stand for
// many, and summed premultiplied so clear edges stay clean.

fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let k = params.amount / 100.0;
    let aspect = frame.size.x / max(frame.size.y, 1.0);
    let half = 0.03 + params.width / 100.0 * 0.22;
    let off = smoothstep(half, half + 0.38, abs(uv.y - params.position / 100.0));
    let reach = off * k * 0.03;
    let turn = hash(floor(uv * frame.size), 331.0) * 1.4;
    var sum = vec4<f32>(c.rgb * c.a, c.a);
    for (var i = 0; i < 12; i++) {
        let n = f32(i);
        let a = n * 2.39996 + turn;
        let r = sqrt((n + 0.7) / 12.0) * reach;
        sum += sample_premultiplied(uv + vec2<f32>(cos(a) / aspect, sin(a)) * r);
    }
    let soft = sum.rgb / max(sum.a, 1e-5);
    let rich = saturation(soft, 1.0 + 0.45 * k) * (1.0 + 0.12 * k);
    // pushed no further than a channel empty of light
    return vec4<f32>(max(rich, min(soft, vec3<f32>(0.0))), c.a);
}
