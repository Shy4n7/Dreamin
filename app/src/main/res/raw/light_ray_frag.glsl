#version 300 es
precision highp float;
in vec2 vOrigin;
in vec3 vColor;
uniform float uPixels;   // light buffer width in pixels
uniform vec3 uChannel;
out vec4 fragColor;

void main() {
    // How much glass was squeezed into this pixel: the tighter the rays, the brighter the spot.
    vec2 dx = dFdx(vOrigin);
    vec2 dy = dFdy(vOrigin);
    float squeeze = abs(dx.x * dy.y - dx.y * dy.x) * uPixels * uPixels;
    fragColor = vec4(vColor * uChannel * min(squeeze, 9.0) * 0.25, 1.0);
}
