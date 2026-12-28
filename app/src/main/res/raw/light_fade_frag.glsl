#version 300 es
// Dims the light of earlier frames, to make room for the next one in the running average.
precision mediump float;
uniform float uKeep;
out vec4 fragColor;

void main() {
    fragColor = vec4(uKeep);
}
