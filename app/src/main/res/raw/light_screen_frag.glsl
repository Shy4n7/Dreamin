#version 300 es
precision highp float;
in vec2 vPos;
uniform sampler2D uLight;
uniform vec2 uTexel;
uniform float uSoftness;  // 1 while playing, 0 once paused and sharp
uniform float uDim;       // 1 behind the queue and a list of lyrics
uniform float uReading;   // 1 behind lyrics, where words can be anywhere on the screen
uniform float uAspect;
uniform vec3 uBackground;
uniform vec3 uDominant;
uniform vec3 uSecondary;
uniform vec2 uSource;     // where the light comes from
uniform float uGrown;     // 0 behind the header on Home, 1 filling Now Playing
uniform float uHeaderLight;  // on Home: how much light there is behind the header
uniform float uHeaderEnd;    // on Home: the bottom of the header, where its light is gone
uniform float uHeaderY;   // bottom of the header
uniform float uTextY;     // top of the song title
out vec4 fragColor;

const float BEHIND_HEADER = 0.56;
// How much of the light behind the header is left right behind the name and the greeting.
const float BEHIND_NAME = 0.40;
// The brightest a line of light may get behind lyrics, so white words stay readable on it.
const float BEHIND_WORDS = 0.34;

float noise(vec2 p) {
    return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453);
}

void main() {
    vec2 p = vec2(vPos.x, vPos.y * uAspect);
    vec2 uv = vec2(vPos.x, 1.0 - vPos.y);
    // Four soft samples around the point. Even the sharpest picture keeps a little smoothing.
    vec2 far = uTexel * mix(0.45, 1.05, uSoftness);
    vec2 a = far * vec2(1.0, 0.4);
    vec2 b = far * vec2(-0.4, 1.0);
    vec3 sharp = 0.25 * (textureLod(uLight, uv + a, 0.0).rgb + textureLod(uLight, uv - a, 0.0).rgb
        + textureLod(uLight, uv + b, 0.0).rgb + textureLod(uLight, uv - b, 0.0).rgb);
    vec3 glow = textureLod(uLight, uv, 3.32).rgb * 0.55 + textureLod(uLight, uv, 5.32).rgb * 0.45;
    vec3 light = max(sharp - 0.10, 0.0) * (1.25 + 0.35 * (1.0 - uSoftness)) + glow * 0.30;
    light = 1.0 - exp(-light * 1.35);

    // Quiet zones on Now Playing, so text and buttons stay readable.
    float quiet = mix(1.0, 0.36, smoothstep(uTextY - 0.16, uTextY + 0.02, p.y))
        * mix(0.34, 1.0, smoothstep(uHeaderY - 0.05, uHeaderY + 0.06, p.y));
    quiet = mix(quiet, 1.0, uReading);
    // On Home the light fades out down to the end of the header.
    float header = uHeaderLight * (1.0 - smoothstep(uHeaderEnd * 0.45, uHeaderEnd + 0.05, p.y));
    vec2 fromName = (p - vec2(0.20, uHeaderEnd * 0.46)) / vec2(0.36, uHeaderEnd * 0.30);
    header *= mix(BEHIND_NAME, 1.0, smoothstep(0.35, 1.5, length(fromName)));
    float presence = mix(header, 1.0, uGrown);
    float peak = max(light.r, max(light.g, light.b)) + 0.001;
    vec3 onHome = light * pow(peak, -0.25) * BEHIND_HEADER * header;
    light = mix(onHome, light * quiet, uGrown);
    light *= mix(1.0, 0.30, uDim);
    // Only the brightest lines are held back, so the rest of the picture keeps its strength.
    float over = max(light.r, max(light.g, light.b)) / BEHIND_WORDS;
    light *= mix(1.0, pow(1.0 + over * over * over * over, -0.25), uReading);

    float r = length((p - uSource) * vec2(1.0, 0.8));
    vec3 base = uBackground + (uDominant * 0.11 * exp(-r * r * 1.6) + uSecondary * 0.035) * presence * mix(0.5, 1.0, uGrown);
    vec3 color = base + light * (1.0 - base);
    fragColor = vec4(color + (noise(gl_FragCoord.xy) - 0.5) / 255.0, 1.0);
}
