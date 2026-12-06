package io.github.wurtzitane.avogadro.compat.jei;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import io.github.wurtzitane.avogadro.Config;
import io.github.wurtzitane.avogadro.client.AtomicPreview;
import io.github.wurtzitane.avogadro.client.ExaminerPresentation;
import io.github.wurtzitane.avogadro.client.MoleculeCamera;
import io.github.wurtzitane.avogadro.client.MoleculeCardLayout;
import io.github.wurtzitane.avogadro.client.MoleculeCategoryStyle;
import io.github.wurtzitane.avogadro.client.MoleculeLabelBacking;
import io.github.wurtzitane.avogadro.client.MoleculeRenderer;
import io.github.wurtzitane.avogadro.client.MoleculeText;
import io.github.wurtzitane.avogadro.client.MoleculeViewport;
import io.github.wurtzitane.avogadro.client.PixelFont;
import io.github.wurtzitane.avogadro.client.UiThemes;
import io.github.wurtzitane.avogadro.molecule.MoleculeDef;
import io.github.wurtzitane.avogadro.molecule.MoleculeStore;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;

import mezz.jei.api.IGuiHelper;
import mezz.jei.api.gui.IDrawable;
import mezz.jei.api.gui.IRecipeLayout;
import mezz.jei.api.ingredients.IIngredients;
import mezz.jei.api.ingredients.VanillaTypes;
import mezz.jei.api.recipe.IRecipeCategory;
import mezz.jei.api.recipe.IRecipeWrapper;

/** A compact molecule card; only its model viewport consumes drag input. */
public final class MoleculeCategory implements IRecipeCategory<MoleculeCategory.Entry> {

    /** Y coordinate position for the help button icon. */
    private static final int HELP_Y = 6;

    /** Size dimension in pixels for the help button. */
    private static final int HELP_SIZE = 10;

    /** Recipe category unique identifier string. */
    public static final String UID = "avogadro:molecules";

    /** Resource location for the category icon texture. */
    public static final ResourceLocation ICON = new ResourceLocation("avogadro", "textures/gui/molecules_icon.png");

    /** Background drawable for recipe cards. */
    private final IDrawable background;

    /** Category tab icon drawable. */
    private final IDrawable icon;

    /** Slot background drawable. */
    private final IDrawable slot;

    /** Revision tracker for instruction strings. */
    private static long instructionsRevision = Long.MIN_VALUE;

    /** Cached drag instruction lines. */
    private static List<String> dragInstructions = List.of();

    /** Cached prerendered instruction lines. */
    private static List<String> prerenderedInstructions = List.of();

    /** Cached paused drag instruction lines. */
    private static List<String> pausedDragInstructions = List.of();

    /** Cached paused prerendered instruction lines. */
    private static List<String> pausedPrerenderedInstructions = List.of();

    /** Cached instruction key code. */
    private static int instructionsKey = Integer.MIN_VALUE;

    /** Cached instruction key modifier. */
    private static net.minecraftforge.client.settings.KeyModifier instructionsModifier;

    /** Weak map associating recipe layouts with entries. */
    private static final java.util.Map<IRecipeLayout, Entry> layouts = new java.util.WeakHashMap<>();

    /** Tracks native slots already created in a live recipe layout. */
    private static final java.util.Map<IRecipeLayout, Boolean> slotStates = new java.util.WeakHashMap<>();
    /** Keeps each host's slot drawable available when its preference changes. */
    private static final java.util.Map<IRecipeLayout, IDrawable> slotBackgrounds = new java.util.WeakHashMap<>();

    /** Updates existing native layouts after the player changes the slot preference. */
    public static void refreshItemSlots() {
        layouts.forEach(MoleculeCategory::updateItemSlot);
    }

    /** Initializes a visible slot or removes the contents and background of an existing hidden slot. */
    private static void updateItemSlot(IRecipeLayout layout, Entry entry) {
        boolean visible = entry.showsItemSlot();
        if (visible) {
            layout.getItemStacks().init(0, true, 4, 4);
            layout.getItemStacks().setBackground(0, slotBackgrounds.get(layout));
            layout.getItemStacks().set(0, entry.inputs());
            slotStates.put(layout, true);
        } else if (Boolean.TRUE.equals(slotStates.get(layout))) {
            layout.getItemStacks().set(0, List.of());
            layout.getItemStacks().setBackground(0, null);
            slotStates.put(layout, false);
        }
    }

