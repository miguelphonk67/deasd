package com.skysquid.utils;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingHurtEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** El palo: un item (por defecto un stick con CustomModelData) que da ventajas a quien lo lleva en la mano. */
public final class Palo {
    private static final class Guard { int hits, last, brokenUntil; }

    private static final Map<UUID, Boolean> state = new HashMap<>();   // ya aplicamos anims del palo?
    private static final Map<UUID, Guard> guards = new HashMap<>();

    public static void clear() { state.clear(); guards.clear(); }

    /** Obliga a revisar de nuevo las animaciones de este jugador. */
    public static void reset(ServerPlayer p) { state.remove(p.getUUID()); }

    /** Fuerza a revisar las animaciones en el proximo tick (p. ej. tras darle o quitarle el palo). */
    public static void markDirty(ServerPlayer p) { state.put(p.getUUID(), true); }

    public static boolean enabled() { return SkySquidMod.config.paloEnabled; }

    public static boolean isPalo(ItemStack s) {
        if (s.isEmpty()) return false;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(s.getItem());
        if (!id.toString().equals(AnimConfig.PALO_ITEM.get())) return false;
        int model = AnimConfig.PALO_MODEL.get();
        return model <= 0 || (s.hasTag() && s.getTag().getInt("CustomModelData") == model);
    }

    /** Lo lleva en la mano: es lo que activa animaciones, efectos y guardia. */
    public static boolean holding(Player p) { return enabled() && isPalo(p.getMainHandItem()); }

    /** Lo tiene en cualquier parte del inventario (para el tumbado, que ya no "equipa"). */
    public static boolean owns(Player p) {
        if (!enabled()) return false;
        for (ItemStack s : p.getInventory().items) if (isPalo(s)) return true;
        for (ItemStack s : p.getInventory().offhand) if (isPalo(s)) return true;
        return false;
    }

    public static ItemStack take(Player p) {
        if (isPalo(p.getMainHandItem())) return p.getMainHandItem().split(1);
        for (ItemStack s : p.getInventory().items) if (isPalo(s)) return s.split(1);
        for (ItemStack s : p.getInventory().offhand) if (isPalo(s)) return s.split(1);
        return ItemStack.EMPTY;
    }

    public static void give(Player to, ItemStack s) {
        if (s.isEmpty()) return;
        if (to.getMainHandItem().isEmpty()) to.setItemInHand(InteractionHand.MAIN_HAND, s);
        else if (!to.getInventory().add(s)) to.drop(s, false);
    }

    public static ItemStack make() {
        ItemStack s = new ItemStack(BuiltInRegistries.ITEM.get(new ResourceLocation(AnimConfig.PALO_ITEM.get())));
        if (AnimConfig.PALO_MODEL.get() > 0) s.getOrCreateTag().putInt("CustomModelData", AnimConfig.PALO_MODEL.get());
        s.setHoverName(Component.literal("§fPalo"));
        return s;
    }

    // ---------- cada tick ----------

    public static void tick(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            UUID id = p.getUUID();
            if (!p.isAlive() || Game.isBusy(id)) continue;   // en tumbado o duelo mandan sus propios emotes
            boolean now = holding(p);
            Boolean prev = state.get(id);
            if (prev == null && !now) {
                state.put(id, false);
                continue;
            }
            if (prev == null || prev != now) {
                state.put(id, now);
                switchAnims(p, now);
            }
            if (now && p.tickCount % 10 == 0) effects(p);
        }
    }

    private static void switchAnims(ServerPlayer p, boolean on) {
        if (on) {
            Game.run(p, List.of("morpher {player} set anim " + AnimConfig.PALO_FILE.get(),
                    "morpher {player} specialpose true"));
            effects(p);
        } else {
            // sin palo: fuera specialpose y animaciones por defecto (el modelo y la layer no se tocan)
            Game.run(p, List.of("morpher {player} specialpose false",
                    "morpher {player} set anim " + AnimConfig.RESTORE_FILE.get()));
            clearEffect(p, MobEffects.DAMAGE_RESISTANCE);
            clearEffect(p, MobEffects.MOVEMENT_SLOWDOWN);
        }
    }

    private static void effects(ServerPlayer p) {
        if (AnimConfig.PALO_RES.get() >= 0)
            p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 30, AnimConfig.PALO_RES.get(), true, false, false));
        if (AnimConfig.PALO_SLOW.get() >= 0)
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, AnimConfig.PALO_SLOW.get(), true, false, false));
    }

    private static void clearEffect(ServerPlayer p, MobEffect effect) {
        MobEffectInstance e = p.getEffect(effect);
        if (e != null && e.isAmbient() && e.getDuration() <= 30) p.removeEffect(effect);
    }

    // ---------- guardia (agacharse con el palo) ----------

    /** true = el golpe se bloquea. */
    public static boolean guard(ServerPlayer p, DamageSource source) {
        if (!AnimConfig.PALO_SHIELD.get() || !holding(p) || !p.isShiftKeyDown()) return false;
        if (source.is(DamageTypeTags.BYPASSES_SHIELD) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        Vec3 from = source.getSourcePosition();
        if (from == null) return false;

        Guard g = guards.computeIfAbsent(p.getUUID(), x -> new Guard());
        int now = p.getServer().getTickCount();
        if (now < g.brokenUntil) return false;

        Vec3 view = p.getViewVector(1f), to = from.subtract(p.position());
        Vec3 flatView = new Vec3(view.x, 0, view.z).normalize(), flatTo = new Vec3(to.x, 0, to.z).normalize();
        double half = Math.toRadians(AnimConfig.PALO_SHIELD_ANGLE.get() / 2.0);
        if (flatView.dot(flatTo) < Math.cos(half)) return false;

        if (now - g.last > AnimConfig.PALO_SHIELD_RECOVER.get() * 20) g.hits = 0;
        g.last = now;
        g.hits++;
        p.level().playSound(null, p.blockPosition(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 1f, 1f);
        if (g.hits >= AnimConfig.PALO_SHIELD_HITS.get()) {
            g.hits = 0;
            g.brokenUntil = now + AnimConfig.PALO_SHIELD_COOLDOWN.get() * 20;
            p.level().playSound(null, p.blockPosition(), SoundEvents.SHIELD_BREAK, SoundSource.PLAYERS, 1f, 1f);
            p.displayClientMessage(Component.literal("§cGuardia rota"), true);
        }
        return true;
    }

    // ---------- empuje extra al pegar ----------

    public static void bonusKnockback(LivingHurtEvent e) {
        int level = AnimConfig.PALO_KB.get();
        if (level <= 0 || !(e.getSource().getEntity() instanceof ServerPlayer attacker)
                || e.getSource().getDirectEntity() != attacker || !holding(attacker)) return;
        float yaw = attacker.getYRot() * 0.017453292f;
        e.getEntity().knockback(0.5f * level, Mth.sin(yaw), -Mth.cos(yaw));
    }

    private Palo() {}
}
