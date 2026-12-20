package net.peregrine.client.core.fx;

import java.nio.IntBuffer;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL33;

/**
 * The hand glow: light round your first-person hands and whatever they hold, drawn on the GPU
 * right after the hands. The hands are drawn over a freshly cleared depth buffer, so whatever
 * has depth there now is exactly your hands and items: that's the shape that glows. It's shrunk
 * to half size, blurred both ways, then laid over the picture (light added, with a touch of
 * cover so the color still shows on bright things), only outside the shape, with an optional rim of light just inside it.
 *
 * Everything is plain OpenGL 3.2, the same on every Minecraft version. Every bit of state it
 * touches is read first and put back exactly after, so Minecraft's own state tracking never
 * notices. Any failure turns it off for the session.
 */
public final class HandGlow {

    /** Set by the hand aura each frame: what to draw (null: nothing). */
    public static volatile Look look;

    /** How the glow looks. Colors are 0xRRGGBB. */
    public static final class Look {
        public int style;          // 0 soft, 1 outline, 2 energy, 3 neon
        public int colorA, colorB;
        public float size = 1f;    // glow width, 1 = normal
        public float intensity = 0.8f;
        public float inner = 0.3f; // rim of light inside the edge
        public float speed = 1f;   // animation
        public float time;         // seconds
    }

    private static final String VERT = "#version 150\n"
            + "void main() {\n"
            + "  vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);\n"
            + "  gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);\n"
            + "}\n";

    // the shape at half size: how much of each 2x2 block of pixels is hand
    private static final String MASK = "#version 150\n"
            + "uniform sampler2D depth;\n"
            + "out vec4 color;\n"
            + "void main() {\n"
            + "  ivec2 hi = textureSize(depth, 0) - 1;\n"
            + "  ivec2 p = ivec2(gl_FragCoord.xy) * 2;\n"
            + "  float c = 0.0;\n"
            + "  for (int j = 0; j < 2; j++) for (int i = 0; i < 2; i++)\n"
            + "    c += texelFetch(depth, clamp(p + ivec2(i, j), ivec2(0), hi), 0).r HAND_DEPTH ? 0.25 : 0.0;\n"
            + "  color = vec4(c, c, c, 1.0);\n"
            + "}\n";

    // The mask is linear-filtered, so one read covers four half-size pixels. Keep every
    // occupied tile, including single-pixel details and partial tiles at the viewport edges.
    private static final String COVERAGE = """
            #version 150
            uniform sampler2D src;
            out vec4 color;
            void main() {
                vec2 step = 1.0 / vec2(textureSize(src, 0));
                vec2 base = floor(gl_FragCoord.xy) * 16.0;
                float peak = 0.0;
                for (int y = 1; y < 16; y += 2)
                    for (int x = 1; x < 16; x += 2)
                        peak = max(peak, texture(src, (base + vec2(x, y)) * step).r);
                color = vec4(peak > 0.0 ? 1.0 : 0.0);
            }
            """;

    // One quad per tile. Clip empty quads before rasterization. Test the whole blur
    // footprint, including the extra pixels touched by filtering and odd window sizes.
    private static final String TILES = """
            #version 150
            uniform sampler2D coverage;
            uniform int reach;
            uniform vec2 gridScale;
            void main() {
                ivec2 size = textureSize(coverage, 0);
                ivec2 tile = ivec2(gl_InstanceID % size.x, gl_InstanceID / size.x);
                ivec2 lo = max(ivec2(0), tile - reach);
                ivec2 hi = min(size - 1, tile + reach);
                float occupied = 0.0;
                for (int y = lo.y; y <= hi.y; ++y)
                    for (int x = lo.x; x <= hi.x; ++x)
                        occupied = max(occupied, texelFetch(coverage, ivec2(x, y), 0).r);
                vec2 corner = vec2(gl_VertexID & 1, gl_VertexID >> 1);
                vec2 p = (vec2(tile) + corner) * gridScale - 1.0;
                gl_Position = occupied == 0.0 ? vec4(-2, -2, 0, 1) : vec4(p, 0, 1);
            }
            """;