    /**
     * Returns the recipe entry associated with a given layout.
     *
     * @param layout recipe layout
     * @return matching entry instance, or {@code null}
     */
    static Entry entryFor(IRecipeLayout layout) {
        return layouts.get(layout);
    }

    /** Refreshes cached instruction tooltip strings when configuration or keybindings change. */
    private static void refreshInstructions() {
        long revision = MoleculeCategoryStyle.reloadRevision();
        var binding = io.github.wurtzitane.avogadro.client.AvogadroKeys.PAUSE_MOLECULE;
        if (instructionsRevision == revision && instructionsKey == binding.getKeyCode()
                && instructionsModifier == binding.getKeyModifier())
            return;
        String pause = I18n.format("avogadro.molecules.pause", binding.getDisplayName());
        String resume = I18n.format("avogadro.molecules.resume", binding.getDisplayName());
        List<String> controls = List.of(I18n.format("avogadro.molecules.drag"), I18n.format("avogadro.molecules.pan"),
                I18n.format("avogadro.molecules.zoom"), I18n.format("avogadro.molecules.reset"));
        var lines = new ArrayList<>(controls);
        lines.add(I18n.format("avogadro.molecules.examine",
                io.github.wurtzitane.avogadro.client.AvogadroKeys.EXAMINE_MOLECULE.getDisplayName()));
        lines.add(pause);
        dragInstructions = List.copyOf(lines);
        lines.set(lines.size() - 1, resume);
        pausedDragInstructions = List.copyOf(lines);
        prerenderedInstructions = List.of(I18n.format("avogadro.molecules.prerendered"), pause);
        pausedPrerenderedInstructions = List.of(I18n.format("avogadro.molecules.prerendered"), resume);
        instructionsKey = binding.getKeyCode();
        instructionsModifier = binding.getKeyModifier();
        instructionsRevision = revision;
    }

    /**
     * Creates a molecule recipe category.
     *
     * @param helper GUI helper instance for creating drawables
     */
    public MoleculeCategory(IGuiHelper helper) {
        background = new IDrawable() {
            @Override
            public int getWidth() {
                return cardLayout().width();
            }

            @Override
            public int getHeight() {
                return cardLayout().height();
            }

            @Override
            public void draw(Minecraft minecraft, int x, int y) {
                try (var ignored = UiThemes.scope("recipe_card", "root/background")) {
                    net.minecraft.client.gui.Gui.drawRect(x, y, x + getWidth(), y + getHeight(),
                            UiThemes.color("recipe.background", 0xFFFAF8F2));
                }
            }
        };
        // A complete texture mapped onto a 16 px tab icon; no molecule definition is registered.
        icon = helper.createDrawable(ICON, 0, 0, 16, 16, 16, 16);
        slot = helper.getSlotDrawable();
    }

    /** Uses one layout for native category size, model fitting, help placement and all input bounds. */
    private static MoleculeCardLayout cardLayout() {
        Minecraft mc = Minecraft.getMinecraft();
        var resolution = new ScaledResolution(mc);
        // HEI reserves 68 pixels outside its panel, fontHeight + 23 for its header and 14 per recipe gutter.
        int panelHeight = Math.min(Math.max(175, resolution.getScaledHeight() - 68),
                mezz.jei.config.Config.getMaxRecipeGuiHeight());
        return MoleculeCardLayout.current(PixelFont.renderer().FONT_HEIGHT).fit(
                Math.max(100, resolution.getScaledWidth() - 36),
                Math.max(96, panelHeight - mc.fontRenderer.FONT_HEIGHT - 37));
    }

    /**
     * Returns the category unique identifier.
     *
     * @return UID string
     */
    @Override
    public String getUid() {
        return UID;
    }

    /**
     * Returns the localized category title string.
     *
     * @return title string
     */
    @Override
    public String getTitle() {
        return I18n.format("jei.avogadro.molecules");
    }

