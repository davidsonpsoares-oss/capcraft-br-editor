struct Params { amount: f32, detail: f32, colour: f32 }

// Pencil sketch. Outlines from the slope of the light about the pixel, laid
// as graphite on toothed paper; below three levels of light a set of hatch
// lines joins in, each at a slant of its own, so the shadows are crossed
// over. The hand wobbles: the whole drawing is redrawn six times a second,
// each time a hair out of place.

/// Smooth noise in 0..1, a hill or a hollow to each unit of `p`.
fn hills(p: vec2<f32>, seed: f32) -> f32 {
    let cell = floor(p);
    let f = p - cell;
    let u = f * f * (vec2<f32>(3.0) - 2.0 * f);
    let top = mix(hash(cell, seed), hash(cell + vec2<f32>(1.0, 0.0), seed), u.x);
    let foot = mix(hash(cell + vec2<f32>(0.0, 1.0), seed), hash(cell + vec2<f32>(1.0, 1.0), seed), u.x);
    return mix(top, foot, u.y);
}

/// Hatching at slant `a`: 1 on a line, 0 between, broken by the paper.
fn hatch(p: vec2<f32>, a: f32, seed: f32) -> f32 {
    let across = p.x * cos(a) + p.y * sin(a);
    let along = p.y * cos(a) - p.x * sin(a);
    let bent = across * 105.0 + (hills(vec2<f32>(along * 9.0, across * 14.0), seed) - 0.5) * 1.5;
    return smoothstep(0.15, 0.95, sin(bent * 6.2832) * 0.5 + 0.5);
}

fn effect(uv: vec2<f32>) -> vec4<f32> {
    let c = sample(uv);
    let aspect = frame.size.x / max(frame.size.y, 1.0);
    let p = vec2<f32>(uv.x * aspect, uv.y);
    let sheet = floor(frame.time * 6.0);
    let wobble = vec2<f32>(hills(p * 13.0, 311.0 + sheet), hills(p * 13.0, 313.0 + sheet)) - vec2<f32>(0.5);
    let at = uv + wobble * vec2<f32>(0.005 / aspect, 0.005);
    let e = vec2<f32>(0.0019 / aspect, 0.0019);
    let ne = luma(sample(at + vec2<f32>(e.x, -e.y)).rgb);
    let nw = luma(sample(at - e).rgb);
    let se = luma(sample(at + e).rgb);
    let sw = luma(sample(at + vec2<f32>(-e.x, e.y)).rgb);
    let slope = length(vec2<f32>(ne + se - nw - sw, se + sw - ne - nw));
    let gain = 0.8 + params.detail / 100.0 * 3.8;
    let tooth = hills(p * 380.0, 317.0) * 0.6 + hills(p * 170.0, 319.0) * 0.4;
    let outline = smoothstep(0.09, 0.62, slope * gain) * (0.72 + 0.45 * tooth);
    let mean = (ne + nw + se + sw) * 0.25;
    let level = clamp(mean, 0.0, 1.0);
    let light = hatch(p, 0.82, 321.0) * (1.0 - smoothstep(0.42, 0.72, level)) * 0.34;
    let mid = hatch(p, -0.7, 323.0) * (1.0 - smoothstep(0.22, 0.5, level)) * 0.42;
    let deep = hatch(p, 0.15, 325.0) * (1.0 - smoothstep(0.08, 0.3, level)) * 0.5;
    let tone = (1.0 - level) * (1.0 - level) * 0.3;
    let graphite = clamp(1.0 - (1.0 - outline) * (1.0 - light) * (1.0 - mid) * (1.0 - deep) * (1.0 - tone), 0.0, 1.0)
        * (0.78 + 0.3 * tooth);
    let paper = vec3<f32>(0.965, 0.95, 0.915) * (0.965 + 0.05 * tooth);
    // with colour, the paper is washed with the picture's own
    let wash = clamp(c.rgb * 0.55 + vec3<f32>(0.47), vec3<f32>(0.0), vec3<f32>(1.0));
    let ground = mix(paper, paper * wash, params.colour / 100.0);
    let drawn = mix(ground, vec3<f32>(0.13, 0.13, 0.15), clamp(graphite, 0.0, 0.94));
    // light past white stays past it
    let past = 1.0 + 0.6 * max(mean - 1.0, 0.0);
    return vec4<f32>(mix(c.rgb, drawn * past, params.amount / 100.0), c.a);
}
