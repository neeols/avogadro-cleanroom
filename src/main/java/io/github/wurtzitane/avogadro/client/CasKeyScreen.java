package io.github.wurtzitane.avogadro.client;

import java.nio.file.Path;

import net.minecraft.client.gui.*;

import org.lwjgl.input.Keyboard;

/** A local masked key prompt; input is never submitted through chat or command history. */
final class CasKeyScreen extends GuiScreen {
    private final GuiScreen parent;
    private final StringBuilder secret = new StringBuilder();
    private String message = "Enter your CAS API key, then Save. Ctrl+V pastes.";
    CasKeyScreen(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        buttonList.add(new GuiButton(0, width / 2 - 100, height / 2 + 20, 95, 20, "Save"));
        buttonList.add(new GuiButton(1, width / 2 + 5, height / 2 + 20, 95, 20, "Cancel"));
    }

    @Override
    public void drawScreen(int x, int y, float ticks) {
        drawDefaultBackground();
        drawCenteredString(fontRenderer, "CAS API key (stored locally)", width / 2, height / 2 - 50, 0xffffff);
        drawCenteredString(fontRenderer, message, width / 2, height / 2 - 30, 0xffffff);
        drawCenteredString(fontRenderer, "*".repeat(Math.min(64, secret.length())), width / 2, height / 2 - 10,
                0xffffff);
        super.drawScreen(x, y, ticks);
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            close();
            return;
        }
        if (key == Keyboard.KEY_BACK) {
            if (!secret.isEmpty())
                secret.deleteCharAt(secret.length() - 1);
            return;
        }
        if (isKeyComboCtrlV(key)) {
            String pasted = getClipboardString().trim();
            if (pasted.length() <= 4096)
                secret.append(pasted);
            return;
        }
        if (c >= 33 && c <= 126 && secret.length() < 4096)
            secret.append(c);
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == 1) {
            close();
            return;
        }
        try {
            char[] value = new char[secret.length()];
            secret.getChars(0, secret.length(), value, 0);
            io.github.wurtzitane.avogadro.cas.CasService
                    .saveKey(mc.gameDir.toPath().resolve("config/avogadro/cas-api-key"), value);
            close();
        } catch (Exception failure) {
            message = "Could not save the key. Check input and file permissions.";
        }
    }

    private void close() {
        secret.setLength(0);
        mc.displayGuiScreen(parent);
    }

    @Override
    public void onGuiClosed() {
        secret.setLength(0);
    }
}
