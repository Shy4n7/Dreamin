#version 300 es
precision highp float;
in vec2 vOrigin;
in vec3 vColor;
uniform float uPixels;   // light buffer width in pixels
uniform vec3 uChannel;
uniform float uShare;    // how much this frame counts in the running average
out vec4 fragColor;

void main() {
    // How much glass was squeezed into this pixel: the tighter the rays, the brighter the spot.
    vec2 dx = dFdx(vOrigin);
    vec2 dy = dFdy(vOrigin);
    float squeeze = abs(dx.x * dy.y - dx.y * dy.x) * uPixels * uPixels;
    // Written this way round so that an undefined value also ends up at the limit. The average would
    // otherwise keep it forever.
    if (!(squeeze < 9.0)) squeeze = 9.0;
    fragColor = vec4(vColor * uChannel * squeeze * 0.25 * uShare, 1.0);
}
