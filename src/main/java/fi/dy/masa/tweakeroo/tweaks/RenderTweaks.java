package fi.dy.masa.tweakeroo.tweaks;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import org.joml.Matrix4f;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.math.Vec3d;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.piston.PistonHandler;
import net.minecraft.client.MinecraftClient;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.profiler.Profiler;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import fi.dy.masa.malilib.render.RenderUtils;
import fi.dy.masa.malilib.util.Color4f;
import fi.dy.masa.malilib.util.InfoUtils;
import fi.dy.masa.malilib.util.restrictions.UsageRestriction;
import fi.dy.masa.tweakeroo.Reference;
import fi.dy.masa.tweakeroo.Tweakeroo;
import fi.dy.masa.tweakeroo.config.Configs;
import fi.dy.masa.tweakeroo.config.FeatureToggle;
import fi.dy.masa.tweakeroo.config.Hotkeys;
import fi.dy.masa.tweakeroo.mixin.block.IMixinPistonBlock;
import fi.dy.masa.tweakeroo.world.FakeChunk;
import fi.dy.masa.tweakeroo.world.FakeWorld;

/**
 * Copied From Tweak Fork by Andrew54757
 */
public class RenderTweaks
{
    private static final ConcurrentHashMap<Long, ListMapEntry> SELECTIVE_BLACKLIST = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, ListMapEntry> SELECTIVE_WHITELIST = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, ListMapEntry> CACHED_LIST = new ConcurrentHashMap<>();

    public static final int PASSTHROUGH = 1024;

    private static final Color4f colorPos1 = new Color4f(1f, 0.0625f, 0.0625f);
    private static final Color4f colorPos2 = new Color4f(0.0625f, 0.0625f, 1f);
    private static final Color4f sideColor = Color4f.fromColor(0x30FFFFFF);
    private static final Color4f colorOverlapping = new Color4f(1f, 0.0625f, 1f);
    private static final Color4f colorX = new Color4f(1f, 0.25f, 0.25f);
    private static final Color4f colorY = new Color4f(0.25f, 1f, 0.25f);
    private static final Color4f colorZ = new Color4f(0.25f, 0.25f, 1f);
    private static final Color4f colorLooking = new Color4f(1.0f, 1.0f, 1.0f, 0.6f);
    private static final Color4f colorWhitelist = new Color4f(0.1f, 0.7f, 0.1f, 0.25f);
    private static final Color4f colorBlacklist = new Color4f(0.7f, 0.1f, 0.1f, 0.25f);
    private static Color4f colorSearch = new Color4f(0.9f, 0f, 0.7f, 0.25f);

    public static Selection AREA_SELECTION = new Selection();
    public static BlockPos posLookingAt = null;
    //public static Framebuffer endframebuffer = new SimpleFramebuffer(1, 1, true);

    public static long LAST_CHECK = 0;

    private static UsageRestriction.ListType previousType = (UsageRestriction.ListType) Configs.Lists.SELECTIVE_BLOCKS_LIST_TYPE.getOptionListValue();
    private static boolean previousSelectiveToggle = FeatureToggle.TWEAK_SELECTIVE_BLOCKS_RENDERING.getBooleanValue();

    private static DynamicRegistryManager.Immutable dynamicRegistryManager;
    private static FakeWorld fakeWorld;
    private static ClientWorld sourceWorld;

    public static void setDynamicRegistryManager(@Nullable DynamicRegistryManager.Immutable immutable)
    {
        if (immutable == null)
        {
            return;
        }

        dynamicRegistryManager = immutable;
    }

    public static DynamicRegistryManager.Immutable getDynamicRegistryManager()
    {
        return dynamicRegistryManager;
    }

    public static void clearWorld()
    {
        fakeWorld = null;
        sourceWorld = null;
        dynamicRegistryManager = null;
        posLookingAt = null;
        CACHED_LIST.clear();
    }

    public static void resetWorld(int loadDistance)
    {
        clearWorld();
        ClientWorld world = MinecraftClient.getInstance().world;
        if (world == null) return;
        dynamicRegistryManager = world.getRegistryManager().toImmutable();
        fakeWorld = new FakeWorld(dynamicRegistryManager, loadDistance);
        sourceWorld = world;
        var player = MinecraftClient.getInstance().player;
        if (player != null) fakeWorld.getChunkManager().setChunkMapCenter(player.getChunkPos().x, player.getChunkPos().z);
        cacheActiveList();
    }

    public static void ensureWorld(int loadDistance)
    {
        if (fakeWorld == null || MinecraftClient.getInstance().world != sourceWorld) resetWorld(loadDistance);
        else fakeWorld.getChunkManager().updateLoadDistance(loadDistance);
    }

