#version 300 es
// Every grid point is one light ray. It leaves the glass and bends by the slope of the surface. This
// runs once per frame and keeps the result in a buffer, because red, green and blue share it: they
// only differ in how far they are pushed (see light_ray_vert). Lengths are in screen widths, with the
// origin at the top left.
precision highp float;
layout(location = 0) in vec2 aGrid;
uniform float uAspect;   // screen height / width
uniform vec2 uNudge;     // moves the whole grid by part of a cell, differently in each frame
uniform float uTime;
uniform vec2 uCoverCenter;  // the middle of the glass
uniform float uCoverSize;
uniform vec2 uSource;    // where the light comes from; moving it never changes the lines
uniform float uHeader;   // on Home: 1 when light also falls in behind the header, 0 without
uniform vec4 uGlass;     // the shape of the glass
uniform sampler2D uCoverA;
uniform sampler2D uCoverB;
uniform float uCoverMix;
out vec2 vOrigin;  // where the ray leaves the glass
out vec3 vColor;
out vec2 vRest;    // where it would land if it did not bend
out vec2 vBend;    // how far it bends

// The light that a cover gives at uv: its colour there, mostly at full brightness. Where the cover is
// almost black, a little of its overall colour fills in, so the lines there get dim and never vanish.
vec3 lightOf(sampler2D cover, vec2 uv) {
    vec3 here = textureLod(cover, uv, 5.0).rgb;
    vec3 overall = textureLod(cover, vec2(0.5), 7.0).rgb;
    float peak = max(here.r, max(here.g, here.b));
    float overallPeak = max(overall.r, max(overall.g, overall.b));
    return mix(here, here / max(peak, 0.05), 0.75)
        + overall / max(overallPeak, 0.05) * 0.35 * (1.0 - smoothstep(0.02, 0.15, peak));
}

// The colour of the light at a place that is [fromSource] away from where it comes in.
vec3 lightFrom(vec2 fromSource) {
    vec2 uv = clamp(fromSource / uCoverSize + 0.5, 0.04, 0.96);
    // Each cover's light is worked out before the two are mixed. Brightening the mix instead would make
    // the light flash halfway between two songs.
    return mix(lightOf(uCoverA, uv), lightOf(uCoverB, uv), uCoverMix);
}

const vec2 HEADER_SOURCE = vec2(0.5, 0.16);

float surfaceHeight(vec2 p) {
    vec2 q = p - uCoverCenter;
    float t = uTime * 0.085;
    float r = length(q) + 0.12;
    float angle = atan(q.x, q.y);
    vec2 w = p + 0.16 * vec2(sin(p.y * 2.3 + t * 1.3 + uGlass.x), cos(p.x * 2.7 - t + uGlass.y));
    float h = 0.052 * sin(dot(w, vec2(3.1, 2.0)) + uGlass.x + t * 1.7);
    h += 0.040 * sin(dot(w, vec2(-2.4, 3.6)) + uGlass.y - t * 1.4);
    h += 0.017 * sin(dot(w, vec2(6.8, -3.1)) + uGlass.z + t * 2.1);
    h += 0.011 * sin(dot(w, vec2(2.7, 8.3)) + uGlass.w - t * 1.9);
    h += 0.0042 * sin(dot(w, vec2(-13.0, 7.0)) + uGlass.x * 2.0 + t * 2.6);
    // Faint ribs running outward, like the wall of a tumbler. There has to be a whole number of them,
    // or the glass has a tear where the circle closes and throws stray pieces of light.
    h += 0.0065 * r * sin(angle * floor(7.5 + 2.0 * sin(uGlass.z)) + uGlass.w + sin(r * 3.0 + t) * 1.2)
        * smoothstep(0.0, 0.5, r);
    return h;
}

void main() {
    vec2 p = vec2(mix(-0.45, 1.45, aGrid.x + uNudge.x), mix(-0.45, uAspect + 0.45, aGrid.y + uNudge.y));
    float e = 0.004;
    vec2 slope = vec2(
        surfaceHeight(p + vec2(e, 0.0)) - surfaceHeight(p - vec2(e, 0.0)),
        surfaceHeight(p + vec2(0.0, e)) - surfaceHeight(p - vec2(0.0, e))
    ) / (2.0 * e);
    vec2 q = p - uCoverCenter;
    float r = length(q);
    float travel = mix(0.55, 1.35, smoothstep(0.1, 1.25, r));

    vec2 fromSource = p - uSource;
    vOrigin = p;
    vColor = lightFrom(fromSource) * (1.15 * exp(-dot(fromSource, fromSource) * 1.15) + 0.16);
    if (uHeader > 0.0) {
        vec2 fromHeader = p - HEADER_SOURCE;
        vColor += lightFrom(fromHeader) * 1.15 * exp(-dot(fromHeader, fromHeader) * 1.6) * uHeader;
    }
    // The glass ends just outside the screen. Its rim fades out, so it never bends into view as a hard edge.
    vec2 toRim = min(p + 0.45, vec2(1.45, uAspect + 0.45) - p);
    vColor *= smoothstep(0.0, 0.3, min(toRim.x, toRim.y));
    vRest = p;
    vBend = slope * travel;
    gl_Position = vec4(0.0, 0.0, 0.0, 1.0);
}
