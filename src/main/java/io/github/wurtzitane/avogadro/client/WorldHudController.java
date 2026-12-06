package io.github.wurtzitane.avogadro.client;

import io.github.wurtzitane.avogadro.Config;
import io.github.wurtzitane.avogadro.molecule.MoleculeDef;
import io.github.wurtzitane.avogadro.molecule.MoleculeStore;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.IFluidBlock;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import org.lwjgl.opengl.Display;

/** Input applies to world HUDs only; inventory tooltips never consult this controller. */
public final class WorldHudController {

    /** Current client world instance. */
    private static World world;

    /** Current network connection reference. */
    private static Object connection;

    /** World generation counter for cache tracking. */
    private static long generation;

    /** Toggle state flag for HUD visibility. */
    private static boolean toggled;

    /** Previous HUD mode configuration setting. */
    private static Config.HudMode previousMode;

    /** Previous HUD key code. */
    private static int previousKey;

    public WorldHudController() {}

    /**
     * Handles client tick events to update world HUD toggle state and key triggers.
     *
     * @param event client tick event
     */
    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END)
            return;
        refreshWorld();
        Minecraft minecraft = Minecraft.getMinecraft();
        Config.HudMode mode = Config.WORLD_HUD_MODE.get();
        int key = AvogadroKeys.WORLD_HUD.getKeyCode();
        boolean pressed = false;
        // A complete tap can arrive between ticks, after the held state has already cleared.
        while (AvogadroKeys.WORLD_HUD.isPressed())
            pressed = !pressed;
        if (mode != previousMode || key != previousKey) {
            toggled = false;
            previousMode = mode;
            previousKey = key;
        }
        if (world == null || !focused() || minecraft.currentScreen != null || !Config.WORLD_HUD_ENABLED.get()) {
            toggled = false;
            return;
        }
        if (mode == Config.HudMode.TOGGLE && key != 0 && pressed)
            toggled = !toggled;
    }

    /**
     * Checks whether the specified HUD provider is currently active and enabled.
     *
     * @param provider hud provider target
     * @return {@code true} if active, {@code false} otherwise
     */
    public static boolean active(Config.HudProvider provider) {
        refreshWorld();
        Minecraft minecraft = Minecraft.getMinecraft();
        if (world == null || !focused() || minecraft.currentScreen != null || !Config.WORLD_HUD_ENABLED.get()
                || AvogadroKeys.WORLD_HUD.getKeyCode() == 0 || selectedProvider() != provider)
            return false;
        return Config.WORLD_HUD_MODE.get() == Config.HudMode.HOLD ? AvogadroKeys.isWorldHudDown() : toggled;
    }

    /** AUTO deliberately selects one adapter, leaving every host's own text untouched. */
    public static Config.HudProvider selectedProvider() {
        Config.HudProvider requested = Config.WORLD_HUD_PROVIDER.get();
        if (requested != Config.HudProvider.AUTO)
            return requested;
        return Loader.isModLoaded("theoneprobe") ? Config.HudProvider.PROBE : Config.HudProvider.WAILA;
    }

    /**
     * Returns the current world generation revision counter.
     *
     * @return revision that changes when the client world or connection changes
     */
    public static long generation() {
        refreshWorld();
        return generation;
    }

    /**
     * Checks whether the Minecraft client window has focus and input attention.
     *
     * @return {@code true} if focused, {@code false} otherwise
     */
    private static boolean focused() {
        // With pauseOnLostFocus disabled Minecraft can retain its input flag
        // after Alt-Tab. A latched HUD must still release when the window loses focus.
        return Minecraft.getMinecraft().inGameHasFocus && Display.isActive();
    }

    /** Refreshes world and connection state references, incrementing generation on change. */
    private static void refreshWorld() {
        Minecraft minecraft = Minecraft.getMinecraft();
        if (world == minecraft.world && connection == minecraft.getConnection())
            return;
        world = minecraft.world;
        connection = minecraft.getConnection();
        generation++;
        toggled = false;
    }

    /** Existing item/container matching, or a fluid identified directly by the world block. */
    public static MoleculeDef match(World world, BlockPos pos, RayTraceResult hit, ItemStack pick) {
        if (world == null || !world.isRemote || pos == null || !world.isBlockLoaded(pos))
            return null;
        IBlockState state = world.getBlockState(pos);
        Block block = state.getBlock();
        Fluid fluid = fluid(state);
        ResourceLocation id = fluid == null ? null : MoleculeStore.lookup(fluid);
        if (id == null) {
            ItemStack stack = pick;
            if (stack == null) {
                if (hit == null || Minecraft.getMinecraft().player == null)
                    return null;
                stack = block.getPickBlock(state, hit, world, pos, Minecraft.getMinecraft().player);
            }
            id = MoleculeStore.lookup(stack);
        }
        MoleculeDef definition = id == null ? null : MoleculeStore.get(id);
        return definition;
    }

    /**
     * Finds the fluid surface before the host's current target without changing its block information.
     *
     * @param world current client world
     * @param hit host ray trace target
     * @return matching fluid molecule, or {@code null}
     */
    public static MoleculeDef matchAimedFluid(World world, RayTraceResult hit) {
        Minecraft minecraft = Minecraft.getMinecraft();
        if (world == null || world != minecraft.world || !world.isRemote || hit == null || hit.hitVec == null
                || hit.typeOfHit != RayTraceResult.Type.BLOCK)
            return null;
        var camera = minecraft.getRenderViewEntity();
        if (camera == null || camera.world != world)
            return null;
        var start = camera.getPositionEyes(minecraft.getRenderPartialTicks());
        FluidTarget surface = matchedFluid(world, start, hit);
        return surface == null ? null : surface.definition;
    }

    /**
     * Supplies a matched fluid target only when the active host has no block or entity target.
     *
     * @param world host client world
     * @param start host ray origin
     * @param end host ray endpoint, including its reach limit
     * @param hit original host target
     * @param provider host HUD provider
     * @return original target, or a matched fluid surface within the same ray
     */
    public static RayTraceResult targetWithFluid(World world, Vec3d start, Vec3d end, RayTraceResult hit,
            Config.HudProvider provider) {
        Minecraft minecraft = Minecraft.getMinecraft();
        if (minecraft == null)
            return hit;
        refreshWorld();
        if ((hit != null && hit.typeOfHit != RayTraceResult.Type.MISS) || world == null || world != minecraft.world
                || !world.isRemote || !active(provider))
            return hit;
        FluidTarget surface = matchedFluid(world, start, end);
        return surface == null ? hit : surface.hit;
    }

    private static FluidTarget matchedFluid(World world, Vec3d start, Vec3d end) {
        RayTraceResult surface = world.rayTraceBlocks(start, end, true, false, false);
        return matchedSurface(world, surface);
    }

    private static FluidTarget matchedFluid(World world, Vec3d start, RayTraceResult hit) {
        // A surface endpoint can lie in the adjacent air block when traced again.
        FluidTarget direct = matchedSurface(world, hit);
        return direct != null ? direct : matchedFluid(world, start, hit.hitVec);
    }

    private static FluidTarget matchedSurface(World world, RayTraceResult surface) {
        if (surface == null || surface.typeOfHit != RayTraceResult.Type.BLOCK
                || !world.isBlockLoaded(surface.getBlockPos()))
            return null;
        Fluid fluid = fluid(world.getBlockState(surface.getBlockPos()));
        ResourceLocation id = fluid == null ? null : MoleculeStore.lookup(fluid);
        MoleculeDef definition = id == null ? null : MoleculeStore.get(id);
        return definition == null ? null : new FluidTarget(surface, definition);
    }

    private record FluidTarget(RayTraceResult hit, MoleculeDef definition) {
    }

    private static Fluid fluid(IBlockState state) {
        Block block = state.getBlock();
        Fluid fluid = block instanceof IFluidBlock fluidBlock
                ? fluidBlock.getFluid()
                : FluidRegistry.lookupFluidForBlock(block);
        if (fluid == null && block == Blocks.FLOWING_WATER)
            fluid = FluidRegistry.WATER;
        if (fluid == null && block == Blocks.FLOWING_LAVA)
            fluid = FluidRegistry.LAVA;
        return fluid;
    }
}