    public static FakeWorld getFakeWorld()
    {
        if (fakeWorld == null || sourceWorld != MinecraftClient.getInstance().world)
            resetWorld(MinecraftClient.getInstance().options.getViewDistance().getValue());
        return fakeWorld;
    }

    public static void onChunkData(ClientWorld world, int chunkX, int chunkZ)
    {
        if (world == null || world != MinecraftClient.getInstance().world) return;
        FakeWorld cache = getFakeWorld();
        if (cache == null) return;
        // A full chunk packet supersedes the cached previous contents, including block entities.
        cache.getChunkManager().unloadChunk(chunkX, chunkZ);
        if (!FeatureToggle.TWEAK_SELECTIVE_BLOCKS_RENDERING.getBooleanValue()) return;
        UsageRestriction.ListType type = activeListType();
        if (type == UsageRestriction.ListType.NONE || (type == UsageRestriction.ListType.BLACKLIST && SELECTIVE_BLACKLIST.isEmpty())) return;
        WorldChunk chunk = world.getChunkManager().getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
        if (chunk == null) return;
        BlockPos.Mutable pos = new BlockPos.Mutable();
        ChunkSection[] sections = chunk.getSectionArray();
        for (int i = 0; i < sections.length; ++i)
        {
            ChunkSection section = sections[i];
            if (section == null || section.isEmpty()) continue;
            int y0 = world.sectionIndexToCoord(i) << 4;
            for (int y=0; y<16; y++)
            for (int z=0; z<16; z++)
            for (int x=0; x<16; x++)
            {
                BlockState state = section.getBlockState(x, y, z);
                if (state.isAir()) continue;
                pos.set((chunkX << 4) + x, y0 + y, (chunkZ << 4) + z);
                if (isPositionValidForRendering(pos)) continue;
                BlockEntity be = state.hasBlockEntity() ? chunk.getBlockEntity(pos) : null;
                chunk.setBlockState(pos, Blocks.AIR.getDefaultState(), false);
                setFakeBlockState(world, pos, state, be);
            }
        }
    }

    public static void onTick()
    {
        // Dumb rendundancy due to replaymod
        MinecraftClient mc = MinecraftClient.getInstance();
        if (FeatureToggle.TWEAK_AREA_SELECTOR.getBooleanValue())
        {
            if (mc.options.attackKey.isPressed())
            {
                select(false);
            }

            if (mc.options.useKey.isPressed())
            {
                select(true);
            }
        }

    }

    public static void render(Matrix4f posMatrix, Matrix4f projMatrix, Profiler profiler)
    {
        MinecraftClient mc = MinecraftClient.getInstance();
        float expand = 0.001f;
        float lineWidthBlockBox = 2f;

        if (FeatureToggle.TWEAK_AREA_SELECTOR.getBooleanValue()
            || FeatureToggle.TWEAK_SELECTIVE_BLOCKS_RENDER_OUTLINE.getBooleanValue())
        {

            if (FeatureToggle.TWEAK_AREA_SELECTOR.getBooleanValue())
            {
                updateLookingAt();
            }

            profiler.push(Reference.MOD_ID+"_render_tweaks");
            try
            {
                RenderUtils.color(1f, 1f, 1f, 1f);
                RenderUtils.setupBlend();
                RenderSystem.disableDepthTest();
                RenderSystem.depthMask(false);
                RenderSystem.enablePolygonOffset();
                RenderSystem.polygonOffset(-1.2f, -0.2f);
                RenderSystem.setShader(GameRenderer::getPositionColorProgram);
                if (FeatureToggle.TWEAK_SELECTIVE_BLOCKS_RENDER_OUTLINE.getBooleanValue())
                    renderLists(posMatrix, projMatrix, profiler);
                if (FeatureToggle.TWEAK_AREA_SELECTOR.getBooleanValue())
                {
                    if (posLookingAt != null) renderBlockOutline(posLookingAt, expand, lineWidthBlockBox, colorLooking, mc);
                    renderSelection(posMatrix, projMatrix, profiler, AREA_SELECTION);
                }
            }
            finally
            {
                RenderSystem.polygonOffset(0f, 0f);
                RenderSystem.disablePolygonOffset();
                RenderSystem.lineWidth(1f);
                RenderSystem.depthMask(true);
                RenderSystem.enableDepthTest();
                RenderSystem.enableCull();
                RenderSystem.disableBlend();
                profiler.pop();
            }
        }
    }

    private static BufferBuilder beginOverlay(VertexFormat.DrawMode mode, float width)
    {
        RenderSystem.lineWidth(width);
        BufferBuilder buffer = Tessellator.getInstance().getBuffer();
        buffer.begin(mode, VertexFormats.POSITION_COLOR);
        return buffer;
    }