    /**
     * Returns the mod name associated with this category.
     *
     * @return mod name string
     */
    @Override
    public String getModName() {
        return "Avogadro";
    }

    /**
     * Returns the category background drawable.
     *
     * @return background drawable
     */
    @Override
    public IDrawable getBackground() {
        return background;
    }

    /**
     * Returns the category tab icon drawable.
     *
     * @return icon drawable
     */
    @Override
    public IDrawable getIcon() {
        return icon;
    }

    /**
     * Populates recipe layout slots and ingredients for a given recipe entry.
     *
     * @param layout recipe layout
     * @param entry recipe entry
     * @param ingredients JEI ingredients container
     */
    @Override
    public void setRecipe(IRecipeLayout layout, Entry entry, IIngredients ingredients) {
        layouts.put(layout, entry);
        slotBackgrounds.put(layout, slot);
        updateItemSlot(layout, entry);
    }

    /**
     * Returns a list of all recipe entries for sorted molecule definitions.
     *
     * @return list of recipe entry instances
     */
    public static List<Entry> entries() {
        List<Entry> entries = new ArrayList<>();
        for (MoleculeDef definition : sortedDefinitions())
            entries.add(new Entry(definition));
        return entries;
    }

    /**
     * Returns all sorted molecule definitions from the store.
     *
     * @return list of molecule definitions
     */
    static List<MoleculeDef> sortedDefinitions() {
        var source = MoleculeStore.view().sortedDefinitions();
        var cached = visibleDefinitions;
        if (cached == null || cached.source != source) {
            cached = new VisibleDefinitions(source,
                    source.stream().filter(definition -> definition.presentation().heiVisible()).toList());
            visibleDefinitions = cached;
        }
        return cached.visible;
    }

    /** Reuses visibility filtering until the immutable molecule snapshot changes. */
    private static volatile VisibleDefinitions visibleDefinitions;

    /** Keeps the source and filtered result together when a reload replaces the cached pair. */
    private record VisibleDefinitions(List<MoleculeDef> source, List<MoleculeDef> visible) {
    }

    /** Recipe wrapper representing an individual molecule display entry card. */
    public static final class Entry implements IRecipeWrapper {
        private final MoleculeDef definition;
        /** Optional fixed presentation for hosts that supply their own card bounds and measuring font. */
        private final MoleculeCardLayout fixedLayout;
        private final FontRenderer measuringFont;
        private final List<ItemStack> inputs;
        private final List<net.minecraftforge.fluids.FluidStack> fluids;
        private final String nameKey;
        private final String fallbackName;
        private int sphereSize;
        private int cubeSize;
        private final MoleculeCamera camera = new MoleculeCamera(96, 88);
        private final MoleculeLabelBacking labelBacking;
        private Config.RenderingMode cameraMode = Config.RENDERING_MODE.get();
        private Labels labels;
        /** Last viewport dimensions whose full-geometry fit sizes were prepared. */
        private MoleculeCardLayout fittedLayout;
        /** Independent scroll positions retain all name/formula lines without ellipses. */
        private int nameScroll, formulaScroll;
        private long nameRevision = Long.MIN_VALUE;
        private String cachedName;
        private boolean atomicClick;
        private int pressX, pressY;

        /**
         * Creates a recipe entry for a molecule definition.
         *
         * @param definition molecule definition
         */
        public Entry(MoleculeDef definition) {
            this(definition, null, null);
        }

        /**
         * Binds input and label measurements to an explicitly supplied presentation. Both values must be supplied
         * together; the regular HEI path reads live settings instead.
         *
         * @param definition shared molecule definition
         * @param layout fixed card bounds, or null for the current HEI panel
         * @param font text-measuring renderer, or null for the live game font
         */
        Entry(MoleculeDef definition, MoleculeCardLayout layout, FontRenderer font) {
            if ((layout == null) != (font == null))
                throw new IllegalArgumentException("Supply both layout and font");
            this.fixedLayout = layout;
            this.measuringFont = font;
            this.definition = definition;
            labelBacking = new MoleculeLabelBacking(definition.structure());
            nameKey = "molecule." + id().getNamespace() + "." + id().getPath().replace('/', '.');
            fallbackName = readableName(id().getPath());
            List<ItemStack> items = new ArrayList<>();
            if (definition.generateItem())
                items.add(io.github.wurtzitane.avogadro.item.MoleculeItems.stack(definition));
            items.addAll(MoleculeStore.associatedItems(definition));
            items.removeIf(ItemStack::isEmpty);
            inputs = List.copyOf(items);
            fluids = MoleculeStore.associatedFluids(definition);
        }

