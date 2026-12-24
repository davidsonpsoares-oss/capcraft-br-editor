// Non-linear display RGB to BT.709 studio swing. One invocation owns
// four luma columns by two rows, so all stores are aligned words.
@group(0) @binding(0) var picture: texture_2d<f32>;
@group(0) @binding(1) var<storage, read_write> packed: array<u32>;

fn rgb(p: vec2u) -> vec3f {
    return textureLoad(picture, vec2i(min(p, textureDimensions(picture) - vec2u(1u))), 0).rgb;
}
fn y(c: vec3f) -> f32 { return dot(c, vec3f(0.2126, 0.7152, 0.0722)); }
fn uv(c: vec3f) -> vec2f {
    return clamp(128.0 + 224.0 * (c.br - vec2f(y(c))) / vec2f(1.8556, 1.5748), vec2f(16.0), vec2f(240.0));
}
fn word(v: vec4f) -> u32 {
    let n = vec4u(round(v));
    return n.x | (n.y << 8u) | (n.z << 16u) | (n.w << 24u);
}
@compute @workgroup_size(8, 8)
fn convert(@builtin(global_invocation_id) id: vec3u) {
    let p = id.xy * vec2u(4u, 2u);
    let size = textureDimensions(picture);
    if any(p >= size) { return; }
    let stride = ((size.x + 255u) / 256u) * 64u;
    var sum0 = vec3f(0.0);
    var sum1 = vec3f(0.0);
    for (var j = 0u; j < 2u; j++) {
        let a = rgb(p + vec2u(0u,j));
        let b = rgb(p + vec2u(1u,j));
        let c = rgb(p + vec2u(2u,j));
        let d = rgb(p + vec2u(3u,j));
        sum0 += a + b;
        sum1 += c + d;
        packed[(p.y+j)*stride + id.x] = word(16.0 + 219.0 * vec4f(y(a),y(b),y(c),y(d)));
    }
    packed[(size.y+id.y)*stride + id.x] = word(vec4f(uv(sum0*0.25),uv(sum1*0.25)));
}
