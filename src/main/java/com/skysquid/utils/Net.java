package com.skysquid.utils;

import com.skysquid.utils.client.SkySquidClient;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.BiConsumer;
import java.util.function.Function;

public final class Net {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(SkySquidMod.ID, "main"), () -> "4", "4"::equals, "4"::equals);
    private static int index;

    public record Hud(boolean visible, int dead, int limit, String corner, int x, int y, float scale,
                      String format, int color, boolean background, float pushRange) {
        static void write(Hud v, FriendlyByteBuf b) {
            b.writeBoolean(v.visible); b.writeInt(v.dead); b.writeInt(v.limit); b.writeUtf(v.corner);
            b.writeInt(v.x); b.writeInt(v.y); b.writeFloat(v.scale); b.writeUtf(v.format);
            b.writeInt(v.color); b.writeBoolean(v.background); b.writeFloat(v.pushRange);
        }
        static Hud read(FriendlyByteBuf b) {
            return new Hud(b.readBoolean(), b.readInt(), b.readInt(), b.readUtf(), b.readInt(), b.readInt(),
                    b.readFloat(), b.readUtf(), b.readInt(), b.readBoolean(), b.readFloat());
        }
    }

    public record DuelStart(int duel, String keys, int countdownTicks, int slotTicks, int windowMs, String rival) {}
    public record PushRequest() {}
    public record SpaceStart(int duel, int countdownTicks, int seconds, String rival, boolean mineRed) {}
    public record SpaceBar(float mine) {}
    public record SpacePress() {}
    public record Score(int mine, int rival) {}
    public record DuelEnd(boolean won, boolean silent) {}
    /** Fija hacia dónde mira el cuerpo y bloquea los controles del jugador afectado. */
    public record PoseLock(int entity, float yaw, boolean active) {}
    public record Press(int duel, int round, boolean hit) {}

    public static void register() {
        registerPush();
        client(Hud.class, Hud::write, Hud::read);
        client(DuelStart.class, (v, b) -> {
            b.writeInt(v.duel()); b.writeUtf(v.keys()); b.writeInt(v.countdownTicks()); b.writeInt(v.slotTicks()); b.writeInt(v.windowMs()); b.writeUtf(v.rival());
        }, b -> new DuelStart(b.readInt(), b.readUtf(), b.readInt(), b.readInt(), b.readInt(), b.readUtf()));
        client(SpaceStart.class, (v, b) -> { b.writeInt(v.duel()); b.writeInt(v.countdownTicks()); b.writeInt(v.seconds()); b.writeUtf(v.rival()); b.writeBoolean(v.mineRed()); },
                b -> new SpaceStart(b.readInt(), b.readInt(), b.readInt(), b.readUtf(), b.readBoolean()));
        client(SpaceBar.class, (v, b) -> b.writeFloat(v.mine()), b -> new SpaceBar(b.readFloat()));
        client(Score.class, (v, b) -> { b.writeInt(v.mine()); b.writeInt(v.rival()); }, b -> new Score(b.readInt(), b.readInt()));
        client(DuelEnd.class, (v, b) -> { b.writeBoolean(v.won()); b.writeBoolean(v.silent()); },
                b -> new DuelEnd(b.readBoolean(), b.readBoolean()));
        client(PoseLock.class, (v, b) -> { b.writeInt(v.entity()); b.writeFloat(v.yaw()); b.writeBoolean(v.active()); },
                b -> new PoseLock(b.readInt(), b.readFloat(), b.readBoolean()));
        CHANNEL.registerMessage(index++, Press.class,
                (v, b) -> { b.writeInt(v.duel()); b.writeInt(v.round()); b.writeBoolean(v.hit()); },
                b -> new Press(b.readInt(), b.readInt(), b.readBoolean()),
                (msg, ctx) -> {
                    ctx.get().enqueueWork(() -> {
                        ServerPlayer sender = ctx.get().getSender();
                        if (sender != null) Game.press(sender, msg);
                    });
                    ctx.get().setPacketHandled(true);
                });
    }

    private static void registerPush() {
        CHANNEL.registerMessage(index++, SpacePress.class, (v, b) -> {}, b -> new SpacePress(), (msg, ctx) -> {
            ctx.get().enqueueWork(() -> {
                ServerPlayer sender = ctx.get().getSender();
                if (sender != null) Game.spacePress(sender);
            });
            ctx.get().setPacketHandled(true);
        });
        CHANNEL.registerMessage(index++, PushRequest.class, (v, b) -> {}, b -> new PushRequest(), (msg, ctx) -> {
            ctx.get().enqueueWork(() -> {
                ServerPlayer sender = ctx.get().getSender();
                if (sender != null) Game.tryPush(sender);
            });
            ctx.get().setPacketHandled(true);
        });
    }

    private static <T> void client(Class<T> type, BiConsumer<T, FriendlyByteBuf> write, Function<FriendlyByteBuf, T> read) {
        CHANNEL.registerMessage(index++, type, write, read, (msg, ctx) -> {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> SkySquidClient.handle(msg)));
            ctx.get().setPacketHandled(true);
        });
    }

    public static void to(ServerPlayer player, Object message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    public static void toAll(MinecraftServer server, Object message) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) to(p, message);
    }

    public static void toServer(Object message) {
        CHANNEL.sendToServer(message);
    }
}