    // one direction of a gaussian blur, its width set by radius (in half-size pixels)
    private static final String BLUR = "#version 150\n"
            + "uniform sampler2D src;\n"
            + "uniform vec2 dir;\n"
            + "uniform float radius;\n"
            + "out vec4 color;\n"
            + "void main() {\n"
            + "  vec2 size = vec2(textureSize(src, 0));\n"
            + "  vec2 uv = gl_FragCoord.xy / size;\n"
            + "  vec2 step = dir / size * (radius / 10.0);\n"
            + "  float sigma = 4.2;\n"
            + "  float sum = texture(src, uv).r, wsum = 1.0;\n"
            + "  for (int i = 1; i <= 10; i++) {\n"
            + "    float w = exp(-float(i * i) / (2.0 * sigma * sigma));\n"
            + "    sum += (texture(src, uv + step * float(i)).r + texture(src, uv - step * float(i)).r) * w;\n"
            + "    wsum += 2.0 * w;\n"
            + "  }\n"
            + "  float v = sum / wsum;\n"
            + "  color = vec4(v, v, v, 1.0);\n"
            + "}\n";

    // the glow laid over the picture
    private static final String COMPOSE = "#version 150\n"
            + "uniform sampler2D depth;\n"
            + "uniform sampler2D mask;\n"
            + "uniform sampler2D wide;\n"
            + "uniform vec3 colA;\n"
            + "uniform vec3 colB;\n"
            + "uniform vec4 look;\n"       // intensity, inner, time, style
            + "uniform float edge;\n"      // the tight edge's reach, in half-size pixels
            + "out vec4 color;\n"
            + "float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }\n"
            + "float noise(vec2 p) {\n"
            + "  vec2 i = floor(p), f = fract(p);\n"
            + "  f = f * f * (3.0 - 2.0 * f);\n"
            + "  return mix(mix(hash(i), hash(i + vec2(1, 0)), f.x), mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)), f.x), f.y);\n"
            + "}\n"
            + "float fbm(vec2 p) { return noise(p) * 0.55 + noise(p * 2.03 + 7.1) * 0.3 + noise(p * 4.1 + 3.3) * 0.15; }\n"
            + "void main() {\n"
            + "  vec2 full = vec2(textureSize(depth, 0));\n"
            + "  vec2 uv = gl_FragCoord.xy / full;\n"
            + "  float hand = texelFetch(depth, ivec2(gl_FragCoord.xy), 0).r HAND_DEPTH ? 1.0 : 0.0;\n"
            + "  vec2 hs = 1.0 / vec2(textureSize(mask, 0));\n"
            + "  float t = 0.0;\n"
            + "  for (int k = 0; k < 12; k++) {\n"
            + "    float a = float(k) * 0.5235988;\n"
            + "    t += texture(mask, uv + vec2(cos(a), sin(a)) * hs * edge).r;\n"
            + "  }\n"
            + "  t /= 12.0;\n"
            + "  float w = texture(wide, uv).r;\n"
            + "  float time = look.z;\n"
            + "  int style = int(look.w + 0.5);\n"
            + "  float out1 = 1.0 - hand;\n"
            + "  float g;\n"
            + "  if (style == 1) {\n"                                   // outline: a clean line and a faint haze
            + "    g = smoothstep(0.02, 0.3, t) * 1.25 + w * 0.35;\n"
            + "  } else if (style == 2) {\n"                            // energy: the glow moves like flowing light
            + "    vec2 q = uv * vec2(full.x / full.y, 1.0) * 7.0;\n"
            + "    float n = fbm(q + vec2(time * 0.35, -time * 0.9));\n"
            + "    float n2 = fbm(q * 1.7 - vec2(time * 0.6, time * 1.3));\n"
            + "    g = w * (0.35 + 1.5 * n * n2 * 1.6) + t * 0.55;\n"
            + "  } else if (style == 3) {\n"                            // neon: a hot white core along the edge
            + "    g = w * 1.1 + smoothstep(0.05, 0.4, t) * 0.9;\n"
            + "  } else {\n"                                            // soft
            + "    g = w * 1.85 + t * 0.45;\n"
            + "  }\n"
            + "  g = 1.0 - exp(-g * 1.6);\n"                            // soft roll off, never harsh
            + "  float sweep = 0.5 + 0.5 * sin(uv.y * 4.0 - uv.x * 2.5 + time * 1.4);\n"
            + "  vec3 tint = mix(colA, colB, sweep);\n"
            + "  if (style == 3) tint = mix(tint, vec3(1.0), smoothstep(0.25, 0.6, t) * 0.55);\n"
            + "  vec3 glow = tint * g * look.x * out1;\n"
            + "  float rim = hand * clamp((1.0 - t) * 1.6, 0.0, 1.0) * look.y;\n"
            + "  glow += tint * rim * 0.8;\n"
            + "  glow = clamp(glow, 0.0, 1.0);\n"
            // a little coverage too, so the color still shows over bright things (daylight, snow)
            + "  color = vec4(glow, max(glow.r, max(glow.g, glow.b)) * 0.5);\n"
            + "}\n";

