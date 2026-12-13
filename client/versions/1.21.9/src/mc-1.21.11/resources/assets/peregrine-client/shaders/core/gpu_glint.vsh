#version 330
#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

in vec3 Position;
in vec2 UV0;
in ivec2 UV1;
layout(std140) uniform PartBlock {
    uvec4 lc_part[LC_ROWS];
};
out float sphericalVertexDistance;
out float cylindricalVertexDistance;
out vec2 texCoord0;

void main() {
    int m = gl_InstanceID * int(ModelOffset.y + 0.5) + 2 + UV1.x * 6;
    vec4 p = vec4(Position, 1.0);
    vec3 pos = vec3(dot(uintBitsToFloat(lc_part[m]), p),
                    dot(uintBitsToFloat(lc_part[m + 1]), p),
                    dot(uintBitsToFloat(lc_part[m + 2]), p));
    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);
    sphericalVertexDistance = fog_spherical_distance(pos);
    cylindricalVertexDistance = fog_cylindrical_distance(pos);
    texCoord0 = (TextureMat * vec4(UV0, 0.0, 1.0)).xy;
}
