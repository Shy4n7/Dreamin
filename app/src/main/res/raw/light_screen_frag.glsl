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
uniform float uHeaderY;   // bottom of the header
uniform float uTextY;     // top of the song title
out vec4 fragColor;

// Behind the songs on Home the light never gets brighter than this, so the small grey text stays easy to
// read even on the brightest line. Around the bottom bar there is no such text.
const float BEHIND_SONGS = 0.38;
const float AT_THE_BAR = 0.90;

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
    float presence = mix(rise * uRiseLight, 1.0, uGrown);
    float limit = mix(BEHIND_SONGS, AT_THE_BAR, smoothstep(uRise.y - 0.14, uRise.y + 0.09, p.y));
    float peak = max(light.r, max(light.g, light.b)) + 0.001;
    vec3 onHome = light * pow(peak, -0.25) * limit * rise * uRiseLight;
    light = mix(onHome, light * quiet, uGrown);
    light *= mix(1.0, 0.30, uDim);

    float r = length((p - uSource) * vec2(1.0, 0.8));
    vec3 base = uBackground + (uDominant * 0.11 * exp(-r * r * 1.6) + uSecondary * 0.035) * presence * mix(0.5, 1.0, uGrown);
    vec3 color = base + light * (1.0 - base);
    fragColor = vec4(color + (noise(gl_FragCoord.xy) - 0.5) / 255.0, 1.0);
}
