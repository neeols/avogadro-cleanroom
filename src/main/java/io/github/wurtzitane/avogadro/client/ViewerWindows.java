package io.github.wurtzitane.avogadro.client;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

import com.cleanroommc.modularui.factory.ClientGUI;
import com.cleanroommc.modularui.screen.GuiScreenWrapper;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.screen.UISettings;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.fml.common.Loader;

/** Manages multi-window offscreen GUI hosting and window integration for Avogadro viewer screens. */
final class ViewerWindows {

    private ViewerWindows() {}

    /**
     * Checks whether offscreen window hosting is available.
     *
     * @return {@code true} if available, {@code false} otherwise
     */
    static boolean available() {
        if (!Loader.isModLoaded("offscreencleanroom"))
            return false;
        return OffscreenSupport.AVAILABLE;
    }

    private static final class OffscreenSupport {
        private static final boolean AVAILABLE = supportsPopOut();

        private static boolean supportsPopOut() {
            try {
                var loader = ViewerWindows.class.getClassLoader();
                var buttons = Class.forName("com.sbancuz.offscreen.api.OffscreenButtons", false, loader);
                buttons.getMethod("popOutHidden", String.class, boolean.class, java.util.function.Consumer.class,
                        java.util.function.Consumer.class, Runnable.class);
                var window = Class.forName("com.sbancuz.offscreen.window.Window", false, loader);
                window.getMethod("setFrameRateLimit", java.util.function.IntSupplier.class);
                return true;
            } catch (ReflectiveOperationException | LinkageError unavailable) {
                return false;
            }
        }
    }

    /** A hosted viewer omits its own pop-out control rather than reserving an empty header cell. */
    static boolean buttonAvailable() {
        return available() && currentWindow() == null;
    }

    /**
     * Returns the current active offscreen window instance, if any.
     *
     * @return current window object, or {@code null}
     */
    static Object currentWindow() {
        return available() ? Backend.current() : null;
    }

    /**
     * Checks whether a modular screen is currently hosted in an offscreen window.
     *
     * @param screen modular screen
     * @return {@code true} if hosted, {@code false} otherwise
     */
    static boolean isHosted(ModularScreen screen) {
        return available() && Backend.owners.containsKey(screen);
    }

    /**
     * Determines whether a pressed key should trigger closing the screen.
     *
     * @param screen modular screen
     * @param key LWJGL keyboard key code
     * @return {@code true} if close key is matched, {@code false} otherwise
     */
    static boolean isCloseKey(ModularScreen screen, int key) {
        return key == org.lwjgl.input.Keyboard.KEY_ESCAPE
                || isHosted(screen) && Minecraft.getMinecraft().gameSettings.keyBindInventory.isActiveAndMatches(key);
    }

    /**
     * Schedules an action to run on the appropriate window thread or task queue.
     *
     * @param action task to run
     */
    static void schedule(Runnable action) {
        Object destination = currentWindow();
        if (destination == null)
            Minecraft.getMinecraft().addScheduledTask(action);
        else
            ClientProxy.afterScreenClosed(() -> Backend.run(destination, action));
    }

    /** Prepares client state before opening a viewer screen by closing existing screens. */
    static void prepareOpen() {
        if (currentWindow() != null)
            return;
        Minecraft client = Minecraft.getMinecraft();
        client.player.closeScreen();
        client.displayGuiScreen(null);
    }

    /**
     * Returns the appropriate scaled resolution for the current window or viewport.
     *
     * @return scaled resolution
     */
    static ScaledResolution resolution() {
        return currentWindow() == null ? new ScaledResolution(Minecraft.getMinecraft()) : Backend.resolution();
    }

    /**
     * Opens a modular screen either via vanilla client GUI or hosted offscreen window.
     *
     * @param screen modular screen to open
     * @param width viewer width in GUI units
     * @param height viewer height in GUI units
     */
    static void open(ModularScreen screen, int width, int height) {
        open(screen, width, height, false);
    }