    private static void finishOverlay(BufferBuilder buffer)
    {
        BufferBuilder.BuiltBuffer built = buffer.endNullable();
        if (built != null) BufferRenderer.drawWithGlobalProgram(built);
    }

    private static void renderLists(Matrix4f posMatrix, Matrix4f projMatrix, Profiler profiler)
    {
        profiler.push("lists");
        try
        {
            Vec3d camera = MinecraftClient.getInstance().gameRenderer.getCamera().getPos();
            BufferBuilder buffer = beginOverlay(VertexFormat.DrawMode.DEBUG_LINES, 2f);
            for (ListMapEntry entry : SELECTIVE_BLACKLIST.values())
                RenderUtils.drawBlockBoundingBoxOutlinesBatchedLines(entry.currentPosition, camera, colorBlacklist, 0.001, buffer);
            for (ListMapEntry entry : SELECTIVE_WHITELIST.values())
                RenderUtils.drawBlockBoundingBoxOutlinesBatchedLines(entry.currentPosition, camera, colorWhitelist, 0.001, buffer);
            finishOverlay(buffer);
        }
        finally { profiler.pop(); }
    }

    private static void renderBlockOutline(BlockPos pos, float expand, float width, Color4f color, MinecraftClient mc)
    {
        BufferBuilder buffer = beginOverlay(VertexFormat.DrawMode.DEBUG_LINES, width);
        RenderUtils.drawBlockBoundingBoxOutlinesBatchedLines(pos, mc.gameRenderer.getCamera().getPos(), color, expand, buffer);
        finishOverlay(buffer);
    }

    private static void renderAreaSides(BlockPos a, BlockPos b, Color4f color, Matrix4f posMatrix, MinecraftClient mc)
    {
        Vec3d c = mc.gameRenderer.getCamera().getPos();
        double e = 0.002;
        RenderSystem.disableCull();
        BufferBuilder buffer = beginOverlay(VertexFormat.DrawMode.QUADS, 1);
        RenderUtils.drawBoxAllSidesBatchedQuads(
                Math.min(a.getX(), b.getX()) - c.x - e, Math.min(a.getY(), b.getY()) - c.y - e,
                Math.min(a.getZ(), b.getZ()) - c.z - e, Math.max(a.getX(), b.getX()) - c.x + 1 + e,
                Math.max(a.getY(), b.getY()) - c.y + 1 + e, Math.max(a.getZ(), b.getZ()) - c.z + 1 + e, color, buffer);
        finishOverlay(buffer);
        RenderSystem.enableCull();
    }

    // Twelve axis-aligned edges, with the two selected endpoint cubes left unobscured.
    private static void renderEdges(BlockPos a, BlockPos b, float expand, float width,
                                    Color4f x, Color4f y, Color4f z, boolean overlap, MinecraftClient mc)
    {
        Vec3d c = mc.gameRenderer.getCamera().getPos();
        double[] camera = { c.x, c.y, c.z };
        int[] lo = { Math.min(a.getX(),b.getX()), Math.min(a.getY(),b.getY()), Math.min(a.getZ(),b.getZ()) };
        int[] hi = { Math.max(a.getX(),b.getX()), Math.max(a.getY(),b.getY()), Math.max(a.getZ(),b.getZ()) };
        Color4f[] colors = {x, y, z};
        BufferBuilder buffer = beginOverlay(VertexFormat.DrawMode.DEBUG_LINES, width);
        for (int axis=0; axis<3; axis++)
        for (int edge=0; edge<4; edge++)
        {
            int u=(axis+1)%3, v=(axis+2)%3;
            boolean maxU = (edge & 1) != 0, maxV = (edge & 2) != 0;
            int[] index=lo.clone();
            index[u]=maxU ? hi[u] : lo[u];
            index[v]=maxV ? hi[v] : lo[v];
            BlockPos start = new BlockPos(index[0],index[1],index[2]);
            index[axis]=hi[axis];
            BlockPos end = new BlockPos(index[0],index[1],index[2]);
            int from=lo[axis], to=hi[axis]+1;
            if (!overlap && (a.equals(start) || b.equals(start))) from++;
            if (!overlap && (a.equals(end) || b.equals(end))) to--;
            if (from >= to) continue;
            Color4f color = overlap ? (edge==0 ? x : edge==3 ? y : z) : colors[axis];
            double[] p = new double[3];
            p[u]=index[u]-camera[u]+(maxU ? 1+expand : -expand);
            p[v]=index[v]-camera[v]+(maxV ? 1+expand : -expand);
            p[axis]=from-camera[axis]-expand;
            buffer.vertex(p[0],p[1],p[2]).color(color.r,color.g,color.b,color.a).next();
            p[axis]=to-camera[axis]+expand;
            buffer.vertex(p[0],p[1],p[2]).color(color.r,color.g,color.b,color.a).next();
        }
        finishOverlay(buffer);
    }

