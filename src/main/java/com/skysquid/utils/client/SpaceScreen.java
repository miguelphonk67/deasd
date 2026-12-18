package com.skysquid.utils.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.skysquid.utils.Net;
import com.skysquid.utils.SkySquidMod;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

/** Duelo de espacios: cada pulsación empuja la barra del centro hacia tu lado. */
public class SpaceScreen extends DuelScreen {
    private static final ResourceLocation KEY = new ResourceLocation(SkySquidMod.ID, "textures/gui/space.png");
    private static final ResourceLocation KEY_DOWN = new ResourceLocation(SkySquidMod.ID, "textures/gui/space_press.png");
    private static final int RED = 0xFFE03A3A, BLUE = 0xFF3A7BE0;

    private final Net.SpaceStart info;
    private long pressedUntil;
    private final long start = Util.getMillis();
    private float target = 0.5f, shown = 0.5f, pulse;
    private boolean spaceDown;

    public SpaceScreen(Net.SpaceStart info) {
        super(Component.literal("Duelo de espacios"));
        this.info = info;
    }

    public void bar(float mine) { target = mine; }

    private long elapsed() { return Util.getMillis() - start - info.countdownTicks() * 50L; }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // el auto-repetir de mantener pulsado no cuenta: hay que soltar y volver a pulsar
        if (keyCode == GLFW.GLFW_KEY_SPACE && !spaceDown && won == null && elapsed() >= 0) {
            spaceDown = true;
            pulse = 1f;
            pressedUntil = Util.getMillis() + 110;   // que un toque rapido tambien se vea
            Net.toServer(new Net.SpacePress());
        }
        return true;
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_SPACE) spaceDown = false;
        return true;
    }

    @Override
    public void render(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        int cx = width / 2, cy = height * 2 / 3;
        shown += (target - shown) * 0.35f;
        pulse = Math.max(0, pulse - 0.12f);

        if (won != null) {
            ctx.drawCenteredString(font, won ? "§a§l¡GANASTE!" : "§c§lPERDISTE", cx, cy - 30, 0xFFFFFF);
        } else if (elapsed() < 0) {
            ctx.drawCenteredString(font, "§ePrepárate... " + (-elapsed() / 1000 + 1), cx, cy - 30, 0xFFFFFF);
        } else {
            // la tecla cambia a la textura presionada mientras se pulsa
            boolean down = spaceDown || Util.getMillis() < pressedUntil;
            ctx.pose().pushPose();
            ctx.pose().translate(cx, cy - 52, 0);
            ctx.pose().scale(1.5f, 1.5f, 1);
            RenderSystem.enableBlend();
            if (down) ctx.blit(KEY_DOWN, -45, -9, 90, 26, 0, 0, 90, 26, 90, 26);   // el cuerpo baja 2 px
            else ctx.blit(KEY, -37, 0, 74, 17, 0, 0, 74, 17, 74, 17);
            ctx.pose().popPose();
        }

        int w = 180, h = 14, x = cx - w / 2, y = cy;
        ctx.fill(x - 2, y - 2, x + w + 2, y + h + 2, 0xFF101014);
        int split = x + Math.round(w * shown);
        ctx.fill(x, y, split, y + h, info.mineRed() ? RED : BLUE);          // tu lado
        ctx.fill(split, y, x + w, y + h, info.mineRed() ? BLUE : RED);      // el rival (el del palo es el rojo)
        ctx.fill(split - 1, y - 4, split + 1, y + h + 4, 0xFFFFFFFF);
        ctx.drawString(font, "Tú", x, y + h + 6, 0xFFFFFF);
        ctx.drawString(font, info.rival(), x + w - font.width(info.rival()), y + h + 6, 0xFFFFFF);
    }
}
