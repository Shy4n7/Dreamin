#version 300 es
precision highp float;
in vec2 vPos;
uniform sampler2D uLight;
uniform sampler2D uOldLight;  // the last song's light, as it was when the song changed
uniform float uArrival;       // 0 when the song changes, 1 once only the new light is left
uniform vec2 uTexel;
uniform float uSoftness;  // 1 while playing, 0 once paused and sharp
uniform float uDim;       // 1 behind lyrics and the queue
uniform float uTilt;      // sideways push while the cover is dragged, -1 to 1
uniform float uAspect;
uniform vec3 uBackground;
uniform vec3 uDominant;
uniform vec3 uSecondary;
uniform vec2 uCoverCenter;
uniform float uHeaderY;   // bottom of the header
uniform float uTextY;     // top of the song title
out vec4 fragColor;

float noise(vec2 p) {
    return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453);
}

// The light at uv, out of focus by blur (0 is sharp, and each step doubles the softness).
vec3 lightAt(sampler2D light, vec2 uv, float blur) {
    // Four soft samples around the point. Even the sharpest picture keeps a little smoothing.
    vec2 far = uTexel * mix(0.45, 1.05, uSoftness) * exp2(blur);
    vec2 a = far * vec2(1.0, 0.4);
    vec2 b = far * vec2(-0.4, 1.0);
    vec3 sharp = 0.25 * (textureLod(light, uv + a, blur).rgb + textureLod(light, uv - a, blur).rgb
        + textureLod(light, uv + b, blur).rgb + textureLod(light, uv - b, blur).rgb);
    if (blur > 0.0) {
        // Out of focus, the coarse grid behind the blur would show. Four more samples hide it.
        a = far * 0.55 * vec2(1.0, -1.0);
        b = far * 0.55;
        vec3 inner = 0.25 * (textureLod(light, uv + a, blur).rgb + textureLod(light, uv - a, blur).rgb
            + textureLod(light, uv + b, blur).rgb + textureLod(light, uv - b, blur).rgb);
        sharp = mix(sharp, inner, 0.6 * min(blur, 1.0));
    }
    vec3 glow = textureLod(light, uv, 3.32).rgb * 0.55 + textureLod(light, uv, 5.32).rgb * 0.45;
    return max(sharp - 0.10, 0.0) * (1.25 + 0.35 * (1.0 - uSoftness)) + glow * 0.30;
}

void main() {
    vec2 p = vec2(vPos.x, vPos.y * uAspect);
    // A swipe pushes the finished light sideways like liquid in a glass: most in the middle and not at
    // all at the edges, so nothing empty slides in. Moving it here and not ray by ray means that the
    // average of the last frames always fits together, without double lines.
    float push = uTilt * (0.09 + 0.09 * min(length(p - uCoverCenter), 1.0)) * sin(3.14159 * vPos.x);
    vec2 uv = vec2(vPos.x - push, 1.0 - vPos.y);
    vec3 light;
    if (uArrival < 1.0) {
        // The old light melts into a glow, and the new one forms out of it. Both sets of lines are
        // never sharp at once, so they do not tangle.
        light = lightAt(uOldLight, uv, 4.0 * smoothstep(0.0, 0.7, uArrival)) * (1.0 - smoothstep(0.1, 0.7, uArrival))
            + lightAt(uLight, uv, 4.0 * (1.0 - smoothstep(0.3, 1.0, uArrival))) * smoothstep(0.3, 0.9, uArrival);
    } else {
        light = lightAt(uLight, uv, 0.0);
    }
    light = 1.0 - exp(-light * 1.35);

    // Quiet zones, so text and buttons stay readable.
    light *= mix(1.0, 0.36, smoothstep(uTextY - 0.16, uTextY + 0.02, p.y));
    light *= mix(0.34, 1.0, smoothstep(uHeaderY - 0.05, uHeaderY + 0.06, p.y));
    light *= mix(1.0, 0.30, uDim);

    float r = length((p - uCoverCenter) * vec2(1.0, 0.8));
    vec3 base = uBackground + uDominant * 0.11 * exp(-r * r * 1.6) + uSecondary * 0.035;
    vec3 color = base + light * (1.0 - base);
    fragColor = vec4(color + (noise(gl_FragCoord.xy) - 0.5) / 255.0, 1.0);
}