    public static void updateLookingAt()
    {
        MinecraftClient mc = MinecraftClient.getInstance();

        if (mc.crosshairTarget instanceof BlockHitResult && mc.crosshairTarget.getType() == net.minecraft.util.hit.HitResult.Type.BLOCK)
        {
            posLookingAt = ((BlockHitResult) mc.crosshairTarget).getBlockPos();

            // use offset
            if (Hotkeys.AREA_SELECTION_OFFSET.getKeybind().isKeybindHeld())
            {
                posLookingAt = posLookingAt.offset(((BlockHitResult) mc.crosshairTarget).getSide());
            }
        }
        else
        {
            posLookingAt = null;
        }
    }

    public static void select(boolean pos2)
    {
        if (posLookingAt == null)
        {
            return;
        }
        if (pos2)
        {
            AREA_SELECTION.pos2 = posLookingAt;
        }
        else
        {
            AREA_SELECTION.pos1 = posLookingAt;
        }
    }

    public static boolean isInSelection(BlockPos pos)
    {
        if (AREA_SELECTION.pos1 == null || AREA_SELECTION.pos2 == null) return false;
        int minX = Math.min(AREA_SELECTION.pos1.getX(), AREA_SELECTION.pos2.getX());
        int minY = Math.min(AREA_SELECTION.pos1.getY(), AREA_SELECTION.pos2.getY());
        int minZ = Math.min(AREA_SELECTION.pos1.getZ(), AREA_SELECTION.pos2.getZ());
        int maxX = Math.max(AREA_SELECTION.pos1.getX(), AREA_SELECTION.pos2.getX());
        int maxY = Math.max(AREA_SELECTION.pos1.getY(), AREA_SELECTION.pos2.getY());
        int maxZ = Math.max(AREA_SELECTION.pos1.getZ(), AREA_SELECTION.pos2.getZ());

        return !(pos.getX() < minX || pos.getX() > maxX || pos.getY() < minY || pos.getY() > maxY || pos.getZ() < minZ
                || pos.getZ() > maxZ);
    }

    public static void addSelectionToList()
    {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.world == null)
        {
            return;
        }
        if (AREA_SELECTION.pos1 == null || AREA_SELECTION.pos2 == null)
        {
            InfoUtils.printActionbarMessage("Please set an area first");
            return;
        }
        UsageRestriction.ListType type = (UsageRestriction.ListType) Configs.Lists.SELECTIVE_BLOCKS_LIST_TYPE.getOptionListValue();

        if (type == UsageRestriction.ListType.NONE)
        {
            InfoUtils.printActionbarMessage("No list selected");
            return;
        }

        Iterator<BlockPos> iterator = BlockPos.iterate(AREA_SELECTION.pos1, AREA_SELECTION.pos2).iterator();
        int count = 0;
        ConcurrentHashMap<Long, ListMapEntry> list = (type == UsageRestriction.ListType.WHITELIST) ? SELECTIVE_WHITELIST
                                                                                                   : SELECTIVE_BLACKLIST;

