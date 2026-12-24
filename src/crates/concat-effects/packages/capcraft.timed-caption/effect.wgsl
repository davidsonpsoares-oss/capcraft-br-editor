struct Params {
    color: vec4<f32>,
    ink0: vec4<f32>,
    ink1: vec4<f32>,
    ink2: vec4<f32>,
    ink3: vec4<f32>,
    ink4: vec4<f32>,
    ink5: vec4<f32>,
    preset: f32,
    strength: f32,
    duration: f32,
    motion: f32,
    begin0: f32,
    finish0: f32,
    left0: f32,
    top0: f32,
    wide0: f32,
    high0: f32,
    begin1: f32,
    finish1: f32,
    left1: f32,
    top1: f32,
    wide1: f32,
    high1: f32,
    begin2: f32,
    finish2: f32,
    left2: f32,
    top2: f32,
    wide2: f32,
    high2: f32,
    begin3: f32,
    finish3: f32,
    left3: f32,
    top3: f32,
    wide3: f32,
    high3: f32,
    begin4: f32,
    finish4: f32,
    left4: f32,
    top4: f32,
    wide4: f32,
    high4: f32,
    begin5: f32,
    finish5: f32,
    left5: f32,
    top5: f32,
    wide5: f32,
    high5: f32,
}

// A word's own colour, or the caption's where it was given none.
fn ink_of(own: vec4<f32>) -> vec3<f32> {
    return select(params.color.rgb, own.rgb, own.a > 0.5);
}

fn over(top: vec4<f32>, under: vec4<f32>) -> vec4<f32> {
    let a = top.a + under.a * (1.0 - top.a);
    return vec4<f32>((top.rgb * top.a + under.rgb * under.a * (1.0 - top.a)) / max(a, 0.0001), a);
}

// The word's picture at `s` of its box, and nothing outside it.
fn within(box: vec4<f32>, s: vec2<f32>) -> vec4<f32> {
    let g = sample(box.xy + clamp(s, vec2<f32>(0.0), vec2<f32>(1.0)) * box.zw);
    return select(vec4<f32>(0.0), g, all(s >= vec2<f32>(0.0)) && all(s <= vec2<f32>(1.0)));
}

// The light part of a letter in `ink`, its dark outline kept dark.
fn inked(g: vec4<f32>, ink: vec3<f32>, strong: f32) -> vec4<f32> {
    return vec4<f32>(mix(g.rgb, ink * clamp(luma(g.rgb), 0.0, 1.0), strong), g.a);
}

fn rainbow(at: f32) -> vec3<f32> {
    return clamp(0.55 + 0.6 * cos(6.28318 * (at + vec3<f32>(0.0, 0.67, 0.33))), vec3<f32>(0.0), vec3<f32>(1.0));
}

