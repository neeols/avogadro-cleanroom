package io.github.wurtzitane.avogadro.client;

import io.github.wurtzitane.avogadro.Avogadro;
import io.github.wurtzitane.avogadro.CommonProxy;
import io.github.wurtzitane.avogadro.Config;
import io.github.wurtzitane.avogadro.client.export.ExportCommand;
import io.github.wurtzitane.avogadro.client.export.MoleculeMediaExport;
import io.github.wurtzitane.avogadro.compat.CompatibilityHooks;
import io.github.wurtzitane.avogadro.molecule.MoleculeNetwork;
import io.github.wurtzitane.avogadro.molecule.MoleculeResources;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.client.event.ConfigChangedEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;

/**
 * Client-side proxy handling client-only initialization, event subscriptions, and lifecycle hooks.
 * <p>
 * Instantiated only by the CLIENT side of {@code @SidedProxy}.
 */
public final class ClientProxy extends CommonProxy {

    /** Queue of callbacks to run after the current screen closes. */
    private static final java.util.ArrayDeque<Runnable> SCREEN_RETURNS = new java.util.ArrayDeque<>();

    /**
     * Registers a callback action to execute after a screen is closed.
     *
     * @param action runnable action
     */
    static void afterScreenClosed(Runnable action) {
        SCREEN_RETURNS.addLast(action);
    }

