#version 300 es
precision highp float;
in vec2 vPos;
uniform sampler2D uLight;
uniform vec2 uTexel;
uniform float uSoftness;  // 1 while playing, 0 once paused and sharp
uniform float uDim;       // 1 behind lyrics and the queue
uniform float uAspect;
uniform vec3 uBackground;
uniform vec3 uDominant;
uniform vec3 uSecondary;
uniform vec2 uCoverCenter;
uniform float uHeaderY;   // bottom of the header
uniform float uTextY;     // top of the song title
out vec4 fragColor;

const float TAU = 6.2831853;

float noise(vec2 p) {
    return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453);
}

void main() {
    vec2 p = vec2(vPos.x, vPos.y * uAspect);
    vec2 uv = vec2(vPos.x, 1.0 - vPos.y);
    vec3 sharp = texture(uLight, uv).rgb;
    vec3 soft = sharp;
    for (int i = 0; i < 8; i++) {
        float a = float(i) * TAU / 8.0;
        soft += texture(uLight, uv + vec2(cos(a), sin(a)) * uTexel * (0.75 + 1.95 * uSoftness)).rgb;
    }
    // Even the sharpest picture keeps a little smoothing, so thin lines do not look jagged.
    sharp = mix(sharp, soft / 9.0, mix(0.65, 0.9, uSoftness));
    vec3 glow = textureLod(uLight, uv, 4.0).rgb * 0.55 + textureLod(uLight, uv, 6.0).rgb * 0.45;
    vec3 light = max(sharp - 0.10, 0.0) * (1.25 + 0.35 * (1.0 - uSoftness)) + glow * 0.30;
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