    /** A detached table writes its cell alpha while the surrounding window remains translucent. */
    static void open(ModularScreen screen, int width, int height, boolean contentAlpha) {
        if (currentWindow() == null)
            ClientGUI.open(screen);
        else
            Backend.open(screen, width, height, contentAlpha);
    }

    /**
     * Closes a modular screen, accounting for offscreen window hosting.
     *
     * @param screen modular screen to close
     */
    static void close(ModularScreen screen) {
        if (!isHosted(screen)) {
            screen.close();
            return;
        }
        ClientProxy.afterScreenClosed(() -> Backend.close(screen));
    }

    /**
     * Creates a fallback return action for a hosted screen.
     *
     * @param screen modular screen
     * @param fallback fallback runnable
     * @return return runnable action
     */
    static Runnable returnTo(ModularScreen screen, Runnable fallback) {
        if (!isHosted(screen))
            return fallback;
        return () -> ClientProxy.afterScreenClosed(() -> Backend.returnTo(screen));
    }

    /**
     * Closes all active offscreen hosted windows.
     *
     * @return {@code true} if handled, {@code false} otherwise
     */
    static boolean closeAll() {
        Object destination = currentWindow();
        if (destination == null)
            return false;
        ClientProxy.afterScreenClosed(() -> Backend.closeWindow(destination));
        return true;
    }

    /**
     * Detaches a viewer screen into its own separate offscreen window.
     *
     * @param opener opener runnable action
     */
    static void detach(Runnable opener) {
        if (!available()) {
            opener.run();
            return;
        }
        ClientProxy.afterScreenClosed(() -> Backend.detach(opener));
    }

    /**
     * Adds an offscreen detach window button to a modular panel.
     *
     * @param panel modular panel
     * @param opener opener runnable action
     * @param x x position
     * @param y y position
     */
    static void addButton(ModularPanel panel, Runnable opener, int x, int y) {
        if (!buttonAvailable())
            return;
        Backend.addButton(panel, opener, x, y);
    }

    /** Backend implementation handling offscreen window interaction and mapping. */
    private static final class Backend {
        private static final WeakHashMap<ModularScreen, WeakReference<com.sbancuz.offscreen.window.Window>> owners = new WeakHashMap<>();
        private static com.sbancuz.offscreen.window.Window requested;
        private static final WeakHashMap<com.sbancuz.offscreen.window.Window, Long> styleRevisions = new WeakHashMap<>();
        private static final WeakHashMap<com.sbancuz.offscreen.window.Window, DesktopLayout> layouts = new WeakHashMap<>();

        private static final int[] GUI_SCALES = {1, 2, 3};

        private static final class DesktopLayout {
            private final int pixelWidth, pixelHeight;
            private final int initialScale;

            private DesktopLayout(int pixelWidth, int pixelHeight) {
                this.pixelWidth = pixelWidth;
                this.pixelHeight = pixelHeight;
                initialScale = pixelWidth >= (ViewerLayout.INSPECTOR_WIDTH + 12) * 2 && pixelHeight >= 640 ? 2 : 1;
            }

            static DesktopLayout measure(com.sbancuz.offscreen.window.Window window) {
                var desktop = window.desktopBounds();
                var display = window.displayBounds();
                int width = (int) ((display.width() - 24) * (double) window.getPixelWidth() / desktop.width());
                int height = (int) ((display.height() - 48) * (double) window.getPixelHeight() / desktop.height());
                return new DesktopLayout(Math.max(1, width), Math.max(1, height));
            }

            int maximumScale(int width, int height) {
                return Math.clamp(Math.min(pixelWidth / width, pixelHeight / height), 1, 3);
            }
        }