fn effect(uv: vec2<f32>) -> vec4<f32> {
    let t = frame.clip_time;
    let mode = i32(params.preset);
    var base = sample(uv);
    // The word being said now and its span; the word said before it (the
    // podcast pill slides from there); whether this pixel is in a word
    // already said or still to come; and the last word to end, which
    // "one word at a time" keeps up through a short pause.
    var box = vec4<f32>(0.0);
    var span = vec2<f32>(0.0);
    var prior = vec4<f32>(0.0);
    var seen = vec4<f32>(0.0);
    var done = false;
    var future = false;
    var recent = vec4<f32>(0.0);
    var recent_end = -1000000.0;
    var ink = params.color.rgb;
    var said = params.color.rgb;
    var last = params.color.rgb;
    if (params.finish0 > params.begin0) {
        let rect = vec4<f32>(params.left0, params.top0, params.wide0, params.high0);
        let over = all(uv >= rect.xy) && all(uv <= rect.xy + rect.zw);
        if (t >= params.begin0 && t < params.finish0) {
            box = rect;
            ink = ink_of(params.ink0);
            span = vec2<f32>(params.begin0, params.finish0);
            prior = seen;
        }
        if (t >= params.finish0 && over) { done = true; said = ink_of(params.ink0); }
        if (t < params.begin0 && over) { future = true; }
        if (t >= params.finish0 && params.finish0 >= recent_end) {
            recent = rect;
            last = ink_of(params.ink0);
            recent_end = params.finish0;
        }
        seen = rect;
    }
    if (params.finish1 > params.begin1) {
        let rect = vec4<f32>(params.left1, params.top1, params.wide1, params.high1);
        let over = all(uv >= rect.xy) && all(uv <= rect.xy + rect.zw);
        if (t >= params.begin1 && t < params.finish1) {
            box = rect;
            ink = ink_of(params.ink1);
            span = vec2<f32>(params.begin1, params.finish1);
            prior = seen;
        }
        if (t >= params.finish1 && over) { done = true; said = ink_of(params.ink1); }
        if (t < params.begin1 && over) { future = true; }
        if (t >= params.finish1 && params.finish1 >= recent_end) {
            recent = rect;
            last = ink_of(params.ink1);
            recent_end = params.finish1;
        }
        seen = rect;
    }
    if (params.finish2 > params.begin2) {
        let rect = vec4<f32>(params.left2, params.top2, params.wide2, params.high2);
        let over = all(uv >= rect.xy) && all(uv <= rect.xy + rect.zw);
        if (t >= params.begin2 && t < params.finish2) {
            box = rect;
            ink = ink_of(params.ink2);
            span = vec2<f32>(params.begin2, params.finish2);
            prior = seen;
        }
        if (t >= params.finish2 && over) { done = true; said = ink_of(params.ink2); }
        if (t < params.begin2 && over) { future = true; }
        if (t >= params.finish2 && params.finish2 >= recent_end) {
            recent = rect;
            last = ink_of(params.ink2);
            recent_end = params.finish2;
        }
        seen = rect;
    }
    if (params.finish3 > params.begin3) {
        let rect = vec4<f32>(params.left3, params.top3, params.wide3, params.high3);
        let over = all(uv >= rect.xy) && all(uv <= rect.xy + rect.zw);
        if (t >= params.begin3 && t < params.finish3) {
            box = rect;
            ink = ink_of(params.ink3);
            span = vec2<f32>(params.begin3, params.finish3);
            prior = seen;
        }
        if (t >= params.finish3 && over) { done = true; said = ink_of(params.ink3); }
        if (t < params.begin3 && over) { future = true; }
        if (t >= params.finish3 && params.finish3 >= recent_end) {
            recent = rect;
            last = ink_of(params.ink3);
            recent_end = params.finish3;
        }
        seen = rect;
    }
    if (params.finish4 > params.begin4) {
        let rect = vec4<f32>(params.left4, params.top4, params.wide4, params.high4);
        let over = all(uv >= rect.xy) && all(uv <= rect.xy + rect.zw);
        if (t >= params.begin4 && t < params.finish4) {
            box = rect;
            ink = ink_of(params.ink4);
            span = vec2<f32>(params.begin4, params.finish4);
            prior = seen;
        }
        if (t >= params.finish4 && over) { done = true; said = ink_of(params.ink4); }
        if (t < params.begin4 && over) { future = true; }
        if (t >= params.finish4 && params.finish4 >= recent_end) {
            recent = rect;
            last = ink_of(params.ink4);
            recent_end = params.finish4;
        }
        seen = rect;
    }
    if (params.finish5 > params.begin5) {
        let rect = vec4<f32>(params.left5, params.top5, params.wide5, params.high5);
        let over = all(uv >= rect.xy) && all(uv <= rect.xy + rect.zw);
        if (t >= params.begin5 && t < params.finish5) {
            box = rect;
            ink = ink_of(params.ink5);
            span = vec2<f32>(params.begin5, params.finish5);
            prior = seen;
        }
        if (t >= params.finish5 && over) { done = true; said = ink_of(params.ink5); }
        if (t < params.begin5 && over) { future = true; }
        if (t >= params.finish5 && params.finish5 >= recent_end) {
            recent = rect;
            last = ink_of(params.ink5);
            recent_end = params.finish5;
        }
        seen = rect;
    }
    let amount = params.strength;
    let strong = min(1.0, amount);
    // How far things move, apart from how strongly they are coloured.
    let far = params.motion;
    let moves = amount * far;
    // Bounce, typewriter and slam bring each word in as it is said. Only the
    // word waiting is hidden: the one arriving may be drawn across its place.
    if ((mode == 13 || mode == 19 || mode == 21) && future) { base.a = 0.0; }
    let normal = select(base, vec4<f32>(0.0), mode == 8);
    // A gradient that flows along the line as time passes (10).
    let now = ink;
    if (done) { ink = said; }
    let flow = mix(ink, ink.brg, 0.5 + 0.5 * sin(6.28318 * (uv.x * 1.5 - t * 0.6)));
    if (mode == 1 && done) { return vec4<f32>(ink * clamp(luma(base.rgb),0.0,1.0), base.a); }
    if (mode == 10 && done) { return vec4<f32>(mix(base.rgb, flow * clamp(luma(base.rgb),0.0,1.0), strong), base.a); }
    ink = now;
    // Rainbow: what was said stays lit, the colours running through it.
    if (mode == 18 && done) { return inked(base, rainbow(uv.x * 1.2 - t * 0.7), strong); }
    // Marker: the stroke stays under what was said.
    if (mode == 20 && done) { return over(base, vec4<f32>(said, strong)); }
    // Minimal: words still to come wait faint, in their own colour.
    if (mode == 6 && future) { return vec4<f32>(base.rgb, base.a * mix(1.0, 0.35, strong)); }
    // Cinematic: a word is not there until it is said.
    if (mode == 9 && future) { return vec4<f32>(base.rgb, 0.0); }
    // One word at a time: a breath between words keeps the last one up.
    if (mode == 8 && (box.z <= 0.0 || box.w <= 0.0) && t >= recent_end && t - recent_end < 0.6) {
        box = recent;
        ink = last;
        span = vec2<f32>(recent_end - 0.001, recent_end);
    }
    if (box.z <= 0.0 || box.w <= 0.0) { return normal; }
    let q = (uv - box.xy) / box.zw;
    let progress = clamp((t-span.x)/max(0.001,span.y-span.x),0.0,1.0);
    let pulse = sin(3.14159 * clamp((t-span.x)/max(0.025,params.duration),0.0,1.0));
    let settle = smoothstep(0.0, 1.0, clamp((t-span.x)/max(0.05,1.5*params.duration),0.0,1.0));
    let inside = all(q >= vec2<f32>(0.0)) && all(q <= vec2<f32>(1.0));
    // Podcast: a rounded pill behind the word, sliding over from the word
    // before when it is on the same line.
    if (mode == 5) {
        let same = prior.z > 0.0 && abs(prior.y - box.y) < 0.5 * box.w;
        let pill = mix(select(box, prior, same), box, mix(1.0, settle, min(1.0, far)));
        let pad = box.w * frame.size.y * 0.14;
        let lo = pill.xy * frame.size - vec2<f32>(pad);
        let hi = (pill.xy + pill.zw) * frame.size + vec2<f32>(pad);
        let half = 0.5 * (hi - lo);
        let radius = min(half.x, half.y);
        let d = length(max(abs(uv * frame.size - 0.5 * (lo + hi)) - half + vec2<f32>(radius), vec2<f32>(0.0))) - radius;
        let cover = clamp(0.5 - d, 0.0, 1.0) * strong * 0.9;
        let a = base.a + cover * (1.0 - base.a);
        let rgb = (base.rgb * base.a + ink * cover * (1.0 - base.a)) / max(a, 0.0001);
        return vec4<f32>(rgb, a);
    }
    // Minimal: the word said rises into place and comes up to full, no colour.
    if (mode == 6) {
        if (!inside) { return base; }
        let s = vec2<f32>(q.x, q.y - 0.18 * strong * far * (1.0 - settle));
        if (any(s < vec2<f32>(0.0)) || any(s > vec2<f32>(1.0))) { return vec4<f32>(0.0); }
        let g = sample(box.xy + s * box.zw);
        return vec4<f32>(g.rgb, g.a * mix(0.35, 1.0, settle));
    }
    // Cinematic: the word comes in out of focus and a little large, and
    // settles sharp.
    if (mode == 9) {
        if (!inside) { return base; }
        let k = 1.0 - settle;
        let s = (q - 0.5) / (1.0 + 0.10 * strong * far * k) + 0.5;
        let p = box.xy + s * box.zw;
        let r = vec2<f32>(k * box.w * frame.size.y * 0.12 * strong) / frame.size;
        var acc = sample_premultiplied(p);
        for (var i = 0; i < 8; i++) {
            let a = f32(i) * 0.785398;
            acc += sample_premultiplied(p + vec2<f32>(cos(a), sin(a)) * r);
        }
        acc /= 9.0;
        return vec4<f32>(acc.rgb / max(acc.a, 0.0001), acc.a * min(1.0, 0.2 + settle));
    }
    let since = t - span.x;
    let grow = clamp(since / max(0.05, 2.0 * params.duration), 0.0, 1.0);
    let pixels = box.zw * frame.size;
    // Bounce: up from nothing, past its size, and back to it.
    if (mode == 13) {
        let k = grow - 1.0;
        let size = max(0.05, 1.0 + far * ((1.7 + strong) * k * k * k + (0.7 + strong) * k * k));
        return over(inked(within(box, (q - 0.5) / size + 0.5), ink, strong), select(base, vec4<f32>(0.0), inside));
    }
    // Wave: the letters ride a ripple while the word is said.
    if (mode == 14) {
        let y = 0.11 * moves * sin(q.x * 9.42478 - t * 11.0) * min(1.0, grow * 2.0);
        return over(inked(within(box, vec2<f32>(q.x, q.y + y)), ink, strong), select(base, vec4<f32>(0.0), inside));
    }
    // Swing: the word tips one way, the other, and comes to rest larger.
    if (mode == 15) {
        let turn = 0.30 * moves * (1.0 - grow) * cos(grow * 9.42478);
        let size = 1.0 + 0.14 * moves * settle;
        let d = (q - 0.5) * pixels / size;
        let s = vec2<f32>(d.x * cos(turn) + d.y * sin(turn), d.y * cos(turn) - d.x * sin(turn)) / pixels + 0.5;
        return over(inked(within(box, s), ink, strong), select(base, vec4<f32>(0.0), inside));
    }
    // Glitch: the word splits into its colours, in jumps.
    if (mode == 16) {
        let tick = floor(t * 15.0);
        let row = floor(q.y * 7.0);
        let jump = fract(sin(tick * 12.9898 + row * 78.233) * 43758.5453) - 0.5;
        let push = vec2<f32>((0.10 + 0.30 * abs(jump)) * pixels.y / pixels.x, 0.0) * moves;
        let at = q + vec2<f32>(jump * 0.35 * pixels.y / pixels.x, 0.0) * moves * (1.0 - 0.7 * grow);
        let cyan = vec4<f32>(0.0, 0.95, 1.0, within(box, at + push).a * strong);
        let pink = vec4<f32>(1.0, 0.0, 0.45, within(box, at - push).a * strong);
        let split = over(inked(within(box, at), ink, strong), over(cyan, pink));
        return over(split, select(base, vec4<f32>(0.0), inside));
    }
    // Fire: flames climb off the letters.
    if (mode == 17 && q.x > -0.1 && q.x < 1.1 && q.y > -0.9 && q.y < 1.1) {
        var heat = 0.0;
        for (var i = 1; i < 9; i++) {
            let up = f32(i) / 8.0;
            let sway = 0.10 * up * sin(q.x * pixels.x / pixels.y * 7.0 + t * 13.0 + up * 5.0);
            let s = q + vec2<f32>(sway * pixels.y / pixels.x, up * (0.55 + 0.25 * sin(t * 9.0 + q.x * 21.0)));
            heat += within(box, s).a * (1.0 - up) * 0.42;
        }
        heat = clamp(heat * amount, 0.0, 1.0);
        let flame = mix(vec3<f32>(0.95, 0.12, 0.0), vec3<f32>(1.0, 0.85, 0.2), heat);
        let word = select(base, inked(base, ink, strong), inside);
        return over(word, vec4<f32>(flame, smoothstep(0.05, 0.6, heat)));
    }
    if (mode == 18) {
        if (!inside || q.x > progress) { return base; }
        return inked(base, rainbow(uv.x * 1.2 - t * 0.7), strong);
    }
    // Typewriter: letter by letter, a block cursor ahead of them.
    if (mode == 19) {
        let typed = clamp(progress * 1.5, 0.0, 1.0);
        let wide = 0.10 * pixels.y / pixels.x;
        if (typed < 1.0 && q.x > typed && q.x < typed + wide && q.y > 0.05 && q.y < 0.95) {
            return vec4<f32>(ink, strong);
        }
        if (!inside) { return base; }
        return select(vec4<f32>(0.0), inked(base, ink, strong), q.x <= typed);
    }
    // Marker: a highlighter drawn under the word from its left.
    if (mode == 20) {
        if (!inside || q.x > settle) { return base; }
        return over(base, vec4<f32>(ink, strong));
    }
    // Slam: in from close to the eye.
    if (mode == 21) {
        let hit = smoothstep(0.0, 1.0, min(1.0, grow * 1.6));
        let size = 1.0 + 1.1 * strong * far * (1.0 - hit);
        let word = inked(within(box, (q - 0.5) / size + 0.5), ink, strong);
        return over(vec4<f32>(word.rgb, word.a * (0.25 + 0.75 * hit)), select(base, vec4<f32>(0.0), inside));
    }
    // Pulse, jump and pop: the word leaps out over its neighbours as it is
    // said. A word shorter than the move has it whole, only faster.
    if (mode >= 22 && mode <= 24) {
        let hop = clamp(since / max(0.05, min(2.0 * params.duration, span.y - span.x)), 0.0, 1.0);
        let up = sin(3.14159 * hop);
        var size = 1.0 + 0.40 * moves * up;
        var rise = 0.0;
        if (mode == 23) {
            // up, down, and one small bounce
            let second = max(0.0, hop - 0.7) / 0.3;
            let arc = select(sin(3.14159 * hop / 0.7), 0.25 * sin(3.14159 * second), hop > 0.7);
            size = 1.0 + 0.22 * moves * arc;
            rise = 0.45 * moves * arc;
        }
        if (mode == 24) {
            // past its size, then held large until the word is over
            let leave = smoothstep(0.0, 1.0, clamp((span.y - t) / 0.08, 0.0, 1.0));
            size = 1.0 + moves * (0.24 * smoothstep(0.0, 1.0, min(1.0, hop * 2.0)) + 0.26 * up * (1.0 - hop)) * leave;
        }
        let s = (q + vec2<f32>(0.0, rise) - 0.5) / size + 0.5;
        // The outlines of words set close run together, and the cell cuts
        // them straight: in the air that cut fades, at rest it is not seen.
        let air = min(1.0, 8.0 * (abs(size - 1.0) + abs(rise)));
        let rim = min(s, vec2<f32>(1.0) - s) * pixels / max(1.0, 0.10 * pixels.y);
        let soft = mix(1.0, smoothstep(0.0, 1.0, min(rim.x, rim.y)), air);
        var word = inked(within(box, s), ink, strong);
        word.a *= soft;
        return over(word, select(base, vec4<f32>(0.0), inside));
    }
    var src = q;
    if (mode == 2 || mode == 7 || mode == 11) {
        let zoom = select(0.18,0.32,mode == 11);
        src = (q-0.5)/(1.0+zoom*moves*pulse)+0.5;
        if (mode == 7) { src.y += 0.22*moves*pulse; }
        if (mode == 11) { src.x += 0.04*moves*pulse*sin(24.0*progress); }
    }
    if (mode == 12 && q.y >= 0.98 && q.y < 1.07 && q.x >= 0.0 && q.x <= progress) {
        return vec4<f32>(ink, strong);
    }
    if (mode == 3) {
        var glow = 0.0;
        for (var i = 0; i < 8; i++) {
            let a = f32(i) * 0.785398;
            let r = vec2<f32>(cos(a), sin(a)) * pixels.y / pixels;
            glow += within(box, q + r * 0.055).a + 0.6 * within(box, q + r * 0.13).a;
        }
        // the light is this word's alone, and falls behind the letters
        let word = select(base, inked(base, mix(vec3<f32>(1.0), ink, 0.45), strong), inside);
        return over(word, vec4<f32>(ink, min(1.0, glow * 0.12 * amount)));
    }
    if (any(src < vec2<f32>(0.0)) || any(src > vec2<f32>(1.0))) { return normal; }
    let glyph = sample(box.xy+src*box.zw);
    if (mode == 4) { return vec4<f32>(mix(ink,glyph.rgb,glyph.a),max(glyph.a,strong)); }
    if ((mode == 1 || mode == 10) && q.x > progress) { return base; }
    if (mode == 8) { return glyph; }
    let tint = select(ink, flow, mode == 10);
    return vec4<f32>(mix(glyph.rgb,tint * clamp(luma(glyph.rgb),0.0,1.0),strong),glyph.a);
}
