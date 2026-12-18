package com.skysquid.utils;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** Toda la lógica del servidor: tumbados, duelos y remates. */
public final class Game {
    private static final UUID FREEZE = UUID.fromString("6f1c0d2a-7b7e-4c55-9d0b-51a7c3b0e9f1");
    private static final int COUNTDOWN = 40;

    private record Safe(ServerLevel level, Vec3 pos) {}

    private static final class Spot {
        Vec3 pos;
        float yaw;
        final int since = ticks;
        int left = AnimConfig.SECONDS.get() * 20;   // 0 = sin limite
        int rising = -1;                             // >0 = levantandose solo
        Spot(Vec3 pos, float yaw) { this.pos = pos; this.yaw = yaw; }
    }

    private static final class Duel {
        int id, age, endAge = -1, extra;
        UUID attacker, victim;
        String keys;
        int[] score = new int[2];          // 0 = atacante, 1 = tumbado
        int[] last = {-1, -1};
        boolean victimWon;
        boolean push;                      // duelo de empuje (los dos de pie)
        boolean space, steal, dirty;       // duelo de espacios del palo / le quitan el palo / barra por enviar
        boolean paloA, paloV, paloVictim;  // quien tenia el palo al empezar
        double bar = 0.5;                  // progreso del atacante (0..1)
        int[] lastPress = {-1, -1};
        int slideDelay = AnimConfig.PUSH_DELAY.get();
        int endStart;
        double slideLeft;
    }

    private static final Map<UUID, Spot> downed = new HashMap<>();
    private static final Map<UUID, Spot> frozen = new HashMap<>();   // atacantes en duelo
    private static final List<Duel> duels = new ArrayList<>();
    private static final Set<UUID> eliminating = new HashSet<>();
    private static final List<Map.Entry<Integer, Runnable>> later = new ArrayList<>();
    private static final Map<UUID, Safe> safe = new HashMap<>();
    private static final Map<UUID, Integer> pushReady = new HashMap<>();
    private static final Random RANDOM = new Random();
    private static int nextId = 1;
    private static int ticks;

    public static void clear() {
        downed.clear(); frozen.clear(); duels.clear(); eliminating.clear(); later.clear(); pushReady.clear(); safe.clear(); Palo.clear();
    }

    public static boolean isEliminating(UUID id) { return eliminating.contains(id); }

    public static boolean isDowned(UUID id) { return downed.containsKey(id); }

    private static Duel duelOf(UUID id) {
        for (Duel d : duels) if (d.attacker.equals(id) || d.victim.equals(id)) return d;
        return null;
    }

    public static boolean isBusy(UUID id) { return downed.containsKey(id) || duelOf(id) != null; }

    // ---------- daño y muerte ----------

