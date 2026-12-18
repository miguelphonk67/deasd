package com.skysquid.utils.client;

import net.minecraft.Util;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Base de las pantallas de duelo: ni Esc ni pausa, y un cierre con el resultado. */
public abstract class DuelScreen extends Screen {
    protected Boolean won;
    protected long closeAt;

    protected DuelScreen(Component title) { super(title); }

    public void end(boolean won) {
        this.won = won;
        closeAt = Util.getMillis() + 1200;
    }

    public boolean finished() { return won != null && Util.getMillis() >= closeAt; }

    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public boolean isPauseScreen() { return false; }
}