        /** Uses the same bounds for hit testing, text and rendering. */
        private MoleculeCardLayout entryLayout() {
            return (fixedLayout == null ? cardLayout() : fixedLayout).withItemSlot(showsItemSlot());
        }

        /**
         * Reports whether this card should initialize a native HEI item slot.
         *
         * @return true only when an item exists and the definition or player enables the slot
         */
        public boolean showsItemSlot() {
            Boolean override = definition.presentation().heiItemSlot();
            return !inputs.isEmpty() && (fixedLayout == null || fixedLayout.itemSlot())
                    && (override == null ? Config.RECIPE_ITEM_SLOTS.get() : override);
        }

        /** Measurements may be supplied by an embedding host without requiring a game singleton. */
        private FontRenderer entryFont() {
            return measuringFont == null ? PixelFont.renderer() : measuringFont;
        }

        /**
         * Returns the molecule identifier.
         *
         * @return resource location identifier
         */
        public ResourceLocation id() {
            return definition.id();
        }

        /**
         * Returns the molecule definition.
         *
         * @return molecule definition
         */
        public MoleculeDef definition() {
            return definition;
        }

        /**
         * Returns the input item stacks.
         *
         * @return list of item stacks
         */
        public List<ItemStack> inputs() {
            return inputs;
        }

        /**
         * Populates JEI ingredients with associated item and fluid lists.
         *
         * @param ingredients JEI ingredients container
         */
        @Override
        public void getIngredients(IIngredients ingredients) {
            if (!inputs.isEmpty()) {
                List<List<ItemStack>> associations = List.of(inputs);
                ingredients.setInputLists(VanillaTypes.ITEM, associations);
                ingredients.setOutputLists(VanillaTypes.ITEM, associations);
            }
            if (!fluids.isEmpty()) {
                ingredients.setInputLists(VanillaTypes.FLUID, List.of(fluids));
                ingredients.setOutputLists(VanillaTypes.FLUID, List.of(fluids));
            }
        }

        /**
         * Renders the 3D molecule viewport, name labels, formulas, and help icon.
         *
         * @param minecraft Minecraft client
         * @param width card width
         * @param height card height
         * @param mouseX mouse X coordinate
         * @param mouseY mouse Y coordinate
         */
        @Override
        public void drawInfo(Minecraft minecraft, int width, int height, int mouseX, int mouseY) {
            try (var ignored = UiThemes.scope("recipe_card", "root")) {
                drawThemedInfo(minecraft, width, height, mouseX, mouseY);
            }
        }