        /**
         * Uses the shared button helper while retaining Avogadro's live theme and pixel font.
         *
         * @param panel owning panel
         * @param opener viewer creation action
         * @param x panel-relative left edge
         * @param y panel-relative top edge
         */
        private static void addButton(ModularPanel panel, Runnable opener, int x, int y) {
            com.cleanroommc.modularui.widgets.ButtonWidget<?> button = com.sbancuz.offscreen.api.OffscreenButtons
                    .button("").action(() -> ViewerWindows.detach(opener)).font(PixelFont::renderer)
                    .tooltip(() -> java.util.List.of(I18n.format("avogadro.offscreen.open"))).paint(draw -> {
                        boolean hover = UiThemes
                                .hovered(draw.state() == com.sbancuz.offscreen.api.OffscreenButtons.State.HOVERED
                                        || draw.state() == com.sbancuz.offscreen.api.OffscreenButtons.State.PRESSED);
                        String state = hover ? "hover." : "";
                        int fill = UiThemes.color("button." + state + "background", StructureStyle.SURFACE);
                        int border = UiThemes.color("button." + state + "border", StructureStyle.BUTTON_BORDER);
                        StructureStyle.drawBorder(draw.x(), draw.y(), draw.x() + draw.width(), draw.y() + draw.height(),
                                border);
                        net.minecraft.client.gui.Gui.drawRect(draw.x() + 1, draw.y() + 1, draw.x() + draw.width() - 1,
                                draw.y() + draw.height() - 1, fill);
                        StructureStyle.popOutIcon(draw.x(), draw.y(), draw.width(), draw.height(),
                                UiThemes.color("button." + state + "text", StructureStyle.INK));
                    }).modular();
            panel.child(button.pos(x, y).size(ViewerLayout.CONTROL, ViewerLayout.CONTROL)
                    .setEnabledIf(widget -> currentWindow() == null));
        }

        /**
         * Returns the active offscreen window.
         *
         * @return offscreen window instance, or {@code null}
         */
        private static com.sbancuz.offscreen.window.Window current() {
            if (requested != null)
                return requested;
            var owner = owners.get(ModularScreen.getCurrent());
            if (owner != null && owner.get() != null)
                return owner.get();
            var screen = Minecraft.getMinecraft().currentScreen;
            for (var window : com.sbancuz.offscreen.api.OffscreenAPI.getWindows()) {
                if (window.getCurrentUI() != null && window.getCurrentUI().getGuiScreen() == screen)
                    return window;
            }
            return null;
        }

        /**
         * Executes an action within the context of a specific window destination.
         *
         * @param destination window destination object
         * @param action action runnable
         */
        private static void run(Object destination, Runnable action) {
            var window = (com.sbancuz.offscreen.window.Window) destination;
            if (!window.isOpen() || Minecraft.getMinecraft().player == null)
                return;
            var previous = requested;
            requested = window;
            try {
                action.run();
            } catch (RuntimeException | Error failure) {
                if (window.getCurrentUI() == null)
                    window.destroy();
                throw failure;
            } finally {
                requested = previous;
            }
        }

        /**
         * Detaches an action into a new offscreen window.
         *
         * @param opener opener runnable action
         */
        private static void detach(Runnable opener) {
            if (Minecraft.getMinecraft().player == null)
                return;
            Minecraft client = Minecraft.getMinecraft();
            var source = client.currentScreen;
            com.sbancuz.offscreen.api.OffscreenButtons.popOutHidden("Avogadro", true, window -> {
                window.setFrameRateLimit(ViewerFramerate::offscreenLimit);
                styleWindow(window);
                var layout = DesktopLayout.measure(window);
                layouts.put(window, layout);
                window.guiScale(layout.initialScale);
                try {
                    com.sbancuz.offscreen.api.OffscreenAPI.setIcon(window,
                            new net.minecraft.util.ResourceLocation("avogadro", "textures/gui/molecules_icon.png"));
                } catch (java.io.IOException failure) {
                    org.apache.logging.log4j.LogManager.getLogger("Avogadro")
                            .warn("Could not load the viewer window icon", failure);
                }
                run(window, opener);
            }, ClientProxy::afterScreenClosed, () -> {
                if (source != null && client.currentScreen == source)
                    client.displayGuiScreen(null);
            }).run();
        }