    private static boolean broken, ready;
    private static int vao, fbo, maskProg, blurProg, composeProg;
    private static int halfA, halfB, halfC, halfW, halfH;
    private static int coverageProg, coverage, tilesX, tilesY;
    private static int uBlurDir, uBlurRadius, uBlurScale, uBlurReach, uComposeScale, uComposeReach;
    private static int uColA, uColB, uLook, uEdge;

    private HandGlow() {
    }

    /** Whether the glow wants to run this frame (cheap: adapters call this first). */
    public static boolean wanted() {
        Fx.Frame f = Fx.FRAME;
        return look != null && !broken && f.firstPerson && !f.handHidden && f.alive;
    }

    /**
     * Runs on the framebuffer that's bound now (the main picture, right after the hands):
     * finds its color and depth textures itself. For versions where Minecraft keeps it bound.
     */
    public static void runOnBound(int width, int height) {
        if (!wanted()) {
            return;
        }
        try {
            int f = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            if (f == 0) {
                return;
            }
            if (GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT,
                    GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE) != GL11.GL_TEXTURE
                    || GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                    GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE) != GL11.GL_TEXTURE) {
                return;
            }
            int depth = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT,
                    GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
            int color = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                    GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
            run(color, depth, width, height);
        } catch (Throwable e) {
            fail(e);
        }
    }

    /** Runs over the given color and depth textures (width x height pixels). */
    public static void run(int colorTex, int depthTex, int width, int height) {
        run(colorTex, depthTex, width, height, false);
    }

    /** The depth convention is fixed for the lifetime of a Minecraft renderer. */
    public static void run(int colorTex, int depthTex, int width, int height, boolean reversedDepth) {
        Look l = look;
        if (l == null || broken || colorTex <= 0 || depthTex <= 0 || width < 8 || height < 8) {
            return;
        }
        Saved s = Saved.read();
        try {
            setup(width, height, reversedDepth);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glDisable(GL11.GL_STENCIL_TEST);
            GL11.glColorMask(true, true, true, true);
            GL30.glBindVertexArray(vao);
            for (int u = 0; u < 4; u++) {
                if (s.samplers[u] != 0) GL33.glBindSampler(u, 0);
            }
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
            GL11.glDisable(GL11.GL_BLEND);
            GL11.glViewport(0, 0, halfW, halfH);
            // 1: the shape, half size, into A
            attach(halfA);
            GL20.glUseProgram(maskProg);
            bind(0, depthTex);
            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
            // Keep coverage on the GPU. Nothing is read back or carried across frames.
            attach(coverage);
            GL11.glViewport(0, 0, tilesX, tilesY);
            GL20.glUseProgram(coverageProg);
            bind(0, halfA);
            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);

            float radius = Math.max(2f, 18f * l.size * height / 1080f);
            float edge = Math.max(1.2f, 2.6f * height / 1080f * Math.min(1.6f, l.size));
            int reach = (int) Math.ceil((Math.max(radius, edge) + 2) / 16f);
            // Sharp mask stays in A, blur across into B and down into C.
            // Empty tiles must be black when the next pass samples past a quad.
            attach(halfB);
            GL30.glClearBufferfv(GL11.GL_COLOR, 0, s.black);
            GL11.glViewport(0, 0, halfW, halfH);
            GL20.glUseProgram(blurProg);
            bind(3, coverage);
            GL20.glUniform1i(uBlurReach, reach);
            GL20.glUniform2f(uBlurScale, 32f / halfW, 32f / halfH);
            GL20.glUniform2f(uBlurDir, 1f, 0f);
            GL20.glUniform1f(uBlurRadius, radius);
            drawTiles();
            attach(halfC);
            GL30.glClearBufferfv(GL11.GL_COLOR, 0, s.black);
            bind(0, halfB);
            GL20.glUniform2f(uBlurDir, 0f, 1f);
            drawTiles();
            // Composite over the existing picture, preserving untouched pixels.
            attach(colorTex);
            GL11.glViewport(0, 0, width, height);
            GL11.glEnable(GL11.GL_BLEND);
            GL14.glBlendEquation(GL14.GL_FUNC_ADD);
            GL14.glBlendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
            GL20.glUseProgram(composeProg);
            bind(0, depthTex);
            bind(1, halfA);
            bind(2, halfC);
            GL20.glUniform1i(uComposeReach, reach);
            GL20.glUniform2f(uComposeScale, 64f / width, 64f / height);
            GL20.glUniform3f(uColA, ((l.colorA >> 16) & 255) / 255f, ((l.colorA >> 8) & 255) / 255f, (l.colorA & 255) / 255f);
            GL20.glUniform3f(uColB, ((l.colorB >> 16) & 255) / 255f, ((l.colorB >> 8) & 255) / 255f, (l.colorB & 255) / 255f);
            GL20.glUniform4f(uLook, l.intensity, l.inner, l.time * l.speed, l.style);
            GL20.glUniform1f(uEdge, edge);
            drawTiles();
        } catch (Throwable e) {
            fail(e);
        } finally {
            s.restore();
        }
    }

    private static void fail(Throwable e) {
        broken = true;
        System.err.println("[DART Client] hand glow turned off: " + e);
    }

    private static void drawTiles() {
        GL31.glDrawArraysInstanced(GL11.GL_TRIANGLE_STRIP, 0, 4, tilesX * tilesY);
    }

    private static void attach(int tex) {
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, tex, 0);
    }

    private static void bind(int unit, int tex) {
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + unit);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex);
    }

    private static void setup(int w, int h, boolean reversedDepth) {
        if (!ready) {
            // From 26.2 on, empty depth is zero. Specialize both passes once,
            // so their silhouettes match without a branch on every fragment.
            String depthTest = reversedDepth ? "> 0.0" : "< 0.99999";
            int vs = shader(GL20.GL_VERTEX_SHADER, VERT);
            try {
                maskProg = program(vs, MASK.replace("HAND_DEPTH", depthTest));
                coverageProg = program(vs, COVERAGE);
            } finally {
                GL20.glDeleteShader(vs);
            }
            int tiledVs = shader(GL20.GL_VERTEX_SHADER, TILES);
            try {
                blurProg = program(tiledVs, BLUR);
                composeProg = program(tiledVs, COMPOSE.replace("HAND_DEPTH", depthTest));
            } finally {
                GL20.glDeleteShader(tiledVs);
            }
            // depth, src and the apply pass's depth sampler all use unit zero by default.
            GL20.glUseProgram(blurProg);
            GL20.glUniform1i(GL20.glGetUniformLocation(blurProg, "coverage"), 3);
            uBlurScale = GL20.glGetUniformLocation(blurProg, "gridScale");
            uBlurReach = GL20.glGetUniformLocation(blurProg, "reach");
            uBlurDir = GL20.glGetUniformLocation(blurProg, "dir");
            uBlurRadius = GL20.glGetUniformLocation(blurProg, "radius");
            GL20.glUseProgram(composeProg);
            GL20.glUniform1i(GL20.glGetUniformLocation(composeProg, "coverage"), 3);
            GL20.glUniform1i(GL20.glGetUniformLocation(composeProg, "mask"), 1);
            GL20.glUniform1i(GL20.glGetUniformLocation(composeProg, "wide"), 2);
            uComposeScale = GL20.glGetUniformLocation(composeProg, "gridScale");
            uComposeReach = GL20.glGetUniformLocation(composeProg, "reach");
            uColA = GL20.glGetUniformLocation(composeProg, "colA");
            uColB = GL20.glGetUniformLocation(composeProg, "colB");
            uLook = GL20.glGetUniformLocation(composeProg, "look");
            uEdge = GL20.glGetUniformLocation(composeProg, "edge");
            vao = GL30.glGenVertexArrays();
            fbo = GL30.glGenFramebuffers();
            ready = true;
        }
        int hw = Math.max(1, (w + 1) / 2), hh = Math.max(1, (h + 1) / 2);
        if (halfA == 0 || hw != halfW || hh != halfH) {
            if (halfA != 0) {
                GL11.glDeleteTextures(halfA);
                GL11.glDeleteTextures(halfB);
                GL11.glDeleteTextures(halfC);
                GL11.glDeleteTextures(coverage);
            }
            halfA = texture(hw, hh);
            halfB = texture(hw, hh);
            halfC = texture(hw, hh);
            tilesX = (hw + 15) / 16;
            tilesY = (hh + 15) / 16;
            coverage = texture(tilesX, tilesY);
            halfW = hw;
            halfH = hh;
        }
    }

    private static int texture(int w, int h) {
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int t = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, t);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_R8, w, h, 0, GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12_CLAMP);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12_CLAMP);
        return t;
    }

    private static final int GL12_CLAMP = 0x812F;   // GL_CLAMP_TO_EDGE

    private static int shader(int type, String src) {
        int s = GL20.glCreateShader(type);
        GL20.glShaderSource(s, src);
        GL20.glCompileShader(s);
        if (GL20.glGetShaderi(s, GL20.GL_COMPILE_STATUS) == 0) {
            String log = GL20.glGetShaderInfoLog(s, 4096);
            GL20.glDeleteShader(s);
            throw new IllegalStateException("hand glow shader: " + log);
        }
        return s;
    }

    private static int program(int vs, String fragment) {
        int fs = shader(GL20.GL_FRAGMENT_SHADER, fragment);
        int p = GL20.glCreateProgram();
        GL20.glAttachShader(p, vs);
        GL20.glAttachShader(p, fs);
        GL20.glLinkProgram(p);
        GL20.glDetachShader(p, fs);
        GL20.glDetachShader(p, vs);
        GL20.glDeleteShader(fs);
        if (GL20.glGetProgrami(p, GL20.GL_LINK_STATUS) == 0) {
            String log = GL20.glGetProgramInfoLog(p, 4096);
            GL20.glDeleteProgram(p);
            throw new IllegalStateException("hand glow shader: " + log);
        }
        return p;
    }

    /** The OpenGL state this touches, as it was, to put back. */
    private static final class Saved {
        // Only initialized by the GL pass, never by disabling a module or leaving a world.
        private static final ThreadLocal<Saved> CACHE = ThreadLocal.withInitial(Saved::new);
        private final IntBuffer viewportBuffer = BufferUtils.createIntBuffer(16);
        private final java.nio.ByteBuffer maskBuffer = BufferUtils.createByteBuffer(16);
        int drawFbo, readFbo, program, vao, active, arrayBuffer;
        private final java.nio.FloatBuffer black = BufferUtils.createFloatBuffer(4);
        int[] tex = new int[4], samplers = new int[4], viewport = new int[4];
        boolean blend, depthTest, cull, scissor, stencil, depthMask;
        int srcRgb, dstRgb, srcA, dstA, eqRgb, eqA;
        boolean[] colorMask = new boolean[4];

        static Saved read() {
            Saved s = CACHE.get();
            s.drawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            s.readFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            s.program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
            s.vao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
            s.arrayBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
            s.active = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
            for (int u = 0; u < 4; u++) {
                GL13.glActiveTexture(GL13.GL_TEXTURE0 + u);
                s.tex[u] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
                s.samplers[u] = GL11.glGetInteger(GL33.GL_SAMPLER_BINDING);
            }
            GL13.glActiveTexture(s.active);
            IntBuffer I4 = s.viewportBuffer.clear();
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, I4);
            for (int i = 0; i < 4; i++) {
                s.viewport[i] = I4.get(i);
            }
            s.blend = GL11.glIsEnabled(GL11.GL_BLEND);
            s.depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
            s.cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
            s.scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
            s.stencil = GL11.glIsEnabled(GL11.GL_STENCIL_TEST);
            s.depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
            s.srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
            s.dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
            s.srcA = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
            s.dstA = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
            s.eqRgb = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB);
            s.eqA = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
            java.nio.ByteBuffer cm = s.maskBuffer.clear();
            GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, cm);
            for (int i = 0; i < 4; i++) {
                s.colorMask[i] = cm.get(i) != 0;
            }
            return s;
        }

        void restore() {
            try {
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFbo);
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFbo);
                GL20.glUseProgram(program);
                GL30.glBindVertexArray(vao);
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, arrayBuffer);
                for (int u = 0; u < 4; u++) {
                    GL13.glActiveTexture(GL13.GL_TEXTURE0 + u);
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex[u]);
                    if (samplers[u] != 0) GL33.glBindSampler(u, samplers[u]);
                }
                GL13.glActiveTexture(active);
                GL11.glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
                set(GL11.GL_BLEND, blend);
                set(GL11.GL_DEPTH_TEST, depthTest);
                set(GL11.GL_CULL_FACE, cull);
                set(GL11.GL_SCISSOR_TEST, scissor);
                set(GL11.GL_STENCIL_TEST, stencil);
                GL11.glDepthMask(depthMask);
                GL14.glBlendFuncSeparate(srcRgb, dstRgb, srcA, dstA);
                GL20.glBlendEquationSeparate(eqRgb, eqA);
                GL11.glColorMask(colorMask[0], colorMask[1], colorMask[2], colorMask[3]);
            } catch (Throwable e) {
                fail(e);
            }
        }

        private static void set(int cap, boolean on) {
            if (on) {
                GL11.glEnable(cap);
            } else {
                GL11.glDisable(cap);
            }
        }
    }
}