        private void drawThemedInfo(Minecraft minecraft, int width, int height, int mouseX, int mouseY) {
            syncCameraMode();
            MoleculeCardLayout layout = entryLayout();
            if (!layout.equals(fittedLayout)) {
                camera.resizeViewport(layout.modelWidth(), layout.modelHeight());
                int requested = Math.min(layout.modelWidth(), layout.modelHeight()) - 12;
                sphereSize = MoleculeViewport.fitSize(definition.structure(), requested, layout.modelWidth(),
                        layout.modelHeight(), false);
                cubeSize = MoleculeViewport.fitSize(definition.structure(), requested, layout.modelWidth(),
                        layout.modelHeight(), true);
                fittedLayout = layout;
            }
            camera.rendered();
            long now = System.nanoTime();
            float automaticYaw = MoleculeRenderer.rotationAngle();
            if (camera.isDragging()) {
                int button = camera.draggingButton();
                if (Mouse.isButtonDown(button) && Display.isActive()) {
                    if (Math.abs(mouseX - pressX) + Math.abs(mouseY - pressY) > 4)
                        atomicClick = false;
                    camera.drag(mouseX, mouseY, button);
                } else {
                    atomicClick = false;
                    camera.release(button, automaticYaw, now);
                }
            }
            int size = Config.CUBIC_ATOMS.get() ? cubeSize : sphereSize;
            float yaw = camera.yaw(automaticYaw, now), pitch = camera.pitch(now);
            if (!AtomicPreview.draw(definition, 4, 4, layout.modelWidth(), layout.height() - 8, size, yaw, pitch,
                    camera.panX(), camera.panY() + 6, camera.zoom(), 0, 0, layout.width(), layout.height(),
                    camera.animationTime(now)))
                MoleculeRenderer.renderInViewport(definition.structure(), 4, 4, layout.modelWidth(),
                        layout.height() - 8, size, yaw, pitch, camera.panX(), camera.panY() + 6, camera.zoom(), 0, 0,
                        layout.width(), layout.height());
            labelBacking.prepare(4, 4, layout.modelWidth(), layout.height() - 8, size, yaw, pitch, camera.panX(),
                    camera.panY() + 6, camera.zoom(), Config.CUBIC_ATOMS.get(), now);
            MoleculeCategoryStyle.Palette colors = MoleculeCategoryStyle.palette();
            FontRenderer font = PixelFont.wrap(minecraft.fontRenderer);
            refreshLabels(font);
            drawLabels(font, layout, false, colors.primary());
            drawLabels(font, layout, true, colors.secondary());
            GL11.glPushMatrix();
            try {
                GL11.glTranslatef(layout.helpLeft(), HELP_Y, 0);
                GL11.glScalef(HELP_SIZE / 14f, HELP_SIZE / 14f, 1);
                ExaminerPresentation.drawInfoIcon(0, 0, insideHelp(mouseX, mouseY), colors.secondary());
            } finally {
                GL11.glPopMatrix();
            }
        }

        /** Draws complete visible rows at their configured size, plus a scrollbar when more rows exist. */
        private void drawLabels(FontRenderer font, MoleculeCardLayout layout, boolean formula, int color) {
            List<MoleculeText.Line> lines = formula ? labels.formulas() : labels.names();
            int visible = formula ? layout.formulaLines() : layout.nameLines();
            int offset = formula ? formulaScroll : nameScroll;
            int left = formula ? 4 : layout.nameLeft(),
                    top = formula ? layout.formulaTop(visibleNameRows()) : layout.nameTop();
            int areaWidth = formula ? layout.formulaWidth() : layout.nameWidth();
            int areaHeight = formula ? layout.formulaHeight() : layout.nameHeight();
            float scale = formula ? layout.formulaScale() : layout.nameScale();
            float step = formula ? layout.formulaStep() : layout.nameStep();
            for (int i = 0; i < visible && i + offset < lines.size(); i++) {
                MoleculeText.Line line = lines.get(i + offset);
                float y = top + i * step;
                var inkBounds = line.inkBounds(font, left, y, scale);
                float right = inkBounds.x + inkBounds.width, bottom = inkBounds.y + inkBounds.height;
                try (var ignored = UiThemes.scope("recipe_card",
                        "root/labels/" + (formula ? "formula" : "name-" + i))) {
                    float opacity = labelBacking.opacity((formula ? layout.nameLines() : 0) + i, inkBounds.x,
                            inkBounds.y, right, bottom);
                    int backing = UiThemes.color("recipe.label.background", 0xDDF8F8F8);
                    int alpha = Math.round((backing >>> 24) * opacity);
                    if (alpha > 0) {
                        boolean alphaTest = GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
                        net.minecraft.client.renderer.GlStateManager.disableAlpha();
                        // Equal padding follows the actual ink, rather than invisible font leading.
                        // Limit it to the row pitch so adjacent translucent backings never overlap.
                        float padding = Math.min(2 * scale, Math.max(0, (step - inkBounds.height) / 2));
                        float physical = PixelFont.physicalScale();
                        if (physical > 0)
                            padding = (float) Math.floor(padding * physical) / physical;
                        GL11.glPushMatrix();
                        try {
                            GL11.glTranslatef(inkBounds.x - padding, inkBounds.y - padding, 0);
                            GL11.glScalef(inkBounds.width + 2 * padding, inkBounds.height + 2 * padding, 1);
                            net.minecraft.client.gui.Gui.drawRect(0, 0, 1, 1, (backing & 0xffffff) | alpha << 24);
                        } finally {
                            GL11.glPopMatrix();
                        }
                        if (alphaTest)
                            net.minecraft.client.renderer.GlStateManager.enableAlpha();
                    }
                    int ink = UiThemes.color(formula ? "recipe.text.secondary" : "recipe.text.primary", color);
                    try (var literal = UiThemes.literalText(ink)) {
                        line.draw(font, left, y, scale, ink);
                    }
                }
            }
            if (lines.size() > visible) {
                int thumb = Math.max(3, areaHeight * visible / lines.size());
                int y = top + (areaHeight - thumb) * offset / (lines.size() - visible);
                net.minecraft.client.gui.Gui.drawRect(left + areaWidth + 1, top, left + areaWidth + 3, top + areaHeight,
                        UiThemes.color("scrollbar.track", 0xffdeded8));
                net.minecraft.client.gui.Gui.drawRect(left + areaWidth + 1, y, left + areaWidth + 3, y + thumb,
                        UiThemes.color("scrollbar.thumb", 0xff8a8a80));
            }
        }

