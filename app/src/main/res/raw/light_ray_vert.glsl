#version 300 es
// Lands the rays bent by light_bend_vert on the screen, once for each colour channel.
precision highp float;
layout(location = 0) in vec2 aOrigin;
layout(location = 1) in vec3 aColor;
layout(location = 2) in vec2 aRest;
layout(location = 3) in vec2 aBend;
uniform float uAspect;   // screen height / width
uniform float uBend;     // how strongly this colour channel bends
out vec2 vOrigin;
out vec3 vColor;

void main() {
    vec2 landed = aRest - aBend * uBend;
    vOrigin = aOrigin;
    vColor = aColor;
    gl_Position = vec4(landed.x * 2.0 - 1.0, 1.0 - landed.y / uAspect * 2.0, 0.0, 1.0);
}