        /** The desktop client area owns the panel background. */
        private static void styleWindow(com.sbancuz.offscreen.window.Window window) {
            long revision = UiThemes.paintRevision();
            if (styleRevisions.getOrDefault(window, Long.MIN_VALUE) == revision)
                return;
            int panelColor = StructureStyle.PANEL();
            window.setClearColor(panelColor);
            window.setOpaqueContent(panelColor >>> 24 == 255);
            styleRevisions.put(window, revision);
        }

        /**
         * Computes the scaled resolution for the current offscreen window dimensions.
         *
         * @return scaled resolution
         */
        private static ScaledResolution resolution() {
            Minecraft mc = Minecraft.getMinecraft();
            var window = current();
            var layout = layouts.get(window);
            int scale = layout == null ? new ScaledResolution(mc).getScaleFactor() : window.guiScale();
            int guiWidth = layout == null
                    ? Math.max(1, window.getGuiWidth())
                    : Math.clamp(layout.pixelWidth / scale, 1, 540);
            int guiHeight = layout == null
                    ? Math.max(1, window.getGuiHeight())
                    : Math.clamp(layout.pixelHeight / scale, 1, 380);
            return new ScaledResolution(mc) {
                @Override
                public int getScaledWidth() {
                    return guiWidth;
                }

                @Override
                public int getScaledHeight() {
                    return guiHeight;
                }

                @Override
                public double getScaledWidth_double() {
                    return guiWidth;
                }

                @Override
                public double getScaledHeight_double() {
                    return guiHeight;
                }

                @Override
                public int getScaleFactor() {
                    return scale;
                }
            };
        }

        /**
         * Opens a modular screen inside the active offscreen window.
         *
         * @param screen modular screen
         * @param width viewer width in GUI units
         * @param height viewer height in GUI units
         * @param contentAlpha whether the viewer supplies per-pixel opacity
         */
        private static void open(ModularScreen screen, int width, int height, boolean contentAlpha) {
            var window = current();
            screen.getContext().setSettings(new UISettings());
            new GuiScreenWrapper(screen);
            var delegate = com.sbancuz.offscreen.api.UIRegistry.resolve(screen);
            if (delegate == null)
                throw new IllegalStateException("Offscreen cannot host ModularUI screens");
            owners.put(screen, new WeakReference<>(window));
            screen.openParentOnClose(false);
            window.push(new Hosted(delegate, screen, width, height, contentAlpha));
            fitCurrent(window);
        }

        private static void fitCurrent(com.sbancuz.offscreen.window.Window window) {
            var layout = layouts.get(window);
            if (layout != null && window.getCurrentUI() instanceof Hosted hosted) {
                int maxScale = layout.maximumScale(hosted.width, hosted.height);
                int[] scales = java.util.Arrays.copyOf(GUI_SCALES, maxScale);
                if (!window.setResizeScales(hosted.width, hosted.height, scales)) {
                    window.clearResizeScales();
                    window.setResizable(false);
                    window.fitGui(hosted.width, hosted.height, Math.min(window.guiScale(), maxScale));
                }
            }
        }

        /**
         * Closes a hosted modular screen in its offscreen window.
         *
         * @param screen modular screen
         */
        private static void close(ModularScreen screen) {
            var owner = owners.get(screen);
            var window = owner == null ? null : owner.get();
            if (window == null || !window.isOpen())
                return;
            if (!(window.getCurrentUI() instanceof Hosted hosted) || hosted.screen != screen)
                return;
            if (!window.pop())
                window.destroy();
            else
                fitCurrent(window);
        }

        /**
         * Returns to a specific modular screen within the window stack.
         *
         * @param screen modular screen
         */
        private static void returnTo(ModularScreen screen) {
            var owner = owners.get(screen);
            var window = owner == null ? null : owner.get();
            if (window == null || !window.isOpen())
                return;
            while (!(window.getCurrentUI() instanceof Hosted hosted && hosted.screen == screen)) {
                if (!window.pop())
                    return;
            }
            fitCurrent(window);
        }

