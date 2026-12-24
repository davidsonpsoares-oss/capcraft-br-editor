struct Params { panels: f32, direction: f32 }

// Flip Panels: tall panels each turning half a circle about their own
// upright axis, the outgoing shot on their faces and the incoming one on
// their backs. The turn is a true one: every pixel's ray is met with its
// tilted panel, so the near side stands taller than the far side.
fn transition(uv: vec2<f32>, progress: f32) -> vec4<f32> {
    if (progress <= 0.0) {
        return from_at(uv);
    }
    if (progress >= 1.0) {
        return to_at(uv);
    }
    let count = max(round(params.panels), 1.0);
    let index = clamp(floor(uv.x * count), 0.0, count - 1.0);
    let order = select(count - 1.0 - index, index, params.direction > 0.5);
    let spread = 0.45;
    let late = spread * order / max(count - 1.0, 1.0);
    let t = clamp((progress - late) / (1.0 - spread), 0.0, 1.0);
    let ease = t * t * (3.0 - 2.0 * t);
    let angle = ease * 3.14159265;
    let c = cos(angle);
    let s = sin(angle);

    // Half a panel is one unit wide; the eye stands `eye` units away.
    let x = (uv.x * count - index - 0.5) * 2.0;
    let eye = 5.0;
    let across = c * eye - x * s;
    let on = x * eye / select(min(across, -1e-3), max(across, 1e-3), across >= 0.0);
    let deep = (eye + on * s) / eye;
    let y = (uv.y - 0.5) * deep + 0.5;
    // The dark behind the panels, a little lighter in the middle.
    let room = vec3<f32>(0.005, 0.0055, 0.008) * (1.4 - length(uv - vec2<f32>(0.5)));
    let size = frame.size;
    let side = (1.0 - abs(on)) * size.x / count * 0.5 * max(abs(c), 0.02) + 0.5;
    let end = (0.5 - abs(y - 0.5)) * size.y + 0.5;
    let turning = smoothstep(0.0, 0.05, s);
    let there = mix(1.0, clamp(min(side, end), 0.0, 1.0), turning);
    if (there <= 0.0 || deep <= 0.0) {
        return vec4<f32>(room, 1.0);
    }
    let face = c >= 0.0;
    let local = clamp(select(-on, on, face), -1.0, 1.0);
    let at = vec2<f32>((index + 0.5 + local * 0.5) / count, clamp(y, 0.0, 1.0));
    let shot = select(to_at(at), from_at(at), face);
    // Square on it is lit fully; edge on it is dark, with a sheen as it
    // swings through the light.
    let shade = mix(1.0, 0.12 + 0.88 * abs(c), turning);
    let sheen = pow(max(s, 0.0), 6.0) * smoothstep(0.35, 0.0, abs(abs(c) - 0.35)) * 0.07 * (0.5 + 0.5 * on);
    let lit = shot.rgb * shade + vec3<f32>(max(sheen, 0.0));
    return mix(vec4<f32>(room, 1.0), vec4<f32>(lit, shot.a), there);
}
