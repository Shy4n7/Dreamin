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
uniform vec2 uSource;     // where the light comes from
uniform float uGrown;     // 0 rising from the song in the bottom bar on Home, 1 filling Now Playing
uniform vec2 uRise;       // on Home: the height where the light has faded away, and where it is full
uniform float uRiseLight; // on Home: 1 while playing, less on pause, 0 without a song
uniform float uHeaderLight;  // on Home: how much light there is behind the header
uniform float uHeaderEnd;    // on Home: the bottom of the header, where its light is gone
uniform float uHeaderWaves;  // on Home: 1 holds that light inside three waves, 0 lets it fade out
uniform float uTime;
uniform float uHeaderY;   // bottom of the header
uniform float uTextY;     // top of the song title
out vec4 fragColor;

// Behind the songs on Home the light never gets brighter than this, so the small grey text stays easy to
// read even on the brightest line. Around the bottom bar there is no such text.
const float BEHIND_SONGS = 0.38;
const float AT_THE_BAR = 0.90;

const float BEHIND_HEADER = 0.56;
const float BEHIND_NAME = 0.55; // how much of that is left right behind the name and the greeting

// The lower edge of one of the three waves behind the header. They move with the same slow drift as the glass.
float waveEdge(float x, float height, float phase, float swing) {
    float t = uTime * 0.22 + phase;
    return uHeaderEnd * height + swing * (sin(x * 4.4 + t) + 0.35 * sin(x * 8.3 - t * 1.4 + phase));
}

// How much light gets through at p, and in y the bright rim of the waves.
vec2 behindHeader(vec2 p) {
    float fading = 1.0 - smoothstep(uHeaderEnd * 0.45, uHeaderEnd * 1.12, p.y);
    vec3 below = p.yyy - vec3(waveEdge(p.x, 0.65, 1.4, 0.020), waveEdge(p.x, 0.82, 3.3, 0.024), waveEdge(p.x, 1.0, 0.0, 0.024));
    vec3 inside = 1.0 - smoothstep(-0.002, 0.002, below);
    vec3 rim = exp(-below * below / 0.000010) * vec3(0.42, 0.30, 0.20);
    return mix(vec2(fading, 0.0), vec2(max(inside.x, max(inside.y * 0.58, inside.z * 0.30)), max(rim.x, max(rim.y, rim.z))), uHeaderWaves);
}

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
    // On Home the light rises from the bottom and is gone before it reaches the header.
    float rise = pow(smoothstep(uRise.x, uRise.y, p.y), 0.7);
    vec2 header = behindHeader(p) * uHeaderLight;
    vec2 fromName = (p - vec2(0.20, uHeaderEnd * 0.46)) / vec2(0.36, uHeaderEnd * 0.30);
    header.x *= mix(BEHIND_NAME, 1.0, smoothstep(0.35, 1.5, length(fromName)));
    float presence = mix(max(rise * uRiseLight, header.x), 1.0, uGrown);
    float limit = mix(BEHIND_SONGS, AT_THE_BAR, smoothstep(uRise.y - 0.14, uRise.y + 0.09, p.y));
    float peak = max(light.r, max(light.g, light.b)) + 0.001;
    vec3 onHome = light * pow(peak, -0.25) * (limit * rise * uRiseLight + BEHIND_HEADER * header.x);
    // The waves keep their shape where little light falls.
    onHome += uDominant / (max(uDominant.r, max(uDominant.g, uDominant.b)) + 0.05) * (header.y + header.x * uHeaderWaves * 0.10);
    light = mix(onHome, light * quiet, uGrown);
    light *= mix(1.0, 0.30, uDim);

    float r = length((p - uSource) * vec2(1.0, 0.8));
    vec3 base = uBackground + (uDominant * 0.11 * exp(-r * r * 1.6) + uSecondary * 0.035) * presence * mix(0.5, 1.0, uGrown);
    vec3 color = base + light * (1.0 - base);
    fragColor = vec4(color + (noise(gl_FragCoord.xy) - 0.5) / 255.0, 1.0);
}
