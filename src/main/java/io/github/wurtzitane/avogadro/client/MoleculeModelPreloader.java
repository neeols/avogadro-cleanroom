package io.github.wurtzitane.avogadro.client;

import java.io.IOException;
import java.util.List;

import io.github.wurtzitane.avogadro.Avogadro;
import io.github.wurtzitane.avogadro.Config;
import io.github.wurtzitane.avogadro.molecule.MoleculeDef;
import io.github.wurtzitane.avogadro.molecule.MoleculeStore;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.client.event.GuiOpenEvent;

/** Client-owned preparation of a complete, retained catalog before model menus become visible. */
final class MoleculeModelPreloader {
    private static List<MoleculeDef> definitions = List.of();
    private static long revision = -1, paletteRevision = -1, gpuGeneration = -1;
    private static int index, detail, minimum, tierIndex, memory, previewMemory;
    private static int[] tiers = new int[0];
    private static boolean cubic, skipped;
    private static String failure;
    private static final java.util.concurrent.ConcurrentHashMap<MoleculeDef, InspectionModelData> inspections = new java.util.concurrent.ConcurrentHashMap<>();
    private static final PreviewPreparation<InspectionModelData> inspectionPreparation = new PreviewPreparation<>();
    private static MoleculeDef preparingInspection;
    private static long inspectionBytes;

    private MoleculeModelPreloader() {}

    /** Releases catalog ownership when definitions, resources or the render context are replaced. */
    static void clear() {
        inspectionPreparation.close();
        preparingInspection = null;
        inspections.clear();
        inspectionBytes = 0;
        definitions = List.of();
        revision = paletteRevision = gpuGeneration = -1;
        index = tierIndex = 0;
        failure = null;
        skipped = false;
        GpuMoleculeCache.releasePreload();
        AtomicPreview.clear();
    }

    /** Advances bounded CPU preparation and GPU uploads on the normal client render thread. */
    static void pump() {
        Minecraft mc = Minecraft.getMinecraft();
        if (!Config.PRELOAD_MODELS.get()) {
            if (revision != -1)
                clear();
            return;
        }
        MoleculeRenderer.checkCaches();
        var palette = ElementPalette.snapshot();
        long currentGpu = GpuMoleculeCache.generation();
        if (revision != MoleculeStore.revision() || paletteRevision != palette.revision() || gpuGeneration != currentGpu
                || cubic != Config.CUBIC_ATOMS.get() || detail != MeshQuality.maximum()
                || minimum != MeshQuality.forRadius(0) || memory != Config.PRELOAD_MEMORY_MIB.get()
                || previewMemory != Config.UI_CACHE_MEMORY_MIB.get()) {
            clear();
            revision = MoleculeStore.revision();
            paletteRevision = palette.revision();
            gpuGeneration = currentGpu;
            cubic = Config.CUBIC_ATOMS.get();
            detail = MeshQuality.maximum();
            minimum = MeshQuality.forRadius(0);
            tiers = java.util.Arrays.stream(MeshQuality.TIERS)
                    .filter(tier -> tier != 14 && tier >= minimum && tier <= detail).toArray();
            memory = Config.PRELOAD_MEMORY_MIB.get();
            previewMemory = Config.UI_CACHE_MEMORY_MIB.get();
            definitions = List.copyOf(MoleculeStore.all());
            try {
                long atomBytes = 0;
                for (MoleculeDef definition : definitions)
                    if (AtomicPreview.supports(definition)) {
                        var configuration = definition.inspection().atom(definition.structure(), 0);
                        if (configuration != null)
                            atomBytes = Math.addExact(atomBytes,
                                    65536L + 256L * (configuration.massNumber() + configuration.electrons()));
                    }
                long remaining = (long) memory * 1024 * 1024 - atomBytes;
                if (remaining < 1024 * 1024)
                    throw new IllegalStateException(
                            "Atomic previews exceed Preload memory. Increase the limit or turn off model preloading.");
                inspectionBytes = atomBytes;
                GpuMoleculeCache.beginPreload(Math.multiplyExact(definitions.size(), tiers.length),
                        (int) (remaining / (1024 * 1024)));
                AtomicPreview.clear();
                AtomicPreview.retainCatalog(definitions.size());
            } catch (RuntimeException problem) {
                fail(problem);
            }
        }
        if (!skipped && failure == null && !MoleculeClientStore.preparing() && index < definitions.size()) {
            try {
                MoleculeDef definition = definitions.get(index);
                if (!inspections.containsKey(definition)) {
                    if (preparingInspection != definition) {
                        preparingInspection = definition;
                        inspectionPreparation.request(() -> InspectionModelData.get(definition));
                    }
                    InspectionModelData prepared = inspectionPreparation.take();
                    if (inspectionPreparation.failed())
                        throw new IllegalStateException("Inspection preparation failed for " + definition.id());
                    if (prepared != null) {
                        long estimate = 512L + 192L * definition.structure().atoms().size()
                                + 64L * definition.structure().bonds().size();
                        if (inspectionBytes + estimate > (long) Config.UI_CACHE_MEMORY_MIB.get() * 1024 * 1024)
                            throw new IllegalStateException(
                                    "The catalog exceeds the preview memory limit. Increase Preview memory or turn off model preloading.");
                        inspectionBytes += estimate;
                        inspections.put(definition, prepared);
                    }
                }
                if (inspections.containsKey(definition)) {
                    if (tierIndex < tiers.length
                            && GpuMoleculeCache.preload(definition.structure(), cubic, palette, tiers[tierIndex]))
                        tierIndex++;
                    if (tierIndex == tiers.length && AtomicPreview.preload(definition)) {
                        index++;
                        tierIndex = 0;
                    }
                }
            } catch (RuntimeException problem) {
                fail(problem);
            }
        }
        if (mc.world != null && !ready() && mc.currentScreen == null)
            mc.displayGuiScreen(new Loading(mc.currentScreen));
    }

