package io.github.wurtzitane.avogadro.client;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.widget.Widget;

import io.github.wurtzitane.avogadro.Config;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.common.config.Property;

/**
 * The examiner's compact settings page; each user action saves once.
 */
final class AtomViewSettings {

    /** Array of configurable toggle setting keys. */
    private static final String[] TOGGLES = {"atomCloud", "atomOrbits", "atomNucleus", "atomElectrons", "atomDetails"};

    private AtomViewSettings() {}

    /**
     * Adds the atom view settings panel components to a ModularPanel.
     *
     * @param panel the modular panel container
     * @param top top coordinate offset
     * @param width total panel width
     * @param height total panel height
     * @param visible supplier checking panel visibility
     * @param keepView runnable action to preserve the view state
     */
    static void addTo(ModularPanel panel, int top, int width, int height, BooleanSupplier visible, Runnable keepView) {
        panel.child(new Widget<>().pos(10, top).size(width - 20, height).setEnabledIf(widget -> visible.getAsBoolean())
                .background((context, x, y, w, h, theme) -> {
                    keepView.run();
                    Gui.drawRect(x, y, x + w, y + h, StructureStyle.PAPER());
                    StructureStyle.text(I18n.format("avogadro.examiner.settings.heading"), x + 8, y + 8, w - 16,
                            StructureStyle.INK());
                }));
        int columnWidth = (width - 40) / 2;
        int pitch = Math.min(30, Math.max(14, (height - 26) / 8));
        int buttonHeight = Math.min(20, pitch - 2);
        for (int index = 0; index < TOGGLES.length; index++) {
            String key = TOGGLES[index];
            add(panel, top, columnWidth, pitch, buttonHeight, index, visible, () -> toggleLabel(key),
                    () -> toggle(key));
        }
        add(panel, top, columnWidth, pitch, buttonHeight, 5, visible,
                () -> I18n.format("avogadro.examiner.setting.text", Math.round(Config.ATOM_TEXT_SCALE.get() * 100)),
                () -> {
                    double currentScale = Config.ATOM_TEXT_SCALE.get();
                    double nextScale;
                    if (currentScale < 1.0) {
                        nextScale = 1.0;
                    } else if (currentScale < 1.25) {
                        nextScale = 1.25;
                    } else if (currentScale < 1.5) {
                        nextScale = 1.5;
                    } else {
                        nextScale = 0.75;
                    }
                    property("atomTextScale").set(nextScale);
                    Config.sync();
                });
        add(panel, top, columnWidth, pitch, buttonHeight, 6, visible,
                () -> I18n.format("avogadro.examiner.setting.size", Config.ATOM_WIDTH.get(), Config.ATOM_HEIGHT.get()),
                () -> {
                    int currentWidth = Config.ATOM_WIDTH.get();
                    int nextWidth;
                    int nextHeight;
                    if (currentWidth < 1200) {
                        nextWidth = 1200;
                        nextHeight = 720;
                    } else if (currentWidth < 1600) {
                        nextWidth = 1600;
                        nextHeight = 900;
                    } else {
                        nextWidth = 1000;
                        nextHeight = 640;
                    }
                    property("atomWidth").set(nextWidth);
                    property("atomHeight").set(nextHeight);
                    Config.sync();
                });
        add(panel, top, columnWidth, pitch, buttonHeight, 7, visible,
                () -> I18n.format("avogadro.examiner.setting.fps", Config.ATOM_FPS.get()), () -> {
                    int currentFps = Config.ATOM_FPS.get();
                    int nextFps = 24;
                    for (int preset : new int[]{24, 30, 50, 60, 120, 240, 360, 1000}) {
                        if (preset > currentFps) {
                            nextFps = preset;
                            break;
                        }
                    }
                    property("atomFps").set(nextFps);
                    Config.sync();
                });
        add(panel, top, columnWidth, pitch, buttonHeight, 8, visible,
                () -> I18n.format("avogadro.examiner.setting.turn", Config.SPIN_SECONDS.get()), () -> {
                    double currentSpinSeconds = Config.SPIN_SECONDS.get();
                    int nextSpinSeconds;
                    if (currentSpinSeconds < 6) {
                        nextSpinSeconds = 6;
                    } else if (currentSpinSeconds < 12) {
                        nextSpinSeconds = 12;
                    } else {
                        nextSpinSeconds = 3;
                    }
                    Config.configuration.getCategory(Config.APPEARANCE).get("spinSeconds").set(nextSpinSeconds);
                    Config.sync();
                });
        add(panel, top, columnWidth, pitch, buttonHeight, 9, visible,
                () -> I18n.format("avogadro.examiner.setting.viewerFps",
                        Config.VIEWER_FPS.get() == 0
                                ? I18n.format("avogadro.examiner.setting.unlimited")
                                : Config.VIEWER_FPS.get()),
                () -> {
                    int currentFps = Config.VIEWER_FPS.get();
                    int nextFps;
                    if (currentFps == 0) {
                        nextFps = 60;
                    } else if (currentFps < 120) {
                        nextFps = 120;
                    } else if (currentFps < 240) {
                        nextFps = 240;
                    } else {
                        nextFps = 0;
                    }
                    property("viewerFps").set(nextFps);
                    Config.sync();
                });
        add(panel, top, columnWidth, pitch, buttonHeight, 10, visible,
                () -> I18n.format("avogadro.examiner.setting.restore"), AtomViewSettings::restore);
        add(panel, top, columnWidth, pitch, buttonHeight, 11, visible,
                () -> toggleLabel("predictNeutralElectronConfigs"), () -> toggle("predictNeutralElectronConfigs"));
        add(panel, top, columnWidth, pitch, buttonHeight, 12, visible, () -> toggleLabel("solidAtomsOnZoom"),
                () -> toggle("solidAtomsOnZoom"));
        add(panel, top, columnWidth, pitch, buttonHeight, 13, visible, () -> toggleLabel("confirmLargeCrystals"),
                () -> toggle("confirmLargeCrystals"));
        add(panel, top, columnWidth, pitch, buttonHeight, 14, visible,
                () -> I18n.format("avogadro.examiner.setting.offscreenFps",
                        Config.OFFSCREEN_FPS.get() == 0
                                ? I18n.format("avogadro.examiner.setting.matchViewer")
                                : Config.OFFSCREEN_FPS.get()),
                () -> {
                    int current = Config.OFFSCREEN_FPS.get();
                    int next = 0;
                    for (int preset : new int[]{30, 60, 120, 240}) {
                        if (preset > current) {
                            next = preset;
                            break;
                        }
                    }
                    property("offscreenFps").set(next);
                    Config.sync();
                });
        add(panel, top, columnWidth, pitch, buttonHeight, 15, visible, () -> toggleLabel("showAtomHoverLabel"),
                () -> toggle("showAtomHoverLabel"));
    }