    /** Client tick event handler processing queued screen return callbacks. */
    @SubscribeEvent
    public void clientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.START)
            MoleculeNetwork.tickClient();
        if (event.phase != TickEvent.Phase.START || SCREEN_RETURNS.isEmpty()) {
            return;
        }
        // A close callback runs before ModularUI finishes disposing its old screen.
        var actions = new java.util.ArrayList<>(SCREEN_RETURNS);
        SCREEN_RETURNS.clear();
        actions.forEach(Runnable::run);
    }

    /** Pending local hand interactions are coalesced before the next client tick opens a viewer. */
    private boolean itemViewerPending;

    /**
     * Opens generated molecule/atom items without changing ordinary item use or sending a viewer request to a server.
     */
    @net.minecraftforge.fml.common.eventhandler.SubscribeEvent
    public void inspectHeldItem(net.minecraftforge.event.entity.player.PlayerInteractEvent event) {
        if (!(event instanceof net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickItem
                || event instanceof net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock
                || event instanceof net.minecraftforge.event.entity.player.PlayerInteractEvent.EntityInteract
                || event instanceof net.minecraftforge.event.entity.player.PlayerInteractEvent.EntityInteractSpecific))
            return;
        var mc = Minecraft.getMinecraft();
        if (event.getEntityPlayer() != mc.player || !event.getWorld().isRemote || !mc.player.isSneaking()
                || event.getItemStack().getItem() != io.github.wurtzitane.avogadro.item.MoleculeItems.MODEL
                || mc.currentScreen != null)
            return;
        var stack = event.getItemStack().copy();
        var definition = io.github.wurtzitane.avogadro.item.MoleculeItems.resolve(stack,
                io.github.wurtzitane.avogadro.api.client.AvogadroClientApi.view());
        if (definition == null || AtomicPreview.supports(definition) && !Config.AUTO_LOAD_ELEMENTS.get())
            return;
        event.setCancellationResult(net.minecraft.util.EnumActionResult.SUCCESS);
        event.setCanceled(true);
        if (itemViewerPending)
            return;
        itemViewerPending = true;
        var world = mc.world;
        mc.addScheduledTask(() -> {
            itemViewerPending = false;
            if (mc.world != world || mc.currentScreen != null)
                return;
            var current = io.github.wurtzitane.avogadro.item.MoleculeItems.resolve(stack,
                    io.github.wurtzitane.avogadro.api.client.AvogadroClientApi.view());
            if (current == null)
                return;
            if (AtomicPreview.supports(current))
                MoleculeExaminer.openAtom(current);
            else
                MoleculeExaminer.open(current);
        });
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void openPeriodicTable() {
        PeriodicTableScreen.open();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void interactPeriodicTable(io.github.wurtzitane.avogadro.entity.PeriodicTableEntity entity,
            net.minecraft.entity.player.EntityPlayer player) {
        var client = Minecraft.getMinecraft();
        if (player != client.player || client.currentScreen != null) {
            return;
        }
        if (player.isSneaking()) {
            PeriodicTableScreen.open();
        } else {
            String category = PeriodicTableTarget.category(entity, client.getRenderPartialTicks());
            if (category != null) {
                io.github.wurtzitane.avogadro.network.PeriodicTableNetwork.requestCategoryFlash(entity, category);
                return;
            }
            int element = PeriodicTableTarget.element(entity, client.getRenderPartialTicks());
            if (element >= 0) {
                MoleculeExaminer.openElement(
                        io.github.wurtzitane.avogadro.api.ElementCatalog.byAtomicNumber(element).symbol(), null);
            }
        }
    }

    /** Applies a shared painting pulse using this viewer's color, speed and repeat count. */
    @Override
    public void flashPeriodicTable(int dimension, int entityId, java.util.UUID uuid, String category) {
        var client = Minecraft.getMinecraft();
        client.addScheduledTask(() -> {
            if (client.world == null || client.world.provider.getDimension() != dimension)
                return;
            var entity = client.world.getEntityByID(entityId);
            if (entity instanceof io.github.wurtzitane.avogadro.entity.PeriodicTableEntity table && !table.isDead
                    && table.getUniqueID().equals(uuid))
                PeriodicTableEntityRenderer.flashCategory(table, category);
        });
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public io.github.wurtzitane.avogadro.api.MoleculeView moleculeItemView() {
        // Integrated-server logic must never resolve client-only resource overrides.
        if (net.minecraftforge.fml.common.FMLCommonHandler.instance().getEffectiveSide().isServer()) {
            return super.moleculeItemView();
        }
        return io.github.wurtzitane.avogadro.molecule.MoleculeStore.view();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String moleculeItemName(io.github.wurtzitane.avogadro.molecule.MoleculeDef definition) {
        return io.github.wurtzitane.avogadro.item.MoleculeItems.displayName(definition);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void preInit() {
        UiPreviewCache.initialize(Minecraft.getMinecraft().gameDir.toPath().resolve("cache/avogadro/ui"));
        UiThemes.initialize(Config.configuration.getConfigFile().toPath().getParent().resolve("avogadro"));
        AvogadroKeys.register();
        PeriodicTableClient.init();
        CompatibilityHooks.initialize();
        MinecraftForge.EVENT_BUS.register(this);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void init() {
        // Native monitor discovery can initialize display services. Start it during
        // loading, so even driver-side first-use work is finished before a viewer opens.
        ViewerFramerate.prewarm();
        ViewerInitialization.prepare();
        ClientCommandHandler.instance.registerCommand(new ExportCommand());
        MinecraftForge.EVENT_BUS.register(new MoleculeMediaExport());
        ((IReloadableResourceManager) Minecraft.getMinecraft().getResourceManager())
                .registerReloadListener(manager -> MoleculeMediaExport.cancel());
        ((IReloadableResourceManager) Minecraft.getMinecraft().getResourceManager())
                .registerReloadListener(manager -> MoleculeRenderer.clearCaches());
        ((IReloadableResourceManager) Minecraft.getMinecraft().getResourceManager())
                .registerReloadListener(manager -> PixelFont.release());
        ((IReloadableResourceManager) Minecraft.getMinecraft().getResourceManager())
                .registerReloadListener(manager -> UiThemes.reload());
        ((IReloadableResourceManager) Minecraft.getMinecraft().getResourceManager())
                .registerReloadListener(ElementPalette.INSTANCE);
        // Registration immediately invokes the listener for the already-loaded packs.
        ((IReloadableResourceManager) Minecraft.getMinecraft().getResourceManager())
                .registerReloadListener(new MoleculeAssets());
        ((IReloadableResourceManager) Minecraft.getMinecraft().getResourceManager())
                .registerReloadListener(MoleculeCategoryStyle.INSTANCE);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void applyServerData(MoleculeResources.Data data) {
        applyServerData(data, MoleculeNetwork.clientGeneration());
    }

    /** Applies only snapshots owned by the still-current connection. */
    @Override
    public void applyServerData(MoleculeResources.Data data, long generation) {
        Minecraft.getMinecraft().addScheduledTask(() -> {
            if (MoleculeNetwork.clientGeneration() == generation)
                MoleculeClientStore.applyServerData(data);
        });
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void disconnect() {
        CasCommands.disconnect();
        SCREEN_RETURNS.clear();
        MoleculeMediaExport.cancel();
        MoleculeNetwork.resetClient();
        Minecraft.getMinecraft().addScheduledTask(() -> {
            if (Config.UI_CACHE_CLEAR_WORLD_LEAVE.get()) {
                UiPreviewCache.clear();
                CrystalPreviewCache.clear();
            }
            MoleculeRenderer.clearCaches();
            PixelFont.release();
            MoleculeCamera.resetAll();
            MoleculeClientStore.disconnect();
        });
    }

    /** Handles client disconnection events from the server. */
    @SubscribeEvent
    public void disconnected(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        disconnect();
    }

    /** Handles world unload events to clear client-side caches. */
    @SubscribeEvent
    public void worldUnloaded(WorldEvent.Unload event) {
        if (event.getWorld().isRemote) {
            Minecraft.getMinecraft().addScheduledTask(() -> {
                if (Config.UI_CACHE_CLEAR_WORLD_LEAVE.get()) {
                    UiPreviewCache.clear();
                    CrystalPreviewCache.clear();
                }
                MoleculeRenderer.clearCaches();
                PixelFont.release();
            });
        }
    }

    /** Applies the optional world-load policy only to client worlds, never to an integrated server world. */
    @SubscribeEvent
    public void worldLoaded(WorldEvent.Load event) {
        if (event.getWorld().isRemote && Config.UI_CACHE_CLEAR_WORLD_LOAD.get()) {
            Minecraft.getMinecraft().addScheduledTask(() -> {
                UiPreviewCache.clear();
                CrystalPreviewCache.clear();
                MoleculeRenderer.clearCaches();
            });
        }
    }

    /** Handles GUI open events to reset active rotations and cameras. */
    @SubscribeEvent
    public void screenChanged(GuiOpenEvent event) {
        MoleculeModelPreloader.opening(event);
        TooltipAtomControl.reset();
        MoleculeRotation.cancelActiveDrag();
        MoleculeCamera.resetAll();
    }

    /** Manages render tick frame budgets and caching resets. */
    @SubscribeEvent(priority = net.minecraftforge.fml.common.eventhandler.EventPriority.LOWEST)
    public void renderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            TooltipAtomControl.poll();
            FrameWorkBudget.beginFrame(ViewerFramerate.isActive()
                    ? ViewerFramerate.limit()
                    : Minecraft.getMinecraft().getLimitFramerate());
            MoleculeClientStore.pump();
            MoleculeModelPreloader.pump();
            MoleculeItemRenderer.beginFrame();
            MoleculeAnimationCache.beginFrame();
            MoleculeRotation.beginFrame();
            MoleculeCamera.beginFrame();
        } else {
            MoleculeRotation.endFrame();
            MoleculeCamera.endFrame();
            try {
                MoleculeAnimationCache.endFrame();
                FrameWorkBudget.beginExport();
                try {
                    io.github.wurtzitane.avogadro.client.export.MoleculeMediaExport.advance();
                } finally {
                    FrameWorkBudget.endExport();
                }
            } finally {
                FrameWorkBudget.endFrame();
            }
        }
    }

    /** Handles configuration change events and synchronizes rendering modes. */
    @SubscribeEvent
    public void configChanged(ConfigChangedEvent.OnConfigChangedEvent event) {
        if (Avogadro.MODID.equals(event.getModID())) {
            Config.RenderingMode previousMode = Config.RENDERING_MODE.get();
            boolean itemSlots = Config.RECIPE_ITEM_SLOTS.get();
            boolean cacheEnabled = Config.UI_CACHE_ENABLED.get();
            boolean diskEnabled = Config.UI_CACHE_PERSIST.get();
            Config.sync();
            if (itemSlots != Config.RECIPE_ITEM_SLOTS.get() && net.minecraftforge.fml.common.Loader.isModLoaded("jei"))
                io.github.wurtzitane.avogadro.compat.jei.MoleculeCategory.refreshItemSlots();
            if (cacheEnabled != Config.UI_CACHE_ENABLED.get() || diskEnabled != Config.UI_CACHE_PERSIST.get()) {
                MoleculeMediaExport.cancel();
                UiPreviewCache.clear();
                CrystalPreviewCache.clear();
                MoleculeRenderer.clearCaches();
            } else {
                UiPreviewCache.trim();
                CrystalPreviewCache.trim();
                if (UiPreviewCache.disk() != null) {
                    UiPreviewCache.disk().applyLimits();
                }
            }
            UiThemes.reload();
            // Presentation settings are either read per draw or already part of a cache key.
            if (previousMode != Config.RENDERING_MODE.get()) {
                MoleculeCamera.resetAll();
            }
        }
    }
}