    /** Immutable inspection data retained by the current catalog, independently of the ordinary CPU LRU. */
    static InspectionModelData inspection(MoleculeDef definition) {
        return revision == MoleculeStore.revision() ? inspections.get(definition) : null;
    }

    private static void fail(RuntimeException problem) {
        GpuMoleculeCache.releasePreload();
        AtomicPreview.clear();
        inspectionPreparation.close();
        inspections.clear();
        failure = problem.getMessage() == null ? problem.getClass().getSimpleName() : problem.getMessage();
        Avogadro.LOGGER.warn("Molecule preloading stopped: {}", failure);
    }

    static boolean ready() {
        return !Config.PRELOAD_MODELS.get() || skipped
                || failure == null && revision == MoleculeStore.revision() && index == definitions.size()
                        && !MoleculeClientStore.preparing() && gpuGeneration == GpuMoleculeCache.generation()
                        && paletteRevision == ElementPalette.snapshot().revision() && cubic == Config.CUBIC_ATOMS.get()
                        && detail == MeshQuality.maximum() && memory == Config.PRELOAD_MEMORY_MIB.get()
                        && previewMemory == Config.UI_CACHE_MEMORY_MIB.get();
    }

    /** Keeps a requested menu intact while the current snapshot finishes loading. */
    static void opening(GuiOpenEvent event) {
        if (Minecraft.getMinecraft().world != null && event.getGui() != null && !(event.getGui() instanceof Loading)
                && !ready())
            event.setGui(new Loading(event.getGui()));
    }

    private static final class Loading extends GuiScreen {
        private final GuiScreen next;
        private boolean handingOff;

        Loading(GuiScreen next) {
            this.next = next;
        }

        @Override
        public void initGui() {
            buttonList.clear();
            buttonList.add(new GuiButton(0, width / 2 - 120, height / 2 + 55, 240, 20,
                    I18n.format("avogadro.preload.continue")));
        }

        @Override
        public void updateScreen() {
            if (ready()) {
                handingOff = true;
                mc.displayGuiScreen(next);
            }
        }

        @Override
        public void drawScreen(int mouseX, int mouseY, float partialTicks) {
            drawDefaultBackground();
            drawCenteredString(fontRenderer, I18n.format("avogadro.preload.title"), width / 2, height / 2 - 38,
                    0xffffff);
            drawCenteredString(fontRenderer, I18n.format("avogadro.preload.progress", index, definitions.size()),
                    width / 2, height / 2 - 18, 0xffffff);
            if (failure != null) {
                int y = height / 2 + 6;
                for (String line : fontRenderer.listFormattedStringToWidth(I18n.format("avogadro.preload.failed"),
                        width - 24)) {
                    drawCenteredString(fontRenderer, line, width / 2, y, 0xffaaaa);
                    y += fontRenderer.FONT_HEIGHT + 2;
                }
            }
            super.drawScreen(mouseX, mouseY, partialTicks);
        }

        @Override
        protected void actionPerformed(GuiButton button) {
            skipped = true;
            GpuMoleculeCache.releasePreload();
            AtomicPreview.clear();
            inspectionPreparation.close();
            inspections.clear();
            handingOff = true;
            mc.displayGuiScreen(next);
        }

        @Override
        protected void keyTyped(char typedChar, int keyCode) throws IOException {
            // Escape must not expose a partly prepared catalog. The explicit button permits on-demand rendering.
        }

        @Override
        public void onGuiClosed() {
            if (!handingOff && next != null)
                next.onGuiClosed();
        }

        @Override
        public boolean doesGuiPauseGame() {
            return false;
        }
    }
}