    public static boolean allowDamage(ServerPlayer p, DamageSource source) {
        if (eliminating.contains(p.getUUID()) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return true;
        if (SkySquidMod.config.fallKills && source.is(DamageTypeTags.IS_FALL)) return true;
        if (duelOf(p.getUUID()) != null) return false;
        return !(SkySquidMod.config.downedInvulnerable && isDowned(p.getUUID()));
    }

    /** false = cancelar la muerte. Activado, solo matan las eliminaciones del propio mod. */
    public static boolean allowDeath(ServerPlayer p, DamageSource source) {
        if (!SkySquidMod.config.canDown(p.getUUID()) || eliminating.contains(p.getUUID())
                || p.isCreative() || p.isSpectator()) return true;
        if (SkySquidMod.config.fallKills
                && (source.is(DamageTypeTags.IS_FALL) || source.is(DamageTypes.FELL_OUT_OF_WORLD))) return true;
        if (source.is(DamageTypes.FELL_OUT_OF_WORLD)) rescue(p);
        p.setHealth(1.0f);
        if (!isBusy(p.getUUID())) down(p);
        return false;
    }

    /** Devuelve del vacio al ultimo suelo que piso (o al spawn). */
    static void rescue(ServerPlayer p) {
        Safe to = safe.get(p.getUUID());
        if (to == null) {
            var spawn = p.server.overworld().getSharedSpawnPos();
            to = new Safe(p.server.overworld(), new Vec3(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5));
        }
        p.stopRiding();
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0;
        p.teleportTo(to.level(), to.pos().x, to.pos().y, to.pos().z, p.getYRot(), p.getXRot());
        Spot spot = downed.containsKey(p.getUUID()) ? downed.get(p.getUUID()) : frozen.get(p.getUUID());
        if (spot != null) spot.pos = to.pos();
    }

    public static void onDeath(ServerPlayer p) {
        boolean wasBusy = isBusy(p.getUUID());
        Duel d = duelOf(p.getUUID());
        if (d != null) cancel(p.getServer(), d, p.getUUID());
        downed.remove(p.getUUID());
        eliminating.remove(p.getUUID());
        if (wasBusy) release(p);
        if (SkySquidMod.config.autoCount) {
            SkySquidMod.config.addDead(1);
            SkySquidMod.config.save();
            SkySquidMod.syncHud(p.getServer());
        }
    }

    public static void onRespawn(ServerPlayer p) {
        // Morpher restaura su estado al reaparecer; limpiamos un poco después
        schedule(10, () -> { if (!isBusy(p.getUUID())) restore(p); });
    }

    // ---------- tumbar / levantar ----------

    public static void down(ServerPlayer p) {
        p.stopRiding();
        p.setHealth(1.0f);
        p.removeAllEffects();
        p.clearFire();
        downed.put(p.getUUID(), new Spot(p.position(), p.getYRot()));
        freeze(p, true);
        pose(p);
        lock(p, p.getYRot(), true);
        p.displayClientMessage(Component.literal("§cEstás tumbado."), true);
    }

    public static void revive(ServerPlayer p) {
        if (!isDowned(p.getUUID())) return;     // a quien no esta tumbado no se le toca
        Duel d = duelOf(p.getUUID());
        ServerPlayer other = null;
        if (d != null) {
            other = player(p.getServer(), d.attacker.equals(p.getUUID()) ? d.victim : d.attacker);
            cancel(p.getServer(), d, null);
        }
        downed.remove(p.getUUID());
        p.displayClientMessage(Component.empty(), true);
        p.setHealth(p.getMaxHealth() * SkySquidMod.config.reviveHealth);
        release(p);
        p.closeContainer();
        if (other != null) other.closeContainer();
    }

    public static void eliminate(ServerPlayer victim, ServerPlayer attacker) {
        eliminating.add(victim.getUUID());
        victim.removeAllEffects();       // que Resistencia no lo salve
        victim.invulnerableTime = 0;
        if (attacker != null) victim.hurt(victim.damageSources().playerAttack(attacker), 100000f);
        // daño normal en vez de kill (tambien si el PvP esta apagado y el golpe no entro)
        if (victim.isAlive()) victim.hurt(victim.damageSources().generic(), 100000f);
        eliminating.remove(victim.getUUID());
    }

    private static void release(ServerPlayer p) {
        frozen.remove(p.getUUID());
        freeze(p, false);
        lock(p, 0, false);
        restore(p);
    }

    private static void pose(ServerPlayer p) {
        List<String> commands = new ArrayList<>(List.of(
                "morpher {player} visible true",
                "morpher {player} set anim " + AnimConfig.FILE.get()));
        if (AnimConfig.SPECIAL_POSE.get()) commands.add("morpher {player} specialpose true");
        run(p, commands);
        // margen para que Morpher cambie de archivo antes del emote
        schedule(3, () -> {
            Spot s = downed.get(p.getUUID());
            if (s != null && s.rising < 0 && duelOf(p.getUUID()) == null) emote(p, AnimConfig.DOWNED.get());
        });
    }

    private static void restore(ServerPlayer p) {
        List<String> commands = new ArrayList<>();
        commands.add("morpher {player} stop");
        if (AnimConfig.SPECIAL_POSE.get()) commands.add("morpher {player} specialpose false");
        commands.add("morpher {player} set anim " + AnimConfig.RESTORE_FILE.get());
        run(p, commands);
        Palo.reset(p);
    }

    /** Para que seguir pegando justo al tumbar no arranque el duelo sin querer. */
    public static boolean canHit(UUID id) {
        Spot s = downed.get(id);
        return s != null && s.rising < 0 && ticks - s.since >= AnimConfig.HIT_DELAY.get();
    }

    // ---------- duelo ----------

    public static boolean startDuel(ServerPlayer attacker, ServerPlayer victim) {
        if (!isDowned(victim.getUUID()) || duelOf(victim.getUUID()) != null || isBusy(attacker.getUUID())
                || attacker == victim || !attacker.isAlive() || attacker.isSpectator()) return false;

        Spot spot = downed.get(victim.getUUID());
        if (spot.rising >= 0) return false;
        float yaw = spot.yaw + 180f;   // el de arriba mira hacia la cabeza del tumbado
        attacker.stopRiding();
        frozen.put(attacker.getUUID(), new Spot(spot.pos, yaw));
        attacker.connection.teleport(spot.pos.x, spot.pos.y, spot.pos.z, yaw, 30f);
        freeze(attacker, true);
        lock(attacker, yaw, true);
        lock(victim, spot.yaw, true);
        run(attacker, List.of("morpher {player} set anim " + AnimConfig.FILE.get()));

        Duel d = new Duel();
        d.attacker = attacker.getUUID();
        d.victim = victim.getUUID();
        d.paloVictim = Palo.owns(victim);
        duels.add(d);
        // un tick de margen para que Morpher cambie el archivo de animación
        schedule(3, () -> {
            if (!duels.contains(d)) return;
            emote(attacker, AnimConfig.DUEL_TOP.get());
            emote(victim, AnimConfig.DUEL_BOTTOM.get());
        });
        begin(d, attacker, victim, SkySquidMod.config.rounds);
        return true;
    }

    private static void begin(Duel d, ServerPlayer a, ServerPlayer v, int rounds) {
        String letters = "ABCDEFGKMOQRU";   // las teclas que tienen textura
        StringBuilder keys = new StringBuilder();
        char prev = 0;
        while (keys.length() < rounds) {
            char c = letters.charAt(RANDOM.nextInt(letters.length()));
            if (c != prev) keys.append(prev = c);
        }
        d.id = nextId++;
        d.age = 0;
        d.keys = keys.toString();
        d.score = new int[2];
        d.last = new int[]{-1, -1};
        int slot = SkySquidMod.config.slotTicks;
        Net.to(a, new Net.DuelStart(d.id, d.keys, COUNTDOWN, slot, AnimConfig.WINDOW.get(), v.getGameProfile().getName()));
        Net.to(v, new Net.DuelStart(d.id, d.keys, COUNTDOWN, slot, AnimConfig.WINDOW.get(), a.getGameProfile().getName()));
    }

    public static void press(ServerPlayer p, Net.Press press) {
        Duel d = duelOf(p.getUUID());
        if (d == null || d.space || d.endAge >= 0 || press.duel() != d.id) return;
        int side = p.getUUID().equals(d.attacker) ? 0 : 1;
        int round = press.round();
        // cada ronda cuenta una vez y no puede llegar antes de tiempo
        if (round <= d.last[side] || round >= d.keys.length()
                || d.age + 40 < COUNTDOWN + round * SkySquidMod.config.slotTicks) return;
        d.last[side] = round;
        if (press.hit()) d.score[side]++;
        ServerPlayer a = player(p.getServer(), d.attacker), v = player(p.getServer(), d.victim);
        if (a != null) Net.to(a, new Net.Score(d.score[0], d.score[1]));
        if (v != null) Net.to(v, new Net.Score(d.score[1], d.score[0]));
    }

    private static void finish(MinecraftServer server, Duel d) {
        ServerPlayer a = player(server, d.attacker), v = player(server, d.victim);
        if (a == null || v == null) { cancel(server, d, a == null ? d.attacker : d.victim); return; }
        if (d.score[0] == d.score[1] && d.extra < 3) {     // empate: muerte súbita
            d.extra++;
            a.displayClientMessage(Component.literal("§e¡Empate! Ronda extra"), true);
            v.displayClientMessage(Component.literal("§e¡Empate! Ronda extra"), true);
            begin(d, a, v, 3);
            return;
        }
        d.victimWon = d.score[1] >= d.score[0];
        Net.to(a, new Net.DuelEnd(!d.victimWon, false));
        Net.to(v, new Net.DuelEnd(d.victimWon, false));
        d.endStart = d.age;
        if (d.push) {
            emote(d.victimWon ? v : a, AnimConfig.PUSH_WIN.get());
            emote(d.victimWon ? a : v, AnimConfig.PUSH_LOSE.get());
            d.slideLeft = AnimConfig.PUSH_BLOCKS.get();
            d.endAge = d.age + AnimConfig.PUSH_TICKS.get();
        } else if (d.victimWon) {
            emote(v, AnimConfig.FREED_WINNER.get());
            emote(a, AnimConfig.FREED_LOSER.get());
            d.endAge = d.age + AnimConfig.FREED_TICKS.get();
        } else {
            emote(a, AnimConfig.FINISH_ATTACKER.get());
            emote(v, AnimConfig.FINISH_VICTIM.get());
            d.endAge = d.age + AnimConfig.FINISH_TICKS.get();
        }
    }

    private static void resolve(MinecraftServer server, Duel d) {
        ServerPlayer a = player(server, d.attacker), v = player(server, d.victim);
        if (a == null || v == null) { cancel(server, d, a == null ? d.attacker : d.victim); return; }
        duels.remove(d);
        if (d.push) {
            ServerPlayer loser = d.victimWon ? a : v, winner = d.victimWon ? v : a;
            if (d.space && d.steal) PaloBridge.transfer(loser, winner);
            endPush(a, d);
            endPush(v, d);
            hurt(loser, AnimConfig.PUSH_DAMAGE.get().floatValue());
            return;
        }
        release(a);
        if (d.victimWon) {
            revive(v);
            hurt(a, SkySquidMod.config.attackerDamage);
        } else {
            if (d.paloVictim && Palo.owns(v)) {
                // el palo le salva la vida: se lo quitan y vuelve a quedar tumbado, con menos tiempo
                PaloBridge.transfer(v, a);
                Spot spot = downed.get(v.getUUID());
                if (spot != null) {
                    int full = AnimConfig.SECONDS.get() * 20;
                    spot.left = full == 0 ? 0 : Math.max(20, (int) (full * AnimConfig.PALO_LOSS_TIME.get()));
                    spot.rising = -1;
                }
                Palo.reset(a);
                Palo.reset(v);
                pose(v);
            } else {
                downed.remove(v.getUUID());
                release(v);
                eliminate(v, a);
            }
        }
    }

    /** Se interrumpe el duelo (alguien salió o murió). El tumbado sigue tumbado salvo que se vaya el atacante. */
    private static void cancel(MinecraftServer server, Duel d, UUID gone) {
        duels.remove(d);
        ServerPlayer a = player(server, d.attacker), v = player(server, d.victim);
        if (d.push) {
            frozen.remove(d.attacker);
            frozen.remove(d.victim);
            if (a != null) { Net.to(a, new Net.DuelEnd(false, gone == null)); endPush(a, d); }
            if (v != null) { Net.to(v, new Net.DuelEnd(false, gone == null)); endPush(v, d); }
            return;
        }
        if (a != null) { Net.to(a, new Net.DuelEnd(false, gone == null)); release(a); }
        frozen.remove(d.attacker);
        if (v != null) {
            Net.to(v, new Net.DuelEnd(false, gone == null));
            if (d.attacker.equals(gone)) revive(v);
            else if (gone != null && !d.victim.equals(gone)) pose(v);
        }
    }

    public static void onDisconnect(ServerPlayer p) {
        Duel d = duelOf(p.getUUID());
        if (d != null) cancel(p.getServer(), d, p.getUUID());
    }

    /** Salir del servidor no sirve para librarse: vuelve tumbado. */
    public static void onJoin(ServerPlayer p) {
        Spot s = downed.get(p.getUUID());
        Palo.reset(p);
        sendLocks(p);
        if (s == null) { freeze(p, false); return; }
        schedule(20, () -> {
            if (!isDowned(p.getUUID()) || p.hasDisconnected()) return;
            freeze(p, true);
            pose(p);
            lock(p, s.yaw, true);
        });
    }

    // ---------- tick ----------

    public static void tick(MinecraftServer server) {
        ticks++;
        List<Runnable> due = new ArrayList<>();
        later.removeIf(e -> { if (e.getKey() > ticks) return false; due.add(e.getValue()); return true; });
        due.forEach(Runnable::run);
        Palo.tick(server);

        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.onGround() && p.isAlive() && !isBusy(p.getUUID())) safe.put(p.getUUID(), new Safe(p.serverLevel(), p.position()));
        }

