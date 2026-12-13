#version 330

// DART Client GPU mobs: each mob's shape lives on the graphics card in its own body-part space;
// this shader moves every corner by its part's matrix, read from a table that's refilled each
// frame. One draw covers every copy of a mob (gl_InstanceID picks the copy). The outputs match
// what Minecraft's entity fragment shader expects, so mobs look exactly the same.

#moj_import <minecraft:light.glsl>
#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>
#moj_import <minecraft:sample_lightmap.glsl>

in vec3 Position;     // in the body part's own space
in vec2 UV0;
in ivec2 UV1;         // x: which body part
in vec3 Normal;       // in the body part's own space

// The table, in 16-byte rows (a uniform buffer: the fastest kind to read). Per copy, starting at
// gl_InstanceID * UV1.y: one row (light, overlay, colour ARGB, unused), one row with its
// texture's corners in an atlas (u0 v0 u1 v1), then per body part six rows: 3 rows of its 4x4
// matrix, then 3 rows of its normal matrix (w unused).
layout(std140) uniform PartBlock {
    uvec4 lc_part[LC_ROWS];
};

#if !defined(NO_OVERLAY) && !defined(DART_ITEM)
uniform sampler2D Sampler1;
#endif

#ifndef EMISSIVE
uniform sampler2D Sampler2;
#endif

out float sphericalVertexDistance;
out float cylindricalVertexDistance;

#ifdef PER_FACE_LIGHTING
out vec4 vertexPerFaceColorBack;
out vec4 vertexPerFaceColorFront;
#else
out vec4 vertexColor;
#endif

#if !defined(EMISSIVE) && !defined(DART_ITEM)
out vec4 lightMapColor;
#endif

#if !defined(NO_OVERLAY) && !defined(DART_ITEM)
out vec4 overlayColor;
#endif

out vec2 texCoord0;

vec4 lc_row(int i) {
    return uintBitsToFloat(lc_part[i]);
}

void main() {
    int copy = gl_InstanceID * UV1.y;
    uvec4 head = lc_part[copy];
    uint light = head.x;
    uint overlay = head.y;
    uint argb = head.z;
    vec4 sprite = lc_row(copy + 1);   // where its texture is in the atlas (0 0 1 1: the whole texture)
    if (head.w != 0u) {
        // Item vertices use a negative part index for a per-quad tint.
        sprite = vec4(0.0, 0.0, 1.0, 1.0);
        if (UV1.x < 0) argb = lc_part[copy + 1][-1 - UV1.x];
    }
    int m = copy + 2 + max(0, UV1.x) * 6;

    vec4 p = vec4(Position, 1.0);
    vec3 pos = vec3(dot(lc_row(m), p), dot(lc_row(m + 1), p), dot(lc_row(m + 2), p));
    vec3 nrm = vec3(dot(lc_row(m + 3).xyz, Normal), dot(lc_row(m + 4).xyz, Normal), dot(lc_row(m + 5).xyz, Normal));
    float len = length(nrm);
    nrm = len > 0.0 ? nrm / len : vec3(0.0, 1.0, 0.0);
    vec4 color = vec4(float((argb >> 16u) & 255u), float((argb >> 8u) & 255u), float(argb & 255u), float(argb >> 24u)) / 255.0;
    ivec2 uvOverlay = ivec2(int(overlay & 65535u), int(overlay >> 16u));
    ivec2 uvLight = ivec2(int(light & 65535u), int(light >> 16u));

    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);

    sphericalVertexDistance = fog_spherical_distance(pos);
    cylindricalVertexDistance = fog_cylindrical_distance(pos);

#ifdef PER_FACE_LIGHTING
    vec2 lit = minecraft_compute_light(Light0_Direction, Light1_Direction, nrm);
    vertexPerFaceColorBack = minecraft_mix_light_separate(-lit, color);
    vertexPerFaceColorFront = minecraft_mix_light_separate(lit, color);
#elif defined(NO_CARDINAL_LIGHTING)
    vertexColor = color;
#else
    vertexColor = minecraft_mix_light(Light0_Direction, Light1_Direction, nrm, color);
#endif

#ifdef DART_ITEM
    vertexColor *= sample_lightmap(Sampler2, uvLight);
#elif !defined(EMISSIVE)
    lightMapColor = sample_lightmap(Sampler2, uvLight);
#endif

#if !defined(NO_OVERLAY) && !defined(DART_ITEM)
    overlayColor = texelFetch(Sampler1, uvOverlay, 0);
#endif

    texCoord0 = mix(sprite.xy, sprite.zw, UV0);
}
