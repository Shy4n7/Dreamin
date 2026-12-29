#version 300 es
// Never runs: the bend step only fills a buffer. OpenGL ES will not link a program without it.
precision mediump float;
out vec4 fragColor;

void main() {
    fragColor = vec4(0.0);
}
