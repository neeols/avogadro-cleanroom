package io.github.wurtzitane.avogadro.client;

import java.util.concurrent.*;
import java.util.function.Consumer;

import io.github.wurtzitane.avogadro.cas.CasService;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.util.text.event.ClickEvent;
import net.minecraft.util.text.event.HoverEvent;
/** Owns one cancellable local import job; no credential or command is forwarded to the server. */
public final class CasCommands {
    private static final ThreadPoolExecutor WORKER = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(1), r -> {
                Thread t = new Thread(r, "Avogadro CAS");
                t.setDaemon(true);
                return t;
            });
    private static Future<?> job;
    private CasCommands() {}

    /** Cancels the task owned by the departing client connection. */
    public static synchronized void disconnect() {
        if (job != null)
            job.cancel(true);
        WORKER.purge();
    }

    /** Sends separate chat rows, with one heading and clickable navigation instead of a repeated message prefix. */
    private static void showHelp(Minecraft mc, String topic) {
        var lines = CasService.help(topic);
        if (mc.player == null)
            return;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            var row = new TextComponentString("");
            if (line.startsWith("  ")) {
                int separator = line.indexOf(" — ");
                var usage = new TextComponentString(line.substring(0, separator));
                usage.getStyle().setColor(TextFormatting.AQUA);
                // Suggest rather than execute: import and cache commands can change local files.
                String usageText = line.substring(2, separator);
                String command = usageText.split("[<\\[]", 2)[0].strip();
                boolean option = command.startsWith("--");
                usage.getStyle()
                        .setClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND,
                                "/avogadro cas " + (option ? "import <CAS RN> " + usageText : command + " ")))
                        .setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                new TextComponentString("Click to prepare the command; fill in its arguments.")));
                row.appendSibling(usage);
                var description = new TextComponentString(" — " + line.substring(separator + 3));
                description.getStyle().setColor(TextFormatting.GRAY);
                row.appendSibling(description);
            } else {
                row.appendText(line.equals("Commands below omit the cas prefix.")
                        ? "Use /avogadro cas before each command."
                        : line.replace("Example: cas ", "Example: /avogadro cas "));
                row.getStyle().setColor(i == 0 ? TextFormatting.GOLD : TextFormatting.GRAY).setBold(i == 0);
            }
            mc.player.sendMessage(row);
        }
        var navigation = new TextComponentString("");
        String[] pages = {"commands", "options", "files", "items", "presentation", "tools"};
        String[] labels = {"Commands", "Names & IDs", "Files", "Items", "Display", "Setup & cache"};
        for (int i = 0; i < pages.length; i++) {
            if (i > 0)
                navigation.appendText("  ");
            var link = new TextComponentString("[" + labels[i] + "]");
            link.getStyle().setColor(pages[i].equals(topic) ? TextFormatting.WHITE : TextFormatting.AQUA)
                    .setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/avogadro cas help " + pages[i]))
                    .setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                            new TextComponentString("Show " + labels[i].toLowerCase(java.util.Locale.ROOT))));
            navigation.appendSibling(link);
        }
        mc.player.sendMessage(navigation);
    }

    /** Handles local CAS commands and schedules all messages and previews on the client thread. */
    public static synchronized void execute(String[] args) {
        Minecraft mc = Minecraft.getMinecraft();
        if (args.length == 1 || args.length >= 2 && args[1].equals("help")) {
            if (args.length > 3)
                throw new CasService.Problem("Use /avogadro cas help <page>");
            showHelp(mc, args.length < 3 ? "commands" : args[2]);
            return;
        }
        var player = mc.player;
        var world = mc.world;
        if (args.length == 2 && args[1].equals("configure")) {
            if (mc.currentScreen instanceof GuiChat) {
                // Chat closes itself after dispatching the command.
                ClientProxy.afterScreenClosed(() -> {
                    if (mc.player == player && mc.world == world && mc.currentScreen == null) {
                        mc.displayGuiScreen(new CasKeyScreen(null));
                    }
                });
            } else {
                mc.displayGuiScreen(new CasKeyScreen(mc.currentScreen));
            }
            return;
        }
        Consumer<ITextComponent> chat = message -> mc.addScheduledTask(() -> {
            if (mc.player != null && mc.player == player && mc.world == world)
                mc.player.sendMessage(new TextComponentString("Avogadro: ").appendSibling(message));
        });
        Consumer<String> out = text -> chat.accept(new TextComponentString(text));
        if (args.length == 2 && args[1].equals("cancel")) {
            if (job != null)
                job.cancel(true);
            out.accept("Cancellation requested.");
            return;
        }
        if (args.length == 2 && args[1].equals("status")) {
            out.accept(job != null && !job.isDone() ? "CAS operation running" : "CAS idle");
            return;
        }
        if (job != null && !job.isDone()) {
            out.accept("A CAS operation is running; cancel it first.");
            return;
        }
        WORKER.purge();
        if (WORKER.getQueue().remainingCapacity() == 0) {
            out.accept("A cancelled CAS operation is still finishing; try again shortly.");
            return;
        }
        job = WORKER.submit(() -> {
            try {
                new CasService(mc.gameDir.toPath(), spec -> mc.addScheduledTask(() -> {
                    if (mc.player != player || mc.world != world)
                        return;
                    var loaded = io.github.wurtzitane.avogadro.molecule.MoleculeLoader
                            .load(java.util.Map.of(spec.id(), spec.json()), java.util.Map.of());
                    var definition = loaded.definitions().get(spec.id());
                    if (definition != null)
                        MoleculeExaminer.open(definition);
                })).execute(args, out, (text, directory) -> {
                    var link = new TextComponentString(text);
                    link.getStyle().setColor(TextFormatting.AQUA).setItalic(true)
                            .setClickEvent(new ClickEvent(ClickEvent.Action.OPEN_FILE, directory.toString()))
                            .setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                    new TextComponentString("Open folder")));
                    chat.accept(link);
                });
            } catch (CasService.Problem failure) {
                out.accept(failure.getMessage());
            } catch (InterruptedException cancelled) {
                Thread.currentThread().interrupt();
                out.accept("CAS operation cancelled.");
            } catch (Exception failure) {
                out.accept(
                        "CAS operation failed. Check your key, identifier, options and output path. Use cas help; existing files were preserved.");
            }
        });
    }
}
