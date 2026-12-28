#version 300 es
layout(location = 0) in vec2 aCorner;
out vec2 vPos;

void main() {
    vPos = aCorner;
    gl_Position = vec4(aCorner.x * 2.0 - 1.0, 1.0 - aCorner.y * 2.0, 0.0, 1.0);
}
