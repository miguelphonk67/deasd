package com.skysquid.utils;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/**
 * Tumba ANTES de aplicar un golpe letal (con prioridad maxima), para que nada alcance a matar al jugador
 * por el camino normal (totems, otros mods, etc.). La guardia del palo se evalua aqui primero.
 */
@Mod.EventBusSubscriber(modid = SkySquidMod.ID)
public final class DownedGuard {
    private static boolean broken;

    private DownedGuard() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttack(LivingAttackEvent event) {
        if (broken) return;
        try {
            handle(event);
        } catch (Throwable t) {
            broken = true;
            SkySquidMod.LOG.error("DownedGuard fallo y se desactiva (el downed sigue por la via normal)", t);
        }
    }

    private static void handle(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        UUID id = p.getUUID();
        DamageSource source = event.getSource();

        if (Game.isEliminating(id)) {              // eliminacion del propio mod: pasa
            if (p.isSpectator()) event.setCanceled(true);
            return;
        }
        Config config = SkySquidMod.config;
        if (!config.canDown(id) || p.isCreative() || p.isSpectator() || !p.isAlive()) return;

        boolean fall = source.is(DamageTypeTags.IS_FALL);
        boolean voidDamage = source.is(DamageTypes.FELL_OUT_OF_WORLD);
        if (config.fallKills && (fall || voidDamage)) return;
        if (!voidDamage && source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;   // /kill: lo resuelve allowDeath

        if (Game.isBusy(id)) {
            if (voidDamage) {
                Game.rescue(p);
                event.setCanceled(true);
            }
            return;
        }
        if (Palo.guard(p, source)) {               // la guardia del palo bloquea antes de tumbar
            event.setCanceled(true);
            return;
        }
        if (!voidDamage && event.getAmount() < p.getHealth() + p.getAbsorptionAmount()) return;   // no es letal
        event.setCanceled(true);
        if (voidDamage) Game.rescue(p);
        Game.down(p);
    }
}