        /**
         * Returns tooltip strings when hovering over labels or the help icon.
         *
         * @param mouseX mouse X coordinate
         * @param mouseY mouse Y coordinate
         * @return list of tooltip string lines
         */
        @Override
        public List<String> getTooltipStrings(int mouseX, int mouseY) {
            if (camera.isDragging())
                return List.of();
            refreshLabels(entryFont());
            if (labels.layout().overName(mouseX, mouseY, visibleNameRows()))
                return labels.fullName();
            if (labels.layout().overFormula(mouseX, mouseY, visibleNameRows()))
                return labels.fullFormula();
            if (insideHelp(mouseX, mouseY)) {
                refreshInstructions();
                List<String> lines = prerendered()
                        ? (camera.rotation().isPaused() ? pausedPrerenderedInstructions : prerenderedInstructions)
                        : (camera.rotation().isPaused() ? pausedDragInstructions : dragInstructions);
                if (AtomicPreview.supports(definition)) {
                    var atomic = new ArrayList<>(lines);
                    atomic.add(0, I18n.format("avogadro.molecules.atom_examine"));
                    lines = List.copyOf(atomic);
                }
                return camera.isDragging() ? List.of() : lines;
            }
            return List.of();
        }

        /**
         * Toggles animation pause state when clicking inside the viewport.
         *
         * @param mouseX mouse X coordinate
         * @param mouseY mouse Y coordinate
         * @return {@code true} if toggled successfully, {@code false} otherwise
         */
        public boolean togglePause(int mouseX, int mouseY) {
            if (!insideModel(mouseX, mouseY))
                return false;
            syncCameraMode();
            camera.rendered();
            camera.rotation().togglePaused(MoleculeRenderer.rotationAngle(), System.nanoTime());
            return true;
        }

        /** Synchronizes camera mode with current configuration settings. */
        private void syncCameraMode() {
            if (cameraMode != Config.RENDERING_MODE.get()) {
                camera.reset();
                cameraMode = Config.RENDERING_MODE.get();
            }
        }

        /**
         * Handles mouse click events within the recipe card view.
         *
         * @param minecraft Minecraft client
         * @param mouseX mouse X coordinate
         * @param mouseY mouse Y coordinate
         * @param button mouse button index
         * @return {@code true} if handled, {@code false} otherwise
         */
        @Override
        public boolean handleClick(Minecraft minecraft, int mouseX, int mouseY, int button) {
            atomicClick = false;
            if (prerendered())
                return insideModel(mouseX, mouseY);
            if (!insideModel(mouseX, mouseY))
                return false;
            if (button == 2) {
                camera.reset();
                return true;
            }
            pressX = mouseX;
            pressY = mouseY;
            atomicClick = button == 0 && AtomicPreview.supports(definition);
            return camera.start(mouseX, mouseY, button, MoleculeRenderer.rotationAngle(), System.nanoTime());
        }