        downed.forEach((id, spot) -> hold(server, id, spot));
        frozen.forEach((id, spot) -> hold(server, id, spot));

        countdown(server);

        for (Duel d : new ArrayList<>(duels)) {
            if (!duels.contains(d)) continue;
            d.age++;
            if (d.endAge >= 0) {
                if (d.push && d.age - d.endStart > d.slideDelay) slide(server, d);
                if (d.age >= d.endAge) resolve(server, d);
                continue;
            }
            if (d.space) {
                if (d.dirty) {
                    ServerPlayer a = player(server, d.attacker), v = player(server, d.victim);
                    if (a != null) Net.to(a, new Net.SpaceBar((float) d.bar));
                    if (v != null) Net.to(v, new Net.SpaceBar((float) (1 - d.bar)));
                    d.dirty = false;
                }
                if (d.bar >= 1 || d.bar <= 0 || d.age >= COUNTDOWN + AnimConfig.SPACE_SECONDS.get() * 20) finishSpace(server, d);
                continue;
            }
            int timeout = COUNTDOWN + d.keys.length() * SkySquidMod.config.slotTicks + 40;
            boolean bothDone = d.last[0] == d.keys.length() - 1 && d.last[1] == d.keys.length() - 1;
            if (bothDone || d.age >= timeout) finish(server, d);
        }
    }

    /** Tiempo de tumbado: corre solo si esta conectado y no esta en duelo. */
    private static void countdown(MinecraftServer server) {
        List<ServerPlayer> risen = new ArrayList<>(), expired = new ArrayList<>();
        downed.forEach((id, spot) -> {
            ServerPlayer p = player(server, id);
            if (p == null || !p.isAlive() || duelOf(id) != null) return;
            if (spot.rising > 0) {
                if (--spot.rising == 0) risen.add(p);
            } else if (spot.left > 0) {
                if (--spot.left == 0) {
                    if (AnimConfig.ON_TIMEOUT.get().equals("revivir")) {
                        // nadie lo remato: misma escena que si hubiera ganado
                        spot.rising = AnimConfig.FREED_TICKS.get();
                        emote(p, AnimConfig.FREED_WINNER.get());
                    } else {
                        expired.add(p);
                    }
                } else if (AnimConfig.SHOW_TIME.get() && spot.left % 20 == 0) {
                    p.displayClientMessage(Component.literal("§cTumbado: " + spot.left / 20 + "s"), true);
                }
            }
        });
        risen.forEach(Game::revive);
        for (ServerPlayer p : expired) {
            downed.remove(p.getUUID());
            release(p);
            eliminate(p, null);
        }
    }

    // ---------- empuje ----------

    /** Misma regla en cliente y servidor: muy cerca y delante de ti. */
    public static boolean inPushReach(Player from, Player to, double range) {
        if (from == to || from.distanceToSqr(to) > range * range) return false;
        Vec3 look = from.getLookAngle(), dir = to.position().subtract(from.position());
        Vec3 flatLook = new Vec3(look.x, 0, look.z).normalize(), flatDir = new Vec3(dir.x, 0, dir.z).normalize();
        return flatLook.dot(flatDir) > 0.3;
    }

    public static void tryPush(ServerPlayer a) {
        if (!SkySquidMod.config.pushEnabled || isBusy(a.getUUID()) || !a.isAlive() || a.isSpectator()) return;
        int wait = pushReady.getOrDefault(a.getUUID(), 0) - ticks;
        if (wait > 0) {
            a.displayClientMessage(Component.literal("§7Empuje en " + (wait / 20 + 1) + "s"), true);
            return;
        }
        double range = AnimConfig.PUSH_RANGE.get();
        ServerPlayer target = null;
        for (ServerPlayer v : a.getServer().getPlayerList().getPlayers()) {
            if (v.level() != a.level() || !v.isAlive() || v.isSpectator() || v.isCreative() || isBusy(v.getUUID())
                    || !inPushReach(a, v, range)) continue;
            if (target == null || a.distanceToSqr(v) < a.distanceToSqr(target)) target = v;
        }
        if (target == null) return;
        if (Palo.holding(a) || Palo.holding(target)) startSpace(a, target);
        else startPush(a, target);
    }

    private static void startPush(ServerPlayer a, ServerPlayer v) {
        placeFacing(a, v, AnimConfig.PUSH_FILE.get());

        Duel d = new Duel();
        d.push = true;
        d.attacker = a.getUUID();
        d.victim = v.getUUID();
        duels.add(d);
        schedule(3, () -> {
            if (!duels.contains(d)) return;
            emote(a, AnimConfig.PUSH_STRUGGLE.get());
            emote(v, AnimConfig.PUSH_STRUGGLE.get());
        });
        begin(d, a, v, AnimConfig.PUSH_ROUNDS.get());
    }

    /** Los coloca frente a frente, casi pegados, y los congela. */
    private static void placeFacing(ServerPlayer a, ServerPlayer v, String file) {
        Vec3 gap = v.position().subtract(a.position());
        Vec3 dir = new Vec3(gap.x, 0, gap.z);
        if (dir.lengthSqr() < 0.01) dir = new Vec3(a.getLookAngle().x, 0, a.getLookAngle().z);
        dir = dir.normalize();
        float yaw = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
        Vec3 middle = a.position().add(v.position()).scale(0.5);
        face(a, new Vec3(middle.x - dir.x * 0.45, a.getY(), middle.z - dir.z * 0.45), yaw, file);
        face(v, new Vec3(middle.x + dir.x * 0.45, v.getY(), middle.z + dir.z * 0.45), yaw + 180f, file);
    }

    private static void face(ServerPlayer p, Vec3 target, float yaw, String file) {
        p.stopRiding();
        Vec3 pos = fits(p, target.subtract(p.position())) ? target : p.position();
        frozen.put(p.getUUID(), new Spot(pos, yaw));
        p.connection.teleport(pos.x, pos.y, pos.z, yaw, 5f);
        freeze(p, true);
        lock(p, yaw, true);
        if (!file.isBlank()) run(p, List.of("morpher {player} set anim " + file));
    }

    private static boolean fits(ServerPlayer p, Vec3 move) {
        return p.level().noCollision(p, p.getBoundingBox().move(move));
    }

    // ---------- duelo de espacios (palo) ----------

    private static void startSpace(ServerPlayer a, ServerPlayer v) {
        placeFacing(a, v, AnimConfig.PALO_FILE.get());
        Duel d = new Duel();
        d.push = true;
        d.space = true;
        d.attacker = a.getUUID();
        d.victim = v.getUUID();
        d.paloA = Palo.holding(a);
        d.paloV = Palo.holding(v);
        d.id = nextId++;
        duels.add(d);
        schedule(3, () -> {
            if (!duels.contains(d)) return;
            emote(a, d.paloA ? AnimConfig.PALO_SPACE_HOLDER.get() : AnimConfig.PALO_SPACE_RIVAL.get());
            emote(v, d.paloV ? AnimConfig.PALO_SPACE_HOLDER.get() : AnimConfig.PALO_SPACE_RIVAL.get());
        });
        int seconds = AnimConfig.SPACE_SECONDS.get();
        // el del palo siempre es el rojo (si los dos lo llevan, el que inicio)
        boolean aRed = d.paloA;
        Net.to(a, new Net.SpaceStart(d.id, COUNTDOWN, seconds, v.getGameProfile().getName(), aRed));
        Net.to(v, new Net.SpaceStart(d.id, COUNTDOWN, seconds, a.getGameProfile().getName(), !aRed));
    }

    public static void spacePress(ServerPlayer p) {
        Duel d = duelOf(p.getUUID());
        if (d == null || !d.space || d.endAge >= 0 || d.age < COUNTDOWN) return;
        int side = p.getUUID().equals(d.attacker) ? 0 : 1;
        if (d.lastPress[side] == ticks) return;      // como maximo una por tick
        d.lastPress[side] = ticks;
        d.bar = Math.max(0, Math.min(1, d.bar + (side == 0 ? 1 : -1) * AnimConfig.SPACE_STEP.get()));
        d.dirty = true;
    }

    private static void finishSpace(MinecraftServer server, Duel d) {
        ServerPlayer a = player(server, d.attacker), v = player(server, d.victim);
        if (a == null || v == null) { cancel(server, d, a == null ? d.attacker : d.victim); return; }
        d.victimWon = d.bar <= 0.5;          // empate o tiempo agotado sin ventaja: gana el defensor
        ServerPlayer win = d.victimWon ? v : a, lose = d.victimWon ? a : v;
        boolean winnerHadPalo = d.victimWon ? d.paloV : d.paloA;
        Net.to(a, new Net.DuelEnd(!d.victimWon, false));
        Net.to(v, new Net.DuelEnd(d.victimWon, false));
        d.endStart = d.age;
        d.steal = !winnerHadPalo;            // gana quien no lo tenia: se lo quita
        if (d.steal) {
            emote(win, AnimConfig.PALO_STEAL_WIN.get());
            emote(lose, AnimConfig.PALO_STEAL_LOSE.get());
            d.slideDelay = AnimConfig.PALO_STEAL_DELAY.get();
        } else {
            emote(win, AnimConfig.PALO_PUSH_WIN.get());
            emote(lose, AnimConfig.PALO_PUSH_LOSE.get());
            d.slideDelay = AnimConfig.PALO_PUSH_DELAY.get();
        }
        d.slideLeft = AnimConfig.PUSH_BLOCKS.get() * AnimConfig.PALO_MULT.get();
        d.endAge = d.age + AnimConfig.PALO_TICKS.get();
    }

    /** Desliza al perdedor medio bloque por tick; se detiene en las paredes. */
    private static void slide(MinecraftServer server, Duel d) {
        if (d.slideLeft <= 0) return;
        ServerPlayer loser = player(server, d.victimWon ? d.attacker : d.victim);
        ServerPlayer winner = player(server, d.victimWon ? d.victim : d.attacker);
        if (loser == null || winner == null) return;
        Spot spot = frozen.get(loser.getUUID());
        if (spot == null) return;
        Vec3 away = spot.pos.subtract(winner.position());
        double step = Math.min(0.5, d.slideLeft);
        Vec3 next = spot.pos.add(new Vec3(away.x, 0, away.z).normalize().scale(step));
        if (!fits(loser, next.subtract(loser.position()))) { d.slideLeft = 0; return; }
        d.slideLeft -= step;
        spot.pos = next;
        loser.connection.teleport(next.x, next.y, next.z, spot.yaw, loser.getXRot());
    }

    private static void endPush(ServerPlayer p, Duel d) {
        frozen.remove(p.getUUID());
        freeze(p, false);
        lock(p, 0, false);
        pushReady.put(p.getUUID(), ticks + AnimConfig.PUSH_COOLDOWN.get() * 20);
        run(p, List.of("morpher {player} stop"));
        if (d.space || !AnimConfig.PUSH_FILE.get().isBlank()) run(p, List.of("morpher {player} set anim " + AnimConfig.RESTORE_FILE.get()));
        Palo.reset(p);
    }

    private static void hurt(ServerPlayer p, float amount) {
        if (amount <= 0 || !p.isAlive() || p.isCreative()) return;
        float health = p.getHealth() - amount;
        if (health > 0) p.setHealth(health);
        else if (SkySquidMod.config.canDown(p.getUUID())) down(p);
        else eliminate(p, null);
    }

    private static void hold(MinecraftServer server, UUID id, Spot s) {
        ServerPlayer p = player(server, id);
        if (p == null || !p.isAlive()) return;
        double dx = p.getX() - s.pos.x, dz = p.getZ() - s.pos.z;
        if (p.getY() < s.pos.y - 0.5) s.pos = new Vec3(s.pos.x, p.getY(), s.pos.z);   // que pueda caer
        else if (dx * dx + dz * dz > 0.04) p.connection.teleport(s.pos.x, s.pos.y, s.pos.z, p.getYRot(), p.getXRot());
    }

    // ---------- utilidades ----------

    private static ServerPlayer player(MinecraftServer server, UUID id) {
        return server.getPlayerList().getPlayer(id);
    }

    private static void schedule(int delay, Runnable r) { later.add(Map.entry(ticks + delay, r)); }

    private static void freeze(ServerPlayer p, boolean on) {
        AttributeInstance i = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (i == null) return;
        i.removeModifier(FREEZE);
        if (on) i.addTransientModifier(new AttributeModifier(FREEZE, "skysquid_freeze", -1.0, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    private static void lock(ServerPlayer p, float yaw, boolean active) {
        Net.toAll(p.getServer(), new Net.PoseLock(p.getId(), yaw, active));
    }

    /** Quien entra tarde también necesita saber quién está bloqueado. */
    private static void sendLocks(ServerPlayer viewer) {
        downed.forEach((id, spot) -> sendLock(viewer, id, spot.yaw));
        frozen.forEach((id, spot) -> sendLock(viewer, id, spot.yaw));
    }

    private static void sendLock(ServerPlayer viewer, UUID id, float yaw) {
        ServerPlayer p = player(viewer.getServer(), id);
        if (p != null) Net.to(viewer, new Net.PoseLock(p.getId(), yaw, true));
    }

    private static void emote(ServerPlayer p, String anim) {
        if (anim.isBlank()) return;
        // comillas solo si el nombre tiene caracteres que el comando no acepta sueltos
        String name = anim.matches("[A-Za-z0-9_.+-]+") ? anim : "\"" + anim + "\"";
        run(p, List.of(AnimConfig.EMOTE_COMMAND.get().replace("{anim}", name)));
    }

    static void run(ServerPlayer p, List<String> commands) {
        MinecraftServer server = p.getServer();
        for (String command : commands) {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                    command.replace("{player}", p.getGameProfile().getName()));
        }
    }
}
