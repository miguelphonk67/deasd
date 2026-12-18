package com.skysquid.utils.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.skysquid.utils.Net;
import com.skysquid.utils.SkySquidMod;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.Util;

import java.util.Random;

/** Círculo que se cierra en un punto al azar: hay que pulsar la tecla cuando el aro toque la zona roja. */
public class QteScreen extends DuelScreen {
    private static final float OUTER = 44, TARGET = 24, END = 8;
    private static final long FADE_MS = 280;

    private final Net.DuelStart duel;
    private final long start = Util.getMillis();
    private int reported;            // rondas ya enviadas
    private int mine, rival;
    private int fadeRound;
    private long fadeStart;
    private boolean fadeHit;

    public QteScreen(Net.DuelStart duel) {
        super(Component.literal("Forcejeo"));
        this.duel = duel;
    }

    private long elapsed() { return Util.getMillis() - start - duel.countdownTicks() * 50L; }
    private long slot() { return duel.slotTicks() * 50L; }
    private float radius(long t) { return OUTER + (END - OUTER) * (t % slot()) / slot(); }
    /** Momento dentro de la ronda en que el aro cae justo en el centro de la zona. */
    private float perfect() { return slot() * (OUTER - TARGET) / (OUTER - END); }

    public void score(int mine, int rival) { this.mine = mine; this.rival = rival; }

    private void report(boolean hit) {
        Net.toServer(new Net.Press(duel.duel(), reported, hit));
        reported++;
    }

    /** Las rondas que se dejan pasar cuentan como fallo. */
    @Override
    public void tick() {
        while (won == null && reported < duel.keys().length() && elapsed() >= (reported + 1) * slot()) report(false);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        long t = elapsed();
        if (won != null || t < 0 || keyCode < 'A' || keyCode > 'Z') return true;
        int round = (int) (t / slot());
        if (round != reported || round >= duel.keys().length()) return true;   // un intento por ronda
        boolean hit = keyCode == duel.keys().charAt(round)
                && Math.abs(t % slot() - perfect()) <= duel.windowMs() / 2f;
        fadeRound = round;
        fadeStart = Util.getMillis();
        fadeHit = hit;
        report(hit);
        if (minecraft != null && minecraft.player != null) {
            minecraft.player.playSound(hit ? SoundEvents.EXPERIENCE_ORB_PICKUP : SoundEvents.NOTE_BLOCK_BASS.value(), 0.7f, 1f);
        }
        return true;
    }

    /** Punto al azar alrededor del centro: ni encima del medio ni cerca de los bordes. */
    private int[] point(int round) {
        Random random = new Random((duel.duel() * 31L + round + 1) * 0x9E3779B97F4A7C15L);
        double angle = random.nextDouble() * Math.PI * 2;
        double far = 0.6 + random.nextDouble() * 0.4;
        return new int[]{
                width / 2 + (int) (Math.cos(angle) * far * width * 0.25),
                height / 2 + (int) (Math.sin(angle) * far * height * 0.25)};
    }

    @Override
    public void render(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        ctx.drawCenteredString(font, "Tú " + mine + "  -  " + rival + " " + duel.rival(), width / 2, 16, 0xFFFFFF);
        if (won != null) {
            ctx.drawCenteredString(font, won ? "§a§l¡GANASTE!" : "§c§lPERDISTE", width / 2, height / 2, 0xFFFFFF);
            return;
        }
        long t = elapsed();
        if (t < 0) {
            ctx.drawCenteredString(font, "§ePrepárate... " + (-t / 1000 + 1), width / 2, height / 2, 0xFFFFFF);
            return;
        }

        // la que se acaba de pulsar se agranda y se desvanece
        long since = Util.getMillis() - fadeStart;
        if (fadeStart > 0 && since < FADE_MS) {
            float k = since / (float) FADE_MS;
            int[] p = point(fadeRound);
            ctx.pose().pushPose();
            ctx.pose().translate(p[0], p[1], 0);
            ctx.pose().scale(1 + 0.35f * k, 1 + 0.35f * k, 1);
            prompt(ctx, fadeRound, 1 - k, fadeHit ? 0x50E070 : 0xE04050);
            ctx.pose().popPose();
        }

        int round = (int) (t / slot());
        if (round < reported || round >= duel.keys().length()) return;
        int[] p = point(round);
        ctx.pose().pushPose();
        ctx.pose().translate(p[0], p[1], 0);
        prompt(ctx, round, 1f, -1);
        ring(ctx, radius(t));
        ctx.pose().popPose();
    }

    /** Dibuja círculo y tecla centrados en (0,0). flash = color tras pulsar, o -1. */
    private void prompt(GuiGraphics ctx, int round, float alpha, int flash) {
        float half = duel.windowMs() / 2f / slot() * (OUTER - END);
        circle(ctx, OUTER, fade(0x60909098, alpha));
        circle(ctx, TARGET + half, fade(flash < 0 ? 0xE0D04050 : 0xE0000000 | flash, alpha));
        circle(ctx, TARGET - half, fade(0xE0E8E8EC, alpha));
        String key = String.valueOf(Character.toLowerCase(duel.keys().charAt(round)));
        RenderSystem.enableBlend();
        ctx.setColor(1f, 1f, 1f, alpha);
        ctx.blit(new ResourceLocation(SkySquidMod.ID, "textures/gui/keys/" + key + ".png"),
                -15, -15, 30, 30, 0, 0, 60, 60, 60, 60);
        ctx.setColor(1f, 1f, 1f, 1f);
    }

    private static int fade(int color, float alpha) {
        return (int) ((color >>> 24) * alpha) << 24 | color & 0xFFFFFF;
    }

    private static void circle(GuiGraphics ctx, float r, int color) {
        for (int y = (int) -r; y <= r; y++) {
            int x = (int) Math.round(Math.sqrt(r * r - y * y));
            ctx.fill(-x, y, x, y + 1, color);
        }
    }

    private static void ring(GuiGraphics ctx, float r) {
        for (int i = 0; i < 180; i++) {
            double a = Math.PI * 2 * i / 180;
            int x = (int) Math.round(Math.cos(a) * r), y = (int) Math.round(Math.sin(a) * r);
            ctx.fill(x - 1, y - 1, x + 1, y + 1, 0xFFFFFFFF);
        }
    }
}
