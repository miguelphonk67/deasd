package com.skysquid.utils.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.skysquid.utils.Game;
import com.skysquid.utils.Net;
import com.skysquid.utils.SkySquidMod;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.Input;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.Map;

@Mod.EventBusSubscriber(modid = SkySquidMod.ID, value = Dist.CLIENT)
public class SkySquidClient {
    private static final ResourceLocation SKULL = new ResourceLocation(SkySquidMod.ID, "textures/gui/skull.png");
    private static final Map<Integer, Float> locks = new HashMap<>();
    private static Net.Hud hud;
    private static DuelScreen duel;
    private static CameraType previous;

    private static final KeyMapping PUSH = new KeyMapping("key.skysquidutils.push",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F, "key.categories.skysquidutils");

    /** La F solo deja de cambiar de mano cuando hay alguien a quien empujar. */
    @SubscribeEvent
    public static void onKey(InputEvent.Key event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.getAction() != GLFW.GLFW_PRESS || mc.screen != null || mc.player == null || mc.level == null
                || hud == null || hud.pushRange() <= 0 || !PUSH.matches(event.getKey(), event.getScanCode())
                || locks.containsKey(mc.player.getId())) return;
        boolean target = mc.level.players().stream().anyMatch(other -> !other.isSpectator()
                && !locks.containsKey(other.getId()) && Game.inPushReach(mc.player, other, hud.pushRange()));
        if (!target) return;
        Net.toServer(new Net.PushRequest());
        while (mc.options.keySwapOffhand.consumeClick()) { }
    }

    public static void handle(Object message) {
        Minecraft mc = Minecraft.getInstance();
        if (message instanceof Net.Hud h) {
            hud = h;
        } else if (message instanceof Net.PoseLock p) {
            if (p.active()) locks.put(p.entity(), p.yaw());
            else locks.remove(p.entity());
        } else if (message instanceof Net.DuelStart start) {
            if (previous == null) previous = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            duel = new QteScreen(start);
            mc.setScreen(duel);
        } else if (message instanceof Net.SpaceStart start) {
            if (previous == null) previous = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            duel = new SpaceScreen(start);
            mc.setScreen(duel);
        } else if (message instanceof Net.SpaceBar bar) {
            if (duel instanceof SpaceScreen s) s.bar(bar.mine());
        } else if (message instanceof Net.Score score) {
            if (duel instanceof QteScreen q) q.score(score.mine(), score.rival());
        } else if (message instanceof Net.DuelEnd end) {
            if (duel == null) return;
            if (end.silent()) {
                if (mc.screen == duel) mc.setScreen(null);
                restore(mc);
            } else {
                duel.end(end.won());
            }
        }
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.phase != TickEvent.Phase.END || mc.level == null) return;
        locks.forEach((id, yaw) -> {
            if (mc.level.getEntity(id) instanceof LivingEntity e) {
                e.yBodyRot = e.yBodyRotO = yaw;
                e.yHeadRot = e.yHeadRotO = yaw;
            }
        });
        if (duel != null) {
            if (duel.finished()) {
                if (mc.screen == duel) mc.setScreen(null);
                restore(mc);
            } else if (mc.screen == null) {
                mc.setScreen(duel);
            }
        }
    }

    /** Tumbado o en duelo: no se puede caminar, saltar ni agacharse. */
    @SubscribeEvent
    public static void onInput(MovementInputUpdateEvent event) {
        if (!locks.containsKey(event.getEntity().getId())) return;
        Input input = event.getInput();
        input.forwardImpulse = 0;
        input.leftImpulse = 0;
        input.up = input.down = input.left = input.right = false;
        input.jumping = false;
        input.shiftKeyDown = false;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        hud = null;
        locks.clear();
        restore(Minecraft.getInstance());
    }

    private static void restore(Minecraft mc) {
        duel = null;
        if (previous != null) mc.options.setCameraType(previous);
        previous = null;
    }

    private static void drawHud(GuiGraphics ctx, int screenWidth, int screenHeight) {
        Minecraft mc = Minecraft.getInstance();
        if (hud == null || !hud.visible() || mc.options.hideGui) return;
        String text = hud.format()
                .replace("{muertos}", String.valueOf(hud.dead()))
                .replace("{limite}", String.valueOf(hud.limit()))
                .replace("{faltan}", String.valueOf(Math.max(0, hud.limit() - hud.dead())));
        int w = 16 + 6 + mc.font.width(text) + 8;
        int h = 22;
        float s = hud.scale();
        float x = hud.corner().endsWith("right") ? screenWidth - w * s - hud.x() : hud.x();
        float y = hud.corner().startsWith("bottom") ? screenHeight - h * s - hud.y() : hud.y();

        ctx.pose().pushPose();
        ctx.pose().translate(x, y, 0);
        ctx.pose().scale(s, s, 1);
        if (hud.background()) ctx.fill(0, 0, w, h, 0xB0101014);
        RenderSystem.enableBlend();
        ctx.blit(SKULL, 4, 3, 16, 16, 0, 0, 32, 32, 32, 32);
        ctx.drawString(mc.font, text, 26, 7, 0xFF000000 | hud.color());
        ctx.pose().popPose();
    }

    @Mod.EventBusSubscriber(modid = SkySquidMod.ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static class Overlays {
        @SubscribeEvent
        public static void keys(RegisterKeyMappingsEvent event) {
            event.register(PUSH);
        }

        @SubscribeEvent
        public static void register(RegisterGuiOverlaysEvent event) {
            event.registerAboveAll("counter", (gui, ctx, partialTick, width, height) -> drawHud(ctx, width, height));
        }
    }
}