        while (iterator.hasNext())
        {
            BlockPos pos = iterator.next().toImmutable();

            if (Configs.Generic.AREA_SELECTION_USE_ALL.getBooleanValue() || !mc.world.getBlockState(pos).isAir())
            {
                if (!list.containsKey(pos.asLong()))
                {
                    list.put(pos.asLong(), new ListMapEntry(pos));
                    count++;
                }
            }
        }
        rebuildStrings();
        InfoUtils.printActionbarMessage("Added " + count + " blocks");
    }

    public static void removeSelectionFromList()
    {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.world == null)
        {
            return;
        }
        if (AREA_SELECTION.pos1 == null || AREA_SELECTION.pos2 == null)
        {
            InfoUtils.printActionbarMessage("Please set an area first");
            return;
        }
        UsageRestriction.ListType type = (UsageRestriction.ListType) Configs.Lists.SELECTIVE_BLOCKS_LIST_TYPE.getOptionListValue();

        if (type == UsageRestriction.ListType.NONE)
        {
            InfoUtils.printActionbarMessage("No list selected");
            return;
        }

        Iterator<BlockPos> iterator = BlockPos.iterate(AREA_SELECTION.pos1, AREA_SELECTION.pos2).iterator();
        int count = 0;
        ConcurrentHashMap<Long, ListMapEntry> list = (type == UsageRestriction.ListType.WHITELIST) ? SELECTIVE_WHITELIST
                                                                                                   : SELECTIVE_BLACKLIST;

        while (iterator.hasNext())
        {
            BlockPos pos = iterator.next();
            if (list.containsKey(pos.asLong()))
            {
                list.remove(pos.asLong());
                count++;
            }

        }
        rebuildStrings();
        InfoUtils.printActionbarMessage("Removed " + count + " blocks");
    }

    // From litematica
    public static void renderSelection(Matrix4f posMatrix, Matrix4f projMatrix, Profiler profiler, Selection selection)
    {

        BlockPos pos1 = selection.pos1;
        BlockPos pos2 = selection.pos2;
        if (pos1 == null && pos2 == null)
        {
            return;
        }
        float expand = 0.001f;
        float lineWidthBlockBox = 2f;
        float lineWidthArea = 1.5f;

        MinecraftClient mc = MinecraftClient.getInstance();

        profiler.push("selection");

        if (pos1 != null && pos2 != null)
        {
            if (pos1.equals(pos2) == false)
            {
                renderEdges(pos1, pos2, 0.001f, lineWidthArea, colorX, colorY, colorZ, false, mc);

                renderAreaSides(pos1, pos2, sideColor, posMatrix, mc);

                renderBlockOutline(pos1, expand, lineWidthBlockBox, colorPos1, mc);
                renderBlockOutline(pos2, expand, lineWidthBlockBox, colorPos2, mc);
            }
            else
            {
                renderEdges(pos1, pos1, expand, lineWidthBlockBox, colorPos1, colorPos2, colorOverlapping, true, mc);
            }
        }
        else
        {
            if (pos1 != null)
            {
                renderBlockOutline(pos1, expand, lineWidthBlockBox, colorPos1, mc);
            }

            if (pos2 != null)
            {
                renderBlockOutline(pos2, expand, lineWidthBlockBox, colorPos2, mc);
            }
        }

        profiler.pop();
    }

    public static void onPistonEvent(BlockState state, World world, BlockPos pos, int type, int data)
    {
        if (!Configs.Generic.SELECTIVE_BLOCKS_TRACK_PISTONS.getBooleanValue()
            || (!FeatureToggle.TWEAK_SELECTIVE_BLOCKS_RENDERING.getBooleanValue()
            && !FeatureToggle.TWEAK_SELECTIVE_BLOCKS_RENDER_OUTLINE.getBooleanValue())
            || (SELECTIVE_WHITELIST.size() == 0 && SELECTIVE_BLACKLIST.size() == 0))
        {
            return;
        }

        if (type == 2)
        {
            return;
        }

        Direction pushDirection = Direction.byId(data & 7);

        PistonHandler pistonHandler = new PistonHandler(world, pos, pushDirection, type == 0);

        BlockState state2 = null;
        BlockEntity entity = null;
        BlockEntity entity2 = null;

        if (type != 0 && !((IMixinPistonBlock) state.getBlock()).getSticky())
        {
            return; // non sticky pistons do nothing
        }

        if (type != 0)
        {

            state2 = world.getBlockState(pos.offset(pushDirection)); // piston head
            entity = world.getBlockEntity(pos);
            entity2 = world.getBlockEntity(pos.offset(pushDirection));
            world.setBlockState(pos, Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
            world.setBlockState(pos.offset(pushDirection), Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
        }
        boolean moveSuccess = pistonHandler.calculatePush();

        if (type != 0)
        {
            world.setBlockState(pos, state, Block.FORCE_STATE);
            world.setBlockState(pos.offset(pushDirection), state2, Block.FORCE_STATE);
            if (entity != null)
            {
                world.addBlockEntity(entity);
            }
            if (entity2 != null)
            {
                world.addBlockEntity(entity2);
            }
        }

        boolean attatchedWhitelist = SELECTIVE_WHITELIST
                .containsKey(pos.offset(pushDirection, (type == 0) ? 1 : 2).asLong());
        boolean attatchedBlacklist = SELECTIVE_BLACKLIST
                .containsKey(pos.offset(pushDirection, (type == 0) ? 1 : 2).asLong());

        boolean whitelisted = SELECTIVE_WHITELIST.containsKey(pos.asLong());
        boolean blacklisted = SELECTIVE_BLACKLIST.containsKey(pos.asLong());

        if (type == 0)
        { // extending
            if (whitelisted)
            {
                if (attatchedWhitelist)
                {
                    SELECTIVE_WHITELIST.get(pos.offset(pushDirection).asLong()).preserve = true;
                }
                else
                {
                    SELECTIVE_WHITELIST.put(pos.offset(pushDirection, 1).asLong(),
                                            new ListMapEntry(pos.offset(pushDirection, 1)));
                }
            }
            if (blacklisted)
            {
                if (attatchedBlacklist)
                {
                    SELECTIVE_BLACKLIST.get(pos.offset(pushDirection).asLong()).preserve = true;
                }
                else
                {
                    SELECTIVE_BLACKLIST.put(pos.offset(pushDirection, 1).asLong(),
                                            new ListMapEntry(pos.offset(pushDirection, 1)));
                }
            }
        }
        if (moveSuccess)
        {
            // List<BlockPos> brokenBlocks = pistonHandler.getBrokenBlocks();
            List<BlockPos> movedBlocks = pistonHandler.getMovedBlocks();

            ArrayList<ListMapEntry> toMoveWhitelist = new ArrayList<ListMapEntry>();
            ArrayList<ListMapEntry> toMoveBlacklist = new ArrayList<ListMapEntry>();

            ArrayList<ListMapEntry> toAddWhitelist = new ArrayList<ListMapEntry>();
            ArrayList<ListMapEntry> toAddBlacklist = new ArrayList<ListMapEntry>();

            for (BlockPos p : movedBlocks)
            {
                long key = p.asLong();
                if (SELECTIVE_WHITELIST.containsKey(key))
                {
                    ListMapEntry entry = SELECTIVE_WHITELIST.get(key);
                    toMoveWhitelist.add(entry);

                    SELECTIVE_WHITELIST.remove(key);
                    if (entry.preserve)
                    {
                        entry.preserve = false;
                        toAddWhitelist.add(new ListMapEntry(p));
                    }
                }

                if (SELECTIVE_BLACKLIST.containsKey(key))
                {
                    ListMapEntry entry = SELECTIVE_BLACKLIST.get(key);
                    toMoveBlacklist.add(entry);

                    SELECTIVE_BLACKLIST.remove(key);
                    if (entry.preserve)
                    {
                        entry.preserve = false;
                        toAddBlacklist.add(new ListMapEntry(p));
                    }
                }
            }

            for (ListMapEntry p : toMoveWhitelist)
            {
                p.currentPosition = p.currentPosition.offset(pushDirection, (type == 0) ? 1 : -1);
                if (SELECTIVE_WHITELIST.containsKey(p.currentPosition.asLong()))
                {
                    p.preserve = true;
                }
                SELECTIVE_WHITELIST.put(p.currentPosition.asLong(), p);
            }

            for (ListMapEntry p : toMoveBlacklist)
            {
                p.currentPosition = p.currentPosition.offset(pushDirection, (type == 0) ? 1 : -1);
                if (SELECTIVE_BLACKLIST.containsKey(p.currentPosition.asLong()))
                {
                    p.preserve = true;
                }
                SELECTIVE_BLACKLIST.put(p.currentPosition.asLong(), p);
            }

            for (ListMapEntry p : toAddWhitelist)
            {
                SELECTIVE_WHITELIST.put(p.currentPosition.asLong(), p);
            }

            for (ListMapEntry p : toAddBlacklist)
            {
                SELECTIVE_BLACKLIST.put(p.currentPosition.asLong(), p);
            }
        }
        reloadSelective();
    }

    public static boolean isPositionValidForRendering(BlockPos pos)
    {
        return isPositionValidForRendering(pos.asLong());
    }

    public static boolean isPositionValidForRendering(long key)
    {
        if (!FeatureToggle.TWEAK_SELECTIVE_BLOCKS_RENDERING.getBooleanValue())
        {
            return true;
        }

        switch ((UsageRestriction.ListType) Configs.Lists.SELECTIVE_BLOCKS_LIST_TYPE.getOptionListValue())
        {
            case NONE:
                return true;
            case WHITELIST:
                return SELECTIVE_WHITELIST.containsKey(key);
            case BLACKLIST:
                return !SELECTIVE_BLACKLIST.containsKey(key);
        }

        return false;
    }

    public static void rebuildLists()
    {
        SELECTIVE_BLACKLIST.clear();
        SELECTIVE_WHITELIST.clear();
        putMapFromString(SELECTIVE_BLACKLIST, Configs.Lists.SELECTIVE_BLOCKS_BLACKLIST.getStringValue());
        putMapFromString(SELECTIVE_WHITELIST, Configs.Lists.SELECTIVE_BLOCKS_WHITELIST.getStringValue());

        reloadSelective();
    }

    private static UsageRestriction.ListType activeListType()
    {
        return (UsageRestriction.ListType) Configs.Lists.SELECTIVE_BLOCKS_LIST_TYPE.getOptionListValue();
    }

    private static ConcurrentHashMap<Long, ListMapEntry> activeList()
    {
        return activeListType() == UsageRestriction.ListType.WHITELIST ? SELECTIVE_WHITELIST : SELECTIVE_BLACKLIST;
    }

    private static void cacheActiveList()
    {
        CACHED_LIST.clear();
        previousType = activeListType();
        previousSelectiveToggle = FeatureToggle.TWEAK_SELECTIVE_BLOCKS_RENDERING.getBooleanValue();
        if (previousType != UsageRestriction.ListType.NONE) CACHED_LIST.putAll(activeList());
    }

    public static void updateSelectiveAtPos(BlockPos pos)
    {
        ClientWorld world = MinecraftClient.getInstance().world;
        if (world == null || world != sourceWorld || world.isOutOfHeightLimit(pos)) return;
        if (!world.getChunkManager().isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) return;
        BlockState state = world.getBlockState(pos);
        final int flags = Block.NOTIFY_ALL | Block.FORCE_STATE | PASSTHROUGH;
        if (isPositionValidForRendering(pos))
        {
            if (!state.isAir()) return;
            FakeChunk hidden = fakeWorld.getChunkManager().getChunkIfExists(pos.getX() >> 4, pos.getZ() >> 4);
            if (hidden == null) return;
            BlockState original = hidden.getBlockState(pos);
            if (original.isAir()) return;
            BlockEntity be = hidden.takeStoredBlockEntity(pos);
            hidden.setBlockState(pos, Blocks.AIR.getDefaultState(), false);
            world.setBlockState(pos, original, flags);
            if (be != null && original.hasBlockEntity())
            {
                be.cancelRemoval();
                world.addBlockEntity(be);
            }
        }
        else if (!state.isAir())
        {
            BlockEntity be = state.hasBlockEntity() ? world.getBlockEntity(pos) : null;
            world.setBlockState(pos, Blocks.AIR.getDefaultState(), flags);
            setFakeBlockState(world, pos, state, be);
        }
    }

    public static void reloadSelective()
    {
        MinecraftClient.getInstance().execute(RenderTweaks::reloadSelectiveInternal);
    }

    public static void reloadSelectiveInternal()
    {
        ClientWorld world = MinecraftClient.getInstance().world;
        UsageRestriction.ListType type = activeListType();
        boolean toggle = FeatureToggle.TWEAK_SELECTIVE_BLOCKS_RENDERING.getBooleanValue();
        if (world == null || sourceWorld != world || fakeWorld == null)
        {
            cacheActiveList();
            return;
        }

        boolean wasWhite = previousSelectiveToggle && previousType == UsageRestriction.ListType.WHITELIST;
        boolean nowWhite = toggle && type == UsageRestriction.ListType.WHITELIST;
        if (wasWhite != nowWhite)
        {
            // Whitelists can affect every block, not only the explicitly listed positions.
            ChunkPos center = fakeWorld.getChunkManager().getChunkMapCenter();
            int radius = fakeWorld.getChunkManager().getRadius();
            BlockPos.Mutable pos = new BlockPos.Mutable();
            for (int cx = center.x - radius; cx <= center.x + radius; cx++)
            for (int cz = center.z - radius; cz <= center.z + radius; cz++)
            {
                WorldChunk chunk = world.getChunkManager().getChunk(cx, cz, ChunkStatus.FULL, false);
                if (chunk == null) continue;
                FakeChunk hidden = fakeWorld.getChunkManager().getChunkIfExists(cx, cz);
                ChunkSection[] sections = chunk.getSectionArray();
                for (int i = 0; i < sections.length; i++)
                {
                    ChunkSection visibleSection = sections[i];
                    ChunkSection hiddenSection = hidden == null ? null : hidden.getSectionArray()[i];
                    if (visibleSection.isEmpty() && (hiddenSection == null || hiddenSection.isEmpty())) continue;
                    int y0 = world.sectionIndexToCoord(i) << 4;
                    for (int y=0; y<16; ++y)
                    for (int z=0; z<16; ++z)
                    for (int x=0; x<16; ++x)
                    {
                        if (visibleSection.getBlockState(x,y,z).isAir() &&
                             (hiddenSection == null || hiddenSection.getBlockState(x,y,z).isAir())) continue;
                        pos.set((cx << 4) + x, y0 + y, (cz << 4) + z);
                        updateSelectiveAtPos(pos);
                    }
                }
            }
        }
        else if (toggle || previousSelectiveToggle)
        {
            // Compare immutable coordinate keys: piston tracking mutates currentPosition in place.
            boolean modeChanged = type != previousType || toggle != previousSelectiveToggle;
            for (Long key : CACHED_LIST.keySet())
                if (modeChanged || !activeList().containsKey(key)) updateSelectiveAtPos(BlockPos.fromLong(key));
            if (type != UsageRestriction.ListType.NONE && toggle)
                for (Long key : activeList().keySet())
                    if (modeChanged || !CACHED_LIST.containsKey(key)) updateSelectiveAtPos(BlockPos.fromLong(key));
        }
        cacheActiveList();
    }

    public static void onLightUpdateEvent(int chunkX, int chunkZ, CallbackInfo ci)
    {
        if (true || !FeatureToggle.TWEAK_SELECTIVE_BLOCKS_RENDERING.getBooleanValue())
        {
            return;
        }

        UsageRestriction.ListType listtype = (UsageRestriction.ListType) Configs.Lists.SELECTIVE_BLOCKS_LIST_TYPE.getOptionListValue();

        if (listtype == UsageRestriction.ListType.NONE)
        {
            return;
        }

        MinecraftClient mc = MinecraftClient.getInstance();
        boolean found = false;
        if (mc != null && mc.world != null && mc.world.getLightingProvider() != null)
        {

            ConcurrentHashMap<Long, ListMapEntry> list = (listtype == UsageRestriction.ListType.WHITELIST) ? SELECTIVE_WHITELIST
                                                                                                           : SELECTIVE_BLACKLIST;

            int minX = chunkX * 16 - 1;
            int minZ = chunkZ * 16 - 1;
            int maxX = chunkX * 16 + 16;
            int maxZ = chunkZ * 16 + 16;

            for (ListMapEntry entry : list.values())
            {

                int x = entry.currentPosition.getX();
                int z = entry.currentPosition.getZ();
                if (x >= minX && z >= minZ && x <= maxX && z <= maxZ)
                {
                    found = true;
                    break;
                }
            }
        }
        if (found)
        {
            ci.cancel();
        }
    }

    public static void rebuildStrings()
    {
        String whitelist = getStringFromMap(SELECTIVE_WHITELIST);
        String blacklist = getStringFromMap(SELECTIVE_BLACKLIST);

        Configs.Lists.SELECTIVE_BLOCKS_WHITELIST.setValueFromString(whitelist);
        Configs.Lists.SELECTIVE_BLOCKS_BLACKLIST.setValueFromString(blacklist);
    }

    public static void putMapFromString(ConcurrentHashMap<Long, ListMapEntry> map, String str)
    {

        String[] parts = str.split("\\|");

        for (String part : parts)
        {
            String[] nums = part.split(",");

            if (nums.length < 3)
            {
                continue;
            }

            try
            {
                int x = Integer.parseInt(nums[0]);
                int y = Integer.parseInt(nums[1]);
                int z = Integer.parseInt(nums[2]);
                // System.out.println(x + "," + y + "," + z);
                BlockPos pos = new BlockPos(x, y, z);
                map.put(pos.asLong(), new ListMapEntry(pos, true));
            }
            catch (NumberFormatException e)
            {

                Tweakeroo.LOGGER.warn("Error while parsing int: {}", e.toString());
            }
        }
    }

    public static String getStringFromMap(ConcurrentHashMap<Long, ListMapEntry> map)
    {

        Iterator<ListMapEntry> iterator = map.values().iterator();
        ArrayList<String> entries = new ArrayList<String>();

        while (iterator.hasNext())
        {
            ListMapEntry entry = iterator.next();
            entries.add(entry.originalPosition.getX() + "," + entry.originalPosition.getY() + ","
                                + entry.originalPosition.getZ());
        }
        return String.join("|", entries);
    }

    public static Color4f getColorSearch()
    {
        return colorSearch;
    }

    public static void setColorSearch(Color4f colorSearch)
    {
        RenderTweaks.colorSearch = colorSearch;
    }

    public static class ListMapEntry
    {
        public final BlockPos originalPosition;
        public BlockPos currentPosition;
        public boolean preserve = false;

        ListMapEntry(BlockPos pos)
        {
            originalPosition = pos;
            currentPosition = pos;
        }

        ListMapEntry(BlockPos pos, boolean preserve)
        {
            this(pos);
            this.preserve = preserve;
        }
    }

    public static class Selection
    {
        public BlockPos pos1 = null;
        public BlockPos pos2 = null;
    }

    public static boolean onOpenScreen(Text name, ScreenHandlerType<?> screenHandlerType, int syncId)
    {
        LAST_CHECK = System.currentTimeMillis();
        return true;
    }

    public static void loadFakeChunk(int x, int z)
    {
        if (fakeWorld != null) fakeWorld.getChunkManager().loadChunk(x, z);
    }

    public static void setFakeBlockState(World realWorld, BlockPos pos, BlockState state, @Nullable BlockEntity be)
    {
        if (realWorld == null || realWorld != sourceWorld || fakeWorld == null || realWorld.isOutOfHeightLimit(pos)) return;
        int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
        FakeChunk chunk = fakeWorld.getChunkManager().getChunkIfExists(cx, cz);
        if (chunk == null)
        {
            if (state.isAir()) return;
            loadFakeChunk(cx, cz);
            chunk = fakeWorld.getChunkManager().getChunkIfExists(cx, cz);
            if (chunk == null) return;
        }
        chunk.setBlockState(pos, state, false);
        if (be != null) chunk.storeBlockEntity(be);
    }

    public static void unloadFakeChunk(int x, int z)
    {
        if (fakeWorld != null) fakeWorld.getChunkManager().unloadChunk(x, z);
    }
}
