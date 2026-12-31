package com.volatilelib.mod.core.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.volatilelib.mod.core.GasProperties;
import com.volatilelib.mod.core.platform.ScreenQuad;
import com.volatilelib.mod.core.sim.GasRegistry;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

/**
 * Renders gas by ray marching a 3D texture that has one texel per block. See {@code gas_volume.fsh}.
 *
 * <p>The texture is addressed by world position modulo its size, so moving the camera only updates the sections that
 * come into range. A second texture has one texel per section and is used to skip empty space.
 *
 * <p>Gas is drawn after everything else, with the light baked into the texture. This also avoids shader packs treating
 * it as stained glass.
 */
public final class GasVolumeRenderer {
    private static final int SIZE_X = 256;
    private static final int SIZE_Y = 128;
    private static final int SIZE_Z = 256;
    private static final int SLOTS_X = SIZE_X / 16;
    private static final int SLOTS_Y = SIZE_Y / 16;
    private static final int SLOTS_Z = SIZE_Z / 16;

    /**
     * Distance from the camera to the center of a section. Must be less than half of the texture and match RANGE in
     * {@code gas_volume.fsh}.
     */
    private static final int RANGE_XZ = 112;

    private static final int RANGE_Y = 48;
    private static final long REBUILD_BUDGET_NANOS = 2_000_000L;

    private static final int TRAIL_RANGE = 64;

    private static final long TRAIL_BUDGET_NANOS = 1_000_000L;

    /** Interval to rebuild sections. Needed for light changes, which don't mark them as dirty. */
    private static final int REFRESH_TICKS = 40;

    /** Density per block at COMMON_ALPHA. Must match DENSITY_SCALE in the shader. */
    private static final float DENSITY_SCALE = 0.4f;

    /**
     * Largest alpha for gases without {@link com.volatilelib.mod.api.GasLook#thickness GasLook.thickness}. Must match
     * COMMON_ALPHA in the shader.
     */
    private static final float COMMON_ALPHA = 240f / 255f;

    private static final float MIN_BRIGHTNESS = 0.2f;
    private static boolean nightVision = false;

    private static final Long2ObjectOpenHashMap<Section> SECTIONS = new Long2ObjectOpenHashMap<>();
    private static final Section[] SLOTS = new Section[SLOTS_X * SLOTS_Y * SLOTS_Z];
    private static final List<Section> PENDING = new ArrayList<>();
    private static final Matrix4f INVERSE = new Matrix4f();
    private static final Matrix4f VIEW = new Matrix4f();
    private static final Matrix4f PROJECTION = new Matrix4f();
    private static boolean matricesCaptured = false;

    private static final BlockPos.MutableBlockPos MUTABLE = new BlockPos.MutableBlockPos();

    private static ShaderInstance shader;
    private static int volumeTexture = 0;
    private static int occupancyTexture = 0;
    private static int noiseTexture = 0;
    private static VertexBuffer screenQuad;
    private static RenderTarget depthCopy;

    /**
     * The depth buffer before and after the translucent blocks. These blocks write depth, which would hide the gas
     * behind them.
     */
    private static RenderTarget opaqueDepth;

    private static RenderTarget translucentDepth;
    private static boolean opaqueCaptured;
    private static boolean translucentCaptured;
    private static ByteBuffer sectionBuffer;
    private static ByteBuffer singleByte;
    private static final int[] TEXELS = new int[GasTrail.CELLS];

    private GasVolumeRenderer() {}

    public static void useShader(ShaderInstance loaded) {
        shader = loaded;
    }

    /** Marks the section of a cell as dirty. Cells at the border also affect the neighbor section. */
    public static void markDirty(int blockX, int blockY, int blockZ) {
        int sx = SectionPos.blockToSectionCoord(blockX);
        int sy = SectionPos.blockToSectionCoord(blockY);
        int sz = SectionPos.blockToSectionCoord(blockZ);
        int fx = blockX & 15;
        int fy = blockY & 15;
        int fz = blockZ & 15;
        for (int dx = fx == 0 ? -1 : 0; dx <= (fx == 15 ? 1 : 0); dx++) {
            for (int dy = fy == 0 ? -1 : 0; dy <= (fy == 15 ? 1 : 0); dy++) {
                for (int dz = fz == 0 ? -1 : 0; dz <= (fz == 15 ? 1 : 0); dz++) {
                    markSectionDirty(sx + dx, sy + dy, sz + dz);
                }
            }
        }
    }