        /**
         * Handles mouse drag events for rotating the camera.
         *
         * @param mouseX mouse X coordinate
         * @param mouseY mouse Y coordinate
         * @param button mouse button index
         * @param elapsed elapsed time
         * @return {@code true} if handled, {@code false} otherwise
         */
        @Override
        public boolean handleMouseDrag(int mouseX, int mouseY, int button, long elapsed) {
            if (prerendered())
                return false;
            if (Math.abs(mouseX - pressX) + Math.abs(mouseY - pressY) > 4)
                atomicClick = false;
            return camera.drag(mouseX, mouseY, button);
        }

        /**
         * Handles mouse release events.
         *
         * @param mouseX mouse X coordinate
         * @param mouseY mouse Y coordinate
         * @param button mouse button index
         * @return {@code true} if handled, {@code false} otherwise
         */
        @Override
        public boolean handleMouseReleased(int mouseX, int mouseY, int button) {
            if (prerendered())
                return false;
            // HEI 4.36.1 forwards absolute release coordinates, unlike click/drag.
            boolean inspect = atomicClick && button == 0;
            atomicClick = false;
            boolean handled = camera.release(button, MoleculeRenderer.rotationAngle(), System.nanoTime());
            if (handled && inspect)
                io.github.wurtzitane.avogadro.client.MoleculeExaminer.openAtom(definition);
            return handled;
        }

        /**
         * Handles mouse scroll events for zooming.
         *
         * @param mouseX mouse X coordinate
         * @param mouseY mouse Y coordinate
         * @param delta scroll wheel delta amount
         * @return {@code true} if handled, {@code false} otherwise
         */
        @Override
        public boolean handleMouseScroll(int mouseX, int mouseY, int delta) {
            if (delta == 0)
                return false;
            MoleculeCardLayout layout = entryLayout();
            refreshLabels(entryFont());
            if (layout.overName(mouseX, mouseY, visibleNameRows())
                    || layout.overFormula(mouseX, mouseY, visibleNameRows())) {
                int direction = Integer.compare(delta, 0);
                if (layout.overName(mouseX, mouseY, visibleNameRows()))
                    nameScroll = Math.clamp(nameScroll - direction, 0,
                            Math.max(0, labels.names().size() - layout.nameLines()));
                else
                    formulaScroll = Math.clamp(formulaScroll - direction, 0,
                            Math.max(0, labels.formulas().size() - layout.formulaLines()));
                return true;
            }
            if (prerendered())
                return insideModel(mouseX, mouseY);
            return insideModel(mouseX, mouseY) && camera.scroll(delta, mouseX - layout.width() / 2,
                    mouseY - layout.modelTop() - layout.modelHeight() / 2 - 6);
        }

        /** Atomic cards remain live because their particle animation is not a cached molecular frame. */
        private boolean prerendered() {
            return !AtomicPreview.supports(definition)
                    && Config.RENDERING_MODE.get() == Config.RenderingMode.PRERENDERED;
        }

        /**
         * Returns the cached display name for the molecule definition.
         *
         * @return display name string
         */
        private String displayName() {
            long revision = MoleculeCategoryStyle.reloadRevision();
            if (nameRevision != revision) {
                cachedName = io.github.wurtzitane.avogadro.item.MoleculeItems.displayName(definition);
                nameRevision = revision;
            }
            return cachedName;
        }

        /** Visible name rows determine both formula placement and label input regions. */
        private int visibleNameRows() {
            return labels == null
                    ? entryLayout().nameLines()
                    : Math.min(labels.layout().nameLines(), labels.names().size());
        }

        /**
         * Refreshes text label measurements if scaling or resources have changed.
         *
         * @param font font used to measure or draw the text
         */
        private void refreshLabels(FontRenderer font) {
            MoleculeCardLayout layout = entryLayout();
            long revision = MoleculeCategoryStyle.reloadRevision();
            if (labels == null || !labels.matches(font, layout, revision)) {
                labels = measureLabels(font, layout, revision);
                nameScroll = formulaScroll = 0;
            }
        }