        /**
         * Closes a specific offscreen window.
         *
         * @param window window object
         */
        private static void closeWindow(Object window) {
            com.sbancuz.offscreen.api.OffscreenAPI.close((com.sbancuz.offscreen.window.Window) window);
        }
    }

    /** Host UI implementation wrapping ModularUI screens for offscreen rendering and frame scoping. */
    private static final class Hosted implements com.sbancuz.offscreen.api.HostUI {
        private final com.sbancuz.offscreen.api.HostUI delegate;
        private final ModularScreen screen;
        private final int width, height;
        private final Runnable background;
        private final ViewerFrameScope frames = new ViewerFrameScope();
        private final com.sbancuz.offscreen.scope.Scope scope;
        private int scopeDepth;

        /**
         * Creates a hosted offscreen UI wrapper.
         *
         * @param delegate delegate host UI
         * @param screen modular screen
         * @param width viewer width in GUI units
         * @param height viewer height in GUI units
         * @param contentAlpha whether the viewer supplies per-pixel opacity
         */
        private Hosted(com.sbancuz.offscreen.api.HostUI delegate, ModularScreen screen, int width, int height,
                boolean contentAlpha) {
            // A custom background tells Offscreen to retain the content alpha written by the table.
            background = contentAlpha ? () -> {} : null;
            this.delegate = delegate;
            this.screen = screen;
            this.width = width;
            this.height = height;
            this.scope = new com.sbancuz.offscreen.scope.Scope() {
                @Override
                public void enter() {
                    frames.enter();
                    try {
                        if (scopeDepth == 0)
                            delegate.scope().enter();
                        scopeDepth++;
                    } catch (RuntimeException | Error failure) {
                        frames.restore();
                        throw failure;
                    }
                }

                @Override
                public void restore() {
                    try {
                        if (--scopeDepth == 0)
                            delegate.scope().restore();
                    } finally {
                        frames.restore();
                    }
                }
            };
        }

        /**
         * Returns the rendering scope associated with this host UI.
         *
         * @return scope
         */
        @Override
        public com.sbancuz.offscreen.scope.Scope scope() {
            return scope;
        }

        /**
         * Returns the underlying Minecraft GUI screen.
         *
         * @return GUI screen
         */
        @Override
        public net.minecraft.client.gui.GuiScreen getGuiScreen() {
            return delegate.getGuiScreen();
        }

        /**
         * Handles screen resize events.
         *
         * @param width new screen width
         * @param height new screen height
         */
        @Override
        public void onResize(int width, int height) {
            delegate.onResize(width, height);
        }

        /** Updates UI state and logic ticks. */
        @Override
        public void update() {
            delegate.update();
        }

        /**
         * Processes raw input frame events.
         *
         * @param event frame input event
         * @param partialTicks partial tick time interpolation factor
         */
        @Override
        public void onInput(com.sbancuz.offscreen.window.input.FrameEvent event, float partialTicks) {
            delegate.onInput(event, partialTicks);
        }

        /**
         * Renders the host UI frame within scoped boundaries and frame timing controls.
         *
         * @param mc Minecraft client
         * @param x x screen position
         * @param y y screen position
         * @param partialTicks partial tick time interpolation factor
         * @param now current timestamp
         */
        @Override
        public void draw(Minecraft mc, int x, int y, float partialTicks, long now) {
            var window = Backend.current();
            if (window != null) {
                Backend.styleWindow(window);
                window.setBackground(background);
            }
            frames.beginFrame();
            try {
                delegate.draw(mc, x, y, partialTicks, now);
            } finally {
                frames.endFrame();
            }
        }

        /** Disposes host UI resources, scopes, and unregisters the screen ownership mapping. */
        @Override
        public void dispose() {
            scope.enter();
            try {
                delegate.dispose();
            } finally {
                try {
                    scope.restore();
                } finally {
                    frames.dispose();
                    Backend.owners.remove(screen);
                }
            }
        }
    }
}