    public static void markSectionDirty(int x, int y, int z) {
        SECTIONS.computeIfAbsent(SectionPos.asLong(x, y, z), key -> new Section(x, y, z)).dirty = true;
    }

    /**
     * Marks a cell whose gas was moved by a body, to skip the transition. Otherwise gas seems to leak through the back
     * wall of a moving body.
     */
    static void markCarried(int x, int y, int z, int cell) {
        Section section = SECTIONS.get(SectionPos.asLong(x, y, z));
        if (section != null) {
            // Same order as the texture
            section.carried.set((cell >> 4 & 15) << 8 | (cell >> 8) << 4 | cell & 15);
        }
    }

    /** Discards the textures. Called when leaving a level. */
    public static void clear() {
        SECTIONS.clear();
        Arrays.fill(SLOTS, null);
        if (volumeTexture != 0) {
            GL11.glDeleteTextures(volumeTexture);
            GL11.glDeleteTextures(occupancyTexture);
            volumeTexture = 0;
            occupancyTexture = 0;
        }
    }

    /** Stores the camera matrices, which may be different at the end of the frame. */
    public static void captureMatrices(Matrix4f view, Matrix4f projection) {
        VIEW.set(view);
        PROJECTION.set(projection);
        matricesCaptured = true;
    }

    /** Called before rendering the translucent blocks. */
    public static void captureOpaqueDepth() {
        if (shader != null && anyOccupied()) {
            opaqueDepth = copyDepth(opaqueDepth);
            opaqueCaptured = true;
        }
    }

    /** Called after rendering the translucent blocks. Iris also calls this in the shadow pass, which is ignored. */
    public static void captureTranslucentDepth() {
        if (opaqueCaptured) {
            translucentDepth = copyDepth(translucentDepth);
            translucentCaptured = true;
        }
    }

    /** Copies the depth of the screen. Returns the previous framebuffer, which has to be bound again. */
    private static RenderTarget copyDepth(RenderTarget copy) {
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        if (copy == null || copy.width != main.width || copy.height != main.height) {
            if (copy != null) {
                copy.destroyBuffers();
            }
            copy = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
        }
        copy.copyDepthFrom(main);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
        return copy;
    }

    public static void render(Vec3 camera, float partialTick) {
        boolean seeThrough = opaqueCaptured && translucentCaptured;
        opaqueCaptured = false;
        translucentCaptured = false;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || shader == null || !matricesCaptured || SECTIONS.isEmpty() || !GasClientState.showTexture) {
            return;
        }
        ensureResources();
        rebuild(level, camera);
        if (!anyOccupied()) {
            return;
        }

        RenderTarget main = mc.getMainRenderTarget();
        depthCopy = copyDepth(depthCopy);
        main.bindWrite(false);
        RenderSystem.viewport(0, 0, main.width, main.height);

        // Screen to camera-relative world coordinates
        INVERSE.set(PROJECTION).mul(VIEW).invert();
        shader.safeGetUniform("InvViewProj").set(INVERSE);
        shader.safeGetUniform("CameraOffset")
                .set((float) floorMod(camera.x, SIZE_X), (float) floorMod(camera.y, SIZE_Y), (float)
                        floorMod(camera.z, SIZE_Z));
        shader.safeGetUniform("Time").set((float) (level.getGameTime() % 100_000L) + partialTick);
        shader.setSampler("DepthTex", depthCopy.getDepthTextureId());
        shader.setSampler("OpaqueDepthTex", (seeThrough ? opaqueDepth : depthCopy).getDepthTextureId());
        shader.setSampler("TranslucentDepthTex", (seeThrough ? translucentDepth : depthCopy).getDepthTextureId());