        /**
         * Measures and constructs positioning data for name and formula labels.
         *
         * @param font font used to measure or draw the text
         * @param layout current card dimensions and text settings
         * @param revision resource revision hash
         * @return constructed {@link Labels}
         */
        private Labels measureLabels(FontRenderer font, MoleculeCardLayout layout, long revision) {
            String name = displayName();
            String formula = io.github.wurtzitane.avogadro.api.ChemicalFormula
                    .display(io.github.wurtzitane.avogadro.item.MoleculeItems.displayFormula(definition));
            List<String> names = MoleculeText.wrapComplete(name, layout.nameWidth() / layout.nameScale(),
                    font::getStringWidth, false);
            List<String> formulas = MoleculeText.wrapComplete(formula, layout.formulaWidth() / layout.formulaScale(),
                    font::getStringWidth, true);
            return new Labels(font, layout, revision, font.getUnicodeFlag(), font.getBidiFlag(),
                    names.stream().map(s -> MoleculeText.plain(s, font::getStringWidth, font.FONT_HEIGHT)).toList(),
                    formulas.stream().map(s -> MoleculeText.plain(s, font::getStringWidth, font.FONT_HEIGHT)).toList(),
                    overflowTooltip(name, names.size() > layout.nameLines(), font, false),
                    overflowTooltip(formula, formulas.size() > layout.formulaLines(), font, true));
        }

        /** Retains complete overflow text in a reasonably wide native tooltip as an alternative to scrolling. */
        private static List<String> overflowTooltip(String text, boolean overflow, FontRenderer font, boolean formula) {
            if (!overflow)
                return List.of();
            var result = new ArrayList<>(MoleculeText.wrapComplete(text, 260, font::getStringWidth, formula));
            result.add(I18n.format("avogadro.molecules.scroll_text"));
            return List.copyOf(result);
        }

        /**
         * Record holding layout measurements and cache parameters for rendered labels.
         *
         * @param font font renderer
         * @param layout card layout and configured text sizes
         * @param revision resource revision hash
         * @param unicode whether unicode flag is active
         * @param bidi whether bidirectional flag is active
         * @param names complete wrapped name rows
         * @param formulas complete wrapped formula rows
         * @param fullName full name string list for tooltips
         * @param fullFormula full formula string list for tooltips
         */
        private record Labels(FontRenderer font, MoleculeCardLayout layout, long revision, boolean unicode,
                boolean bidi, List<MoleculeText.Line> names, List<MoleculeText.Line> formulas, List<String> fullName,
                List<String> fullFormula) {

            /**
             * Checks whether cached labels match current font and configuration parameters.
             *
             * @param current current font renderer
             * @param currentLayout configured card layout
             * @param resources resource revision hash
             * @return {@code true} if matching, {@code false} otherwise
             */
            boolean matches(FontRenderer current, MoleculeCardLayout currentLayout, long resources) {
                return font == current && layout.equals(currentLayout) && revision == resources
                        && unicode == current.getUnicodeFlag() && bidi == current.getBidiFlag();
            }
        }

        /**
         * Checks whether coordinates fall inside the 3D model viewport.
         *
         * @param x mouse X coordinate
         * @param y mouse Y coordinate
         * @return {@code true} if inside viewport, {@code false} otherwise
         */
        public static boolean insideViewport(int x, int y) {
            return cardLayout().overModel(x, y);
        }

        /** Hit tests the same presentation used by this entry's labels and camera. */
        private boolean insideModel(int x, int y) {
            return entryLayout().overModel(x, y);
        }

        /**
         * Checks whether coordinates fall inside the help icon button bounds.
         *
         * @param x mouse X coordinate
         * @param y mouse Y coordinate
         * @return {@code true} if inside help button, {@code false} otherwise
         */
        private boolean insideHelp(int x, int y) {
            int left = entryLayout().helpLeft();
            return x >= left && x < left + HELP_SIZE && y >= HELP_Y && y < HELP_Y + HELP_SIZE;
        }
    }

    /**
     * Converts a raw resource path string into a readable title case name.
     *
     * @param path resource path string
     * @return formatted readable name string
     */
    static String readableName(String path) {
        String name = path.substring(path.lastIndexOf('/') + 1).replace('_', ' ').replace('-', ' ');
        StringBuilder result = new StringBuilder();
        for (String word : name.split(" +")) {
            if (word.isEmpty())
                continue;
            if (!result.isEmpty())
                result.append(' ');
            result.append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
        }
        return result.isEmpty() ? path : result.toString();
    }
}