    private static String toggleLabel(String key) {
        return I18n.format("avogadro.examiner.setting." + key) + ": "
                + I18n.format(property(key).getBoolean() ? "options.on" : "options.off");
    }

    private static void toggle(String key) {
        var option = property(key);
        option.set(!option.getBoolean());
        Config.sync();
    }

    /** Helper method to add a configured setting button to the panel. */
    private static void add(ModularPanel panel, int top, int width, int pitch, int height, int index,
            BooleanSupplier visible, Supplier<String> label, Runnable action) {
        panel.child(StructureStyle.button(label, action).pos(16 + index % 2 * (width + 8), top + 26 + index / 2 * pitch)
                .size(width, height).setEnabledIf(widget -> visible.getAsBoolean()));
    }

    /** Returns a configuration property by its key. */
    private static Property property(String key) {
        return Config.configuration.getCategory(Config.ATOMS).get(key);
    }

    /** Restores all atom view settings back to their default values. */
    private static void restore() {
        for (String key : TOGGLES) {
            property(key).set(true);
        }
        property("atomWidth").set(1000);
        property("atomHeight").set(640);
        property("atomFps").set(24);
        property("viewerFps").set(0);
        property("offscreenFps").set(0);
        property("solidAtomsOnZoom").set(false);
        property("showAtomHoverLabel").set(true);
        property("confirmLargeCrystals").set(true);
        property("atomTextScale").set(1.0);
        property("predictNeutralElectronConfigs").set(false);
        Config.sync();
    }
}