        RenderSystem.disableCull();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);

        screenQuad.bind();
        shader.apply();
        // BlendMode caches the last mode and may not enable blending again, which made the world black
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(
                GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        bindVolume(GL13.GL_TEXTURE8, GL12.GL_TEXTURE_3D, volumeTexture, "VolumeTex", 8);
        bindVolume(GL13.GL_TEXTURE9, GL12.GL_TEXTURE_3D, occupancyTexture, "OccupancyTex", 9);
        bindVolume(GL13.GL_TEXTURE10, GL12.GL_TEXTURE_3D, noiseTexture, "NoiseTex", 10);
        screenQuad.draw();
        shader.clear();
        VertexBuffer.unbind();

        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    private static double floorMod(double value, int size) {
        return value - size * Math.floor(value / size);
    }

    private static void bindVolume(int unit, int target, int texture, String uniform, int unitIndex) {
        GlStateManager._activeTexture(unit);
        GL11.glBindTexture(target, texture);
        GL20.glUniform1i(GL20.glGetUniformLocation(shader.getId(), uniform), unitIndex);
    }

    private static boolean anyOccupied() {
        for (Section section : SECTIONS.values()) {
            if (section.occupied) {
                return true;
            }
        }
        return false;
    }

    private static void ensureResources() {
        if (sectionBuffer == null) {
            sectionBuffer = MemoryUtil.memAlloc(16 * 16 * 16 * 4);
            singleByte = MemoryUtil.memAlloc(1);
        }
        if (screenQuad == null) {
            screenQuad = ScreenQuad.create();
        }
        resetUnpackState();
        if (volumeTexture == 0) {
            ByteBuffer zeros = MemoryUtil.memCalloc(SIZE_X * SIZE_Y * SIZE_Z * 4);
            volumeTexture = create3D(GL11.GL_RGBA8, GL11.GL_RGBA, SIZE_X, SIZE_Y, SIZE_Z, zeros);
            MemoryUtil.memFree(zeros);
            ByteBuffer slotZeros = MemoryUtil.memCalloc(SLOTS_X * SLOTS_Y * SLOTS_Z);
            occupancyTexture = create3D(GL30.GL_R8, GL11.GL_RED, SLOTS_X, SLOTS_Y, SLOTS_Z, slotZeros);
            MemoryUtil.memFree(slotZeros);
        }
        if (noiseTexture == 0) {
            int size = 32;
            ByteBuffer noise = MemoryUtil.memAlloc(size * size * size);
            noise.put(generateNoise(size)).flip();
            noiseTexture = create3D(GL30.GL_R8, GL11.GL_RED, size, size, size, noise);
            MemoryUtil.memFree(noise);
        }
    }

    private static void resetUnpackState() {
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glPixelStorei(GL12.GL_UNPACK_IMAGE_HEIGHT, 0);
        GL11.glPixelStorei(GL12.GL_UNPACK_SKIP_IMAGES, 0);
    }

    private static int create3D(int internalFormat, int format, int x, int y, int z, ByteBuffer data) {
        int texture = GL11.glGenTextures();
        GlStateManager._activeTexture(GL13.GL_TEXTURE8);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, texture);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL12.GL_TEXTURE_WRAP_R, GL11.GL_REPEAT);
        GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, internalFormat, x, y, z, 0, format, GL11.GL_UNSIGNED_BYTE, data);
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        return texture;
    }

    private static byte[] generateNoise(int size) {
        int[] cells = {4, 8, 16};
        float[] weights = {0.6f, 0.28f, 0.12f};
        float[] sum = new float[size * size * size];
        Random random = new Random(11L);
        for (int octave = 0; octave < cells.length; octave++) {
            int count = cells[octave];
            float[] grid = new float[count * count * count];
            for (int i = 0; i < grid.length; i++) {
                grid[i] = random.nextFloat();
            }
            for (int z = 0; z < size; z++) {
                for (int y = 0; y < size; y++) {
                    for (int x = 0; x < size; x++) {
                        sum[z * size * size + y * size + x] += weights[octave]
                                * sampleGrid(
                                        grid,
                                        count,
                                        x * count / (float) size,
                                        y * count / (float) size,
                                        z * count / (float) size);
                    }
                }
            }
        }
        byte[] bytes = new byte[sum.length];
        for (int i = 0; i < sum.length; i++) {
            bytes[i] = (byte) Math.round(Math.min(1f, Math.max(0f, sum[i])) * 255f);
        }
        return bytes;
    }

    private static float sampleGrid(float[] grid, int count, float x, float y, float z) {
        int x0 = (int) x;
        int y0 = (int) y;
        int z0 = (int) z;
        float fx = smooth(x - x0);
        float fy = smooth(y - y0);
        float fz = smooth(z - z0);
        float bottom = lerp(
                fy,
                lerp(fx, gridAt(grid, count, x0, y0, z0), gridAt(grid, count, x0 + 1, y0, z0)),
                lerp(fx, gridAt(grid, count, x0, y0 + 1, z0), gridAt(grid, count, x0 + 1, y0 + 1, z0)));
        float top = lerp(
                fy,
                lerp(fx, gridAt(grid, count, x0, y0, z0 + 1), gridAt(grid, count, x0 + 1, y0, z0 + 1)),
                lerp(fx, gridAt(grid, count, x0, y0 + 1, z0 + 1), gridAt(grid, count, x0 + 1, y0 + 1, z0 + 1)));
        return lerp(fz, bottom, top);
    }

    private static float gridAt(float[] grid, int count, int x, int y, int z) {
        return grid[(z % count) * count * count + (y % count) * count + (x % count)];
    }

    private static float smooth(float f) {
        return f * f * (3f - 2f * f);
    }

    private static float lerp(float f, float a, float b) {
        return a + (b - a) * f;
    }

    private static void rebuild(ClientLevel level, Vec3 camera) {
        long time = level.getGameTime();
        PENDING.clear();
        Iterator<Section> iterator = SECTIONS.values().iterator();
        while (iterator.hasNext()) {
            Section section = iterator.next();
            if (!level.hasChunk(section.x, section.z)) {
                release(section);
                iterator.remove();
                continue;
            }
            double dx = section.x * 16 + 8 - camera.x;
            double dy = section.y * 16 + 8 - camera.y;
            double dz = section.z * 16 + 8 - camera.z;
            section.distanceSqr = dx * dx + dy * dy + dz * dz;
            if (Math.abs(dx) > RANGE_XZ || Math.abs(dy) > RANGE_Y || Math.abs(dz) > RANGE_XZ) {
                // Out of range
                if (section.occupied) {
                    release(section);
                    section.dirty = true;
                }
                continue;
            }
            if (time >= section.nextRefresh) {
                section.dirty = true;
            }
            if (section.dirty) {
                PENDING.add(section);
            }
        }
        if (!PENDING.isEmpty()) {
            buildPending(level, time);
        }
        stepTrails(time);
    }

    private static void buildPending(ClientLevel level, long time) {
        PENDING.sort(Comparator.comparingDouble((Section s) -> s.distanceSqr));
        long deadline = System.nanoTime() + REBUILD_BUDGET_NANOS;
        for (Section section : PENDING) {
            if (!build(level, section, time)) {
                release(section);
                SECTIONS.remove(SectionPos.asLong(section.x, section.y, section.z));
            }
            if (System.nanoTime() > deadline) {
                break;
            }
        }
    }

    private static void stepTrails(long time) {
        long deadline = System.nanoTime() + TRAIL_BUDGET_NANOS;
        Iterator<Section> iterator = SECTIONS.values().iterator();
        while (iterator.hasNext()) {
            Section section = iterator.next();
            if (!section.occupied || section.trail == null || !section.trail.needsStep(time)) {
                continue;
            }
            section.trail.step(time);
            // A dirty section may still receive gas
            if (!section.dirty && section.trail.isEmpty()) {
                release(section);
                iterator.remove();
            } else {
                sectionBuffer.asIntBuffer().put(section.trail.shown);
                uploadSection(section);
            }
            if (System.nanoTime() > deadline) {
                return;
            }
        }
    }

    private static int slotOf(Section section) {
        return Math.floorMod(section.x, SLOTS_X)
                + Math.floorMod(section.y, SLOTS_Y) * SLOTS_X
                + Math.floorMod(section.z, SLOTS_Z) * SLOTS_X * SLOTS_Y;
    }

    private static void release(Section section) {
        if (!section.occupied) {
            return;
        }
        section.occupied = false;
        section.trail = null;
        int slot = slotOf(section);
        if (SLOTS[slot] == section) {
            SLOTS[slot] = null;
            setOccupancy(section, (byte) 0);
            MemoryUtil.memSet(sectionBuffer, 0);
            uploadSection(section);
        }
    }

    private static void setOccupancy(Section section, byte value) {
        singleByte.put(0, value);
        GlStateManager._activeTexture(GL13.GL_TEXTURE8);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, occupancyTexture);
        GL12.glTexSubImage3D(
                GL12.GL_TEXTURE_3D,
                0,
                Math.floorMod(section.x, SLOTS_X),
                Math.floorMod(section.y, SLOTS_Y),
                Math.floorMod(section.z, SLOTS_Z),
                1,
                1,
                1,
                GL11.GL_RED,
                GL11.GL_UNSIGNED_BYTE,
                singleByte);
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
    }

    private static void uploadSection(Section section) {
        GlStateManager._activeTexture(GL13.GL_TEXTURE8);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, volumeTexture);
        GL12.glTexSubImage3D(
                GL12.GL_TEXTURE_3D,
                0,
                Math.floorMod(section.x, SLOTS_X) * 16,
                Math.floorMod(section.y, SLOTS_Y) * 16,
                Math.floorMod(section.z, SLOTS_Z) * 16,
                16,
                16,
                16,
                GL11.GL_RGBA,
                GL11.GL_UNSIGNED_BYTE,
                sectionBuffer);
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
    }

    private static boolean build(ClientLevel level, Section section, long time) {
        section.dirty = false;
        section.nextRefresh = time + REFRESH_TICKS;

        int sectionIndex = level.getSectionIndexFromSectionY(section.y);
        if (sectionIndex < 0 || sectionIndex >= level.getSectionsCount()) {
            return false;
        }
        // A section without gas still needs to be built if a neighbor has some, because of the filtering
        ClientGasGrid.Cells own = ClientGasGrid.section(section.x, section.y, section.z);
        NEIGHBOR_SECTIONS[0] = ClientGasGrid.section(section.x, section.y + 1, section.z);
        NEIGHBOR_SECTIONS[1] = ClientGasGrid.section(section.x, section.y - 1, section.z);
        NEIGHBOR_SECTIONS[2] = ClientGasGrid.section(section.x + 1, section.y, section.z);
        NEIGHBOR_SECTIONS[3] = ClientGasGrid.section(section.x - 1, section.y, section.z);
        NEIGHBOR_SECTIONS[4] = ClientGasGrid.section(section.x, section.y, section.z + 1);
        NEIGHBOR_SECTIONS[5] = ClientGasGrid.section(section.x, section.y, section.z - 1);
        boolean anyNearby = own != null;
        for (ClientGasGrid.Cells neighbor : NEIGHBOR_SECTIONS) {
            anyNearby |= neighbor != null;
        }
        if (!anyNearby && section.trail == null) {
            return false;
        }
        boolean anyGas = false;
        float skyFactor = level.getSkyDarken(1f);
        LocalPlayer player = Minecraft.getInstance().player;
        nightVision = player != null && player.hasEffect(MobEffects.NIGHT_VISION);
        MemoryUtil.memSet(sectionBuffer, 0);
        for (int y = 0; y < 16 && anyNearby; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    // Order of glTexSubImage3D
                    int index = (z * 256 + y * 16 + x) * 4;
                    int cell = y << 8 | z << 4 | x;
                    if (own != null && own.first[cell] != 0) {
                        anyGas |= writeVoxel(level, section, index, own, cell, x, y, z, skyFactor);
                    } else if (extendIntoSolid(level, section, own, index, x, y, z, skyFactor)) {
                        anyGas = true;
                    }
                }
            }
        }
        if (section.distanceSqr <= TRAIL_RANGE * TRAIL_RANGE) {
            anyGas = leaveTrail(section, time);
        } else {
            section.trail = null;
        }
        section.built = true;
        if (!anyGas) {
            return false;
        }
        int slot = slotOf(section);
        Section previous = SLOTS[slot];
        if (previous != section) {
            if (previous != null) {
                previous.occupied = false;
                previous.trail = null;
                previous.dirty = true;
            }
            SLOTS[slot] = section;
            setOccupancy(section, (byte) 255);
        }
        section.occupied = true;
        uploadSection(section);
        return true;
    }

    /**
     * Replaces the values in {@code sectionBuffer} with the current step of the transition. Returns false if it is
     * empty.
     */
    private static boolean leaveTrail(Section section, long time) {
        sectionBuffer.asIntBuffer().get(TEXELS);
        if (section.trail == null) {
            section.trail = new GasTrail();
            // The gas was already there, so it shouldn't fade in
            if (section.built) {
                section.trail.snap(TEXELS);
            }
        }
        section.trail.snap(TEXELS, section.carried);
        section.carried.clear();
        section.trail.aim(TEXELS, time);
        section.trail.step(time);
        sectionBuffer.asIntBuffer().put(section.trail.shown);
        return !section.trail.isEmpty();
    }

    /**
     * Copies the density of neighbor gas into solid blocks. Otherwise the linear filter leaves a gap next to walls.
     */
    private static boolean extendIntoSolid(
            ClientLevel level,
            Section section,
            ClientGasGrid.Cells own,
            int index,
            int x,
            int y,
            int z,
            float skyFactor) {
        // Check the gas first, since it is faster than getting the block
        for (int i = 0; i < 6; i++) {
            int nx = x + NEIGHBORS[i][0];
            int ny = y + NEIGHBORS[i][1];
            int nz = z + NEIGHBORS[i][2];
            ClientGasGrid.Cells source =
                    nx >= 0 && nx < 16 && ny >= 0 && ny < 16 && nz >= 0 && nz < 16 ? own : NEIGHBOR_SECTIONS[i];
            if (source == null) {
                continue;
            }
            int cell = (ny & 15) << 8 | (nz & 15) << 4 | (nx & 15);
            if (source.first[cell] != 0 && isVisible(source, cell)) {
                int wx = section.x * 16 + x;
                int wy = section.y * 16 + y;
                int wz = section.z * 16 + z;
                BlockState state = level.getBlockState(MUTABLE.set(wx, wy, wz));
                if (state.isAir() || !state.isSolidRender(level, MUTABLE) || touchesOpenAir(level, wx, wy, wz)) {
                    return false;
                }
                return writeVoxel(level, section, index, source, cell, nx, ny, nz, skyFactor);
            }
        }
        return false;
    }

    /**
     * Returns whether the other side of the wall is clean air. Extending the gas into those walls makes it visible from
     * the outside.
     */
    private static boolean touchesOpenAir(ClientLevel level, int wx, int wy, int wz) {
        for (int[] offset : NEIGHBORS) {
            int ax = wx + offset[0];
            int ay = wy + offset[1];
            int az = wz + offset[2];
            if (ClientGasGrid.cell(ax, ay, az) != 0) {
                continue;
            }
            BlockState neighbor = level.getBlockState(MUTABLE.set(ax, ay, az));
            if (!neighbor.isSolidRender(level, MUTABLE)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isVisible(ClientGasGrid.Cells source, int cell) {
        if (GasRegistry.behavior(ClientGasGrid.gasOf(source.first[cell])).look() != null) {
            return true;
        }
        short[] others = source.others.get(cell);
        if (others != null) {
            for (short other : others) {
                if (GasRegistry.behavior(ClientGasGrid.gasOf(other)).look() != null) {
                    return true;
                }
            }
        }
        return false;
    }

    private static final int[][] NEIGHBORS = {{0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
    private static final ClientGasGrid.Cells[] NEIGHBOR_SECTIONS = new ClientGasGrid.Cells[6];

    private static void addGas(int value, float total) {
        com.volatilelib.mod.api.GasLook look =
                GasRegistry.behavior(ClientGasGrid.gasOf(value)).look();
        if (look == null) {
            return;
        }
        float red = look.red();
        float green = look.green();
        float blue = look.blue();
        float blockOpacity = look.opacity();
        // Level 0 starts at 20% of the density. Gases in the same cell share it, so that small amounts don't tint the
        // others
        float share = total <= 0f ? 1f : ClientGasGrid.amountOf(value) / total;
        // Thin gases start lower to fade out smoothly
        float least = 0.2f * look.fullAt();
        float density = -(float) Math.log(1f - blockOpacity)
                * (least * share + (1f - least) * ClientGasGrid.levelOf(value) / 15f);
        mixDensity += density;
        mixThickness += density * look.thickness();
        mixRed += red * density;
        mixGreen += green * density;
        mixBlue += blue * density;
    }

    private static float mixDensity;
    private static float mixThickness;
    private static float mixRed;
    private static float mixGreen;
    private static float mixBlue;

    /**
     * Converts a density to the alpha of the texture. Linear up to 1, with the remaining range going up to
     * {@code MAX_THICKNESS}.
     */
    static float alphaOf(float density) {
        return density <= 1f
                ? density * COMMON_ALPHA
                : COMMON_ALPHA
                        + (1f - COMMON_ALPHA) * (density - 1f) / (com.volatilelib.mod.api.GasLook.MAX_THICKNESS - 1f);
    }

    private static boolean writeVoxel(
            ClientLevel level,
            Section section,
            int index,
            ClientGasGrid.Cells source,
            int cell,
            int x,
            int y,
            int z,
            float skyFactor) {
        mixDensity = 0f;
        mixThickness = 0f;
        mixRed = 0f;
        mixGreen = 0f;
        mixBlue = 0f;
        short[] others = source.others.isEmpty() ? null : source.others.get(cell);
        if (others == null) {
            addGas(source.first[cell], ClientGasGrid.amountOf(source.first[cell]));
        } else {
            float total = ClientGasGrid.amountOf(source.first[cell]);
            for (short other : others) {
                total += ClientGasGrid.amountOf(other);
            }
            addGas(source.first[cell], total);
            for (short other : others) {
                addGas(other, total);
            }
        }
        if (mixDensity <= 0f) {
            return false;
        }
        float red = mixRed / mixDensity;
        float green = mixGreen / mixDensity;
        float blue = mixBlue / mixDensity;
        float stored = alphaOf(
                Math.min(1f, mixDensity * GasProperties.opacityScale / DENSITY_SCALE) * mixThickness / mixDensity);

        // The light has to be baked, since the gas is drawn without the lightmap
        MUTABLE.set(section.x * 16 + x, section.y * 16 + y, section.z * 16 + z);
        float block = level.getBrightness(LightLayer.BLOCK, MUTABLE) / 15f;
        float sky = level.getBrightness(LightLayer.SKY, MUTABLE) / 15f * skyFactor;
        // Night vision
        float light = nightVision ? Math.max(0.85f, Math.max(block, sky)) : Math.max(block, sky);
        float brightness = MIN_BRIGHTNESS + (1f - MIN_BRIGHTNESS) * (float) Math.pow(light, 1.5);

        // Premultiplied, otherwise the filter darkens the edges
        sectionBuffer.put(index, (byte) Math.round(red * brightness * stored * 255f));
        sectionBuffer.put(index + 1, (byte) Math.round(green * brightness * stored * 255f));
        sectionBuffer.put(index + 2, (byte) Math.round(blue * brightness * stored * 255f));
        sectionBuffer.put(index + 3, (byte) Math.round(stored * 255f));
        return true;
    }

    private static final class Section {
        final int x;
        final int y;
        final int z;
        boolean dirty = true;
        boolean occupied = false;
        boolean built = false;

        /** Null if the section is far from the camera. */
        GasTrail trail;

        final BitSet carried = new BitSet();

        /** Spread over several frames. */
        long nextRefresh;

        double distanceSqr;

        Section(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.nextRefresh = Math.floorMod(x * 31 + y * 17 + z, REFRESH_TICKS);
        }
    }
}
