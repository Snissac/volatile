#version 150

// Gas raymarching: follows the ray of each pixel to the first block, adding up the density read from
// a 3D texture of the world (1 texel per block, linear filter). There is no geometry, so there are
// no faces to show. See GasVolumeRenderer.

uniform sampler2D DepthTex;
// The depth before and right after the translucent blocks. The same as DepthTex where they aren't captured.
uniform sampler2D OpaqueDepthTex;
uniform sampler2D TranslucentDepthTex;
uniform sampler3D VolumeTex;
uniform sampler3D OccupancyTex;
uniform sampler3D NoiseTex;
uniform mat4 InvViewProj;
uniform vec3 CameraOffset;
uniform float Time;

in vec2 screenUv;

out vec4 fragColor;

const vec3 VOLUME_SIZE = vec3(256.0, 128.0, 256.0);
// Reach from the camera: sections up to 112/48 blocks from the center, plus their own size.
const vec3 RANGE = vec3(116.0, 52.0, 116.0);
const float FINE_STEP = 0.6;
const float EMPTY_STEP = 8.0;
// Past this distance the step grows with it: mist covers the whole terrain, and with a fixed step the
// ray ended about 70 blocks away.
const float FAR_START = 40.0;
const int MAX_STEPS = 160;
// Same factor as GasVolumeRenderer.DENSITY_SCALE: COMMON_ALPHA in the texture = this density per block.
const float DENSITY_SCALE = 0.4;
// Alpha above this is for thick gas, and goes up to MAX_THICKNESS times the density.
const float COMMON_ALPHA = 240.0 / 255.0;
const float MAX_THICKNESS = 4.0;
// How fast the noise moves; 1.0 looked too fast.
const float ANIMATION_SPEED = 0.6;
// Gas behind glass, ice or water is drawn over them: this keeps some of their texture.
const float BEHIND_TRANSLUCENT = 0.8;
// Closer than this is the hand, that shader mods draw together with the world.
const float HAND_DEPTH = 0.57;

vec3 fromCamera(float depth) {
    vec4 world = InvViewProj * vec4(screenUv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    return world.xyz / world.w;
}

void main() {
    float depth = texture(DepthTex, screenUv).r;
    float opaqueDepth = texture(OpaqueDepthTex, screenUv).r;
    // A translucent block is the first thing in this pixel: the ray goes through it.
    bool through = opaqueDepth > depth && depth > HAND_DEPTH && depth == texture(TranslucentDepthTex, screenUv).r;
    float tTranslucent = through ? length(fromCamera(depth)) : 1.0e9;
    vec3 end = fromCamera(through ? opaqueDepth : depth);
    float tMax = length(end);
    vec3 dir = end / max(tMax, 0.0001);

    vec3 absDir = max(abs(dir), vec3(0.0001));
    vec3 toEdge = RANGE / absDir;
    tMax = min(tMax, min(toEdge.x, min(toEdge.y, toEdge.z)));

    // Start shifted per pixel: trades banding for a fine grain that the gas hides.
    float jitter = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    float t = jitter * FINE_STEP;
    float transmittance = 1.0;
    vec3 color = vec3(0.0);
    float frontTransmittance = -1.0;
    vec3 frontColor = vec3(0.0);

    for (int i = 0; i < MAX_STEPS && t < tMax; i++) {
        if (t > tTranslucent && frontTransmittance < 0.0) {
            frontTransmittance = transmittance;
            frontColor = color;
        }
        vec3 offset = dir * t;
        vec3 position = CameraOffset + offset;
        vec3 coord = position / VOLUME_SIZE;

        if (texture(OccupancyTex, coord).r < 0.002) {
            t += EMPTY_STEP;
            continue;
        }

        float stepLength = FINE_STEP * max(1.0, t / FAR_START);
        vec4 voxel = texture(VolumeTex, coord);
        if (voxel.a > 0.003) {
            float time = Time * ANIMATION_SPEED;
            float noise = texture(NoiseTex, position * 0.031 + vec3(time * 0.010, time * 0.004, time * 0.007)).r * 0.65
                    + texture(NoiseTex, position * 0.093 - vec3(time * 0.016, -time * 0.006, time * 0.012)).r * 0.35;
            float body = mix(0.7, 1.3, smoothstep(0.28, 0.72, noise));
            vec3 edge = abs(offset) / RANGE;
            float fade = 1.0 - smoothstep(0.85, 1.0, max(edge.x, max(edge.y, edge.z)));
            float density = voxel.a <= COMMON_ALPHA ? voxel.a / COMMON_ALPHA
                    : 1.0 + (voxel.a - COMMON_ALPHA) / (1.0 - COMMON_ALPHA) * (MAX_THICKNESS - 1.0);
            float sigma = density * DENSITY_SCALE * body * fade;
            float alpha = 1.0 - exp(-sigma * stepLength);
            color += transmittance * alpha * (voxel.rgb / voxel.a);
            transmittance *= 1.0 - alpha;
            if (transmittance < 0.01) {
                break;
            }
        }
        t += stepLength;
    }

    if (frontTransmittance >= 0.0) {
        color = mix(frontColor, color, BEHIND_TRANSLUCENT);
        transmittance = mix(frontTransmittance, transmittance, BEHIND_TRANSLUCENT);
    }
    fragColor = vec4(color, 1.0 - transmittance);
}
