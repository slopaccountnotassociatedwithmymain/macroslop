#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};

layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 localPos;
layout(location = 2) flat in vec2 halfSize;
layout(location = 3) flat in vec4 radii;
layout(location = 4) flat in float modeParam;

layout(location = 0) out vec4 fragColor;

float sdRoundedBox(vec2 p, vec2 b, vec4 r) {
    float rad = p.x < 0.0 ? (p.y < 0.0 ? r.x : r.w) : (p.y < 0.0 ? r.y : r.z);
    rad = min(rad, min(b.x, b.y));
    vec2 q = abs(p) - b + rad;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - rad;
}

void main() {
    float d = sdRoundedBox(localPos, halfSize, radii);
    float aa = max(fwidth(d), 0.001);
    float alpha;

    if (modeParam < -0.001) {
        // Crisp anti-aliased inner border ring of thickness = -modeParam
        float thickness = -modeParam;
        float outerCov = 1.0 - smoothstep(-aa * 0.5, aa * 0.5, d);
        float innerCov = 1.0 - smoothstep(-aa * 0.5, aa * 0.5, d + thickness);
        alpha = clamp(outerCov - innerCov, 0.0, 1.0);
    } else if (modeParam > 0.001) {
        // Soft Gaussian-like drop shadow with blur radius = modeParam
        float blur = modeParam;
        float t = clamp((d + blur * 0.25) / blur, 0.0, 1.0);
        alpha = (1.0 - t) * (1.0 - t) * (1.0 - smoothstep(blur * 0.75, blur, d));
    } else {
        // Crisp anti-aliased rounded fill
        alpha = 1.0 - smoothstep(-aa * 0.5, aa * 0.5, d);
    }

    vec4 color = vertexColor * ColorModulator;
    color.a *= alpha;
    if (color.a <= 0.002) {
        discard;
    }
    fragColor = color;
}
