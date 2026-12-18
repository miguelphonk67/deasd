package com.skysquid.utils;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * El palo en el mundo: un poste (block_display + interaction) que se agarra manteniendo click derecho
 * hasta llenar una barra. Lo maneja el datapack skysquidpalo; aqui estan sus comandos y config/palo.toml.
 * Al agarrarlo se entrega el item del palo (ver Palo), que es lo que activa animaciones y ventajas.
 */
@Mod.EventBusSubscriber(modid = SkySquidMod.ID)
public final class PaloBridge {
    private static final String DEFAULTS = String.join("\n",
            "# Palo de la final de Sky Squid Game",
            "# En los comandos: %jugador% (o {player} / %player%) = nombre del jugador",
            "#                 %modelo%  = player_slim o player_wide segun la skin del jugador",
            "",
            "# Bloques maximos desde los que se puede agarrar el palo con click derecho (el alcance normal de Minecraft es ~3)",
            "distancia_agarre = 3.0",
            "",
            "# Segundos con click derecho mantenido hasta que se llena la barra",
            "segundos_agarre = 3.0",
            "",
            "# Bloque con el que se dibuja el palo (cualquier bloque de Minecraft)",
            "bloque_palo = \"minecraft:light_gray_concrete\"",
            "",
            "# Nombres del modelo normal del jugador segun su skin (para %modelo%)",
            "modelo_slim = \"player_slim\"",
            "modelo_wide = \"player_wide\"",
            "",
            "# Al empezar a agarrarlo (mientras se llena la barra)",
            "al_empezar = [",
            "  \"morpher %jugador% play palo_grab true forced\"",
            "]",
            "",
            "# Si deja de mirar el palo y se cancela",
            "al_cancelar = [",
            "  \"morpher %jugador% stop\"",
            "]",
            "",
            "# Al completar la barra: se le da el item del palo (lo hace el mod) y el modelo + layer del palo.",
            "# Las animaciones del palo (specialpose) solo se ponen mientras lo lleve en la mano: eso lo maneja el mod.",
            "al_agarrar = [",
            "  \"morpher %jugador% stop\",",
            "  \"morpher %jugador% set extralayer add finalpalo\",",
            "  \"morpher %jugador% set model finalpalomodel\"",
            "]",
            "",
            "# Al quitarle el palo (comandos reset y quitar, o cuando se lo roban)",
            "al_soltar = [",
            "  \"morpher %jugador% set extralayer remove finalpalo\",",
            "  \"morpher %jugador% set model %modelo%\",",
            "  \"morpher %jugador% specialpose false\",",
            "  \"morpher %jugador% set anim default\"",
            "]",
            "");
    private static final String[] EVENTOS = {"al_empezar", "al_cancelar", "al_agarrar", "al_soltar"};
    private static final Pattern STR = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"");
    private static final Map<UUID, Integer> COUNT = new HashMap<>();
    private static final int FRAMES = 68;

    private static Map<String, Object> cfg = new HashMap<>();
    private static long lastModified = -1L;
    private static int ticks;
    private static boolean failed;

    private PaloBridge() {}

    @SubscribeEvent
    public static void onStarted(ServerStartedEvent event) {
        try {
            MinecraftServer server = event.getServer();
            exec(server, "function skysquidpalo:load");
            reload(server);
        } catch (Throwable t) {
            fail(t);
        }
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (failed || event.phase != TickEvent.Phase.END) return;
        try {
            MinecraftServer server = event.getServer();
            exec(server, "function skysquidpalo:tick");
            if (++ticks % 100 == 0 && configChanged()) reload(server);
        } catch (Throwable t) {
            fail(t);
        }
    }

    private static void fail(Throwable t) {
        if (!failed) {
            failed = true;
            SkySquidMod.LOG.error("PaloBridge fallo y se desactiva", t);
        }
    }

    // ---------- comandos: /skysquidutils palo ... ----------

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onCommands(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> evento = Commands.literal("evento");
        for (String name : EVENTOS) {
            evento.then(Commands.literal(name).then(Commands.argument("jugador", EntityArgument.player())
                    .executes(x -> runEvent(x, name))));
        }
        LiteralArgumentBuilder<CommandSourceStack> palo = Commands.literal("palo").requires(s -> s.hasPermission(2))
                .then(Commands.literal("summon").executes(PaloBridge::summon))
                .then(Commands.literal("reset").then(Commands.argument("jugadores", EntityArgument.players())
                        .executes(x -> release(x, "reset"))))
                .then(Commands.literal("quitar").then(Commands.argument("jugadores", EntityArgument.players())
                        .executes(x -> release(x, "quitar"))))
                .then(Commands.literal("distancia").then(Commands.argument("bloques", DoubleArgumentType.doubleArg(0.5, 32.0))
                        .executes(x -> setNumber(x, "distancia_agarre", DoubleArgumentType.getDouble(x, "bloques")))))
                .then(Commands.literal("segundos").then(Commands.argument("segundos", DoubleArgumentType.doubleArg(0.1, 60.0))
                        .executes(x -> setNumber(x, "segundos_agarre", DoubleArgumentType.getDouble(x, "segundos")))))
                .then(Commands.literal("agarrar").then(Commands.argument("activado", BoolArgumentType.bool())
                        .executes(x -> {
                            boolean on = BoolArgumentType.getBool(x, "activado");
                            exec(x.getSource().getServer(), "scoreboard players set #enabled palo " + (on ? 1 : 0));
                            return 1;
                        })))
                .then(Commands.literal("toque").then(Commands.argument("jugador", EntityArgument.player())
                        .executes(PaloBridge::touch)))
                .then(Commands.literal("recargar").executes(x -> {
                    reload(x.getSource().getServer());
                    return 1;
                }))
                .then(evento)
                .then(Commands.literal("barra").then(Commands.argument("jugador", EntityArgument.player())
                        .then(Commands.literal("mostrar").executes(x -> bar(x, true)))
                        .then(Commands.literal("ocultar").executes(x -> bar(x, false)))));
        event.getDispatcher().register(Commands.literal(SkySquidMod.ID).then(palo));
    }

    private static int runEvent(CommandContext<CommandSourceStack> ctx, String event) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(ctx, "jugador");
        MinecraftServer server = player.getServer();
        ensureLoaded();
        List<String> commands = list(event);
        for (String command : commands) exec(server, fill(command, player));
        // el poste y el item van juntos
        if (event.equals("al_agarrar")) {
            Palo.give(player, Palo.make());
            Palo.markDirty(player);
        } else if (event.equals("al_soltar")) {
            Palo.take(player);
            Palo.markDirty(player);
        }
        return commands.size();
    }

    /** Se lo quitan (duelo de espacios o remate): pasa el item, el poste y los comandos de modelo/layer. */
    public static void transfer(ServerPlayer from, ServerPlayer to) {
        ItemStack stack = Palo.take(from);
        if (stack.isEmpty()) return;
        Palo.give(to, stack);
        MinecraftServer server = from.getServer();
        String a = from.getGameProfile().getName(), b = to.getGameProfile().getName();
        exec(server, "scoreboard players operation " + b + " palo_has = " + a + " palo_has");
        exec(server, "scoreboard players reset " + a + " palo_has");
        ensureLoaded();
        for (String command : list("al_soltar")) exec(server, fill(command, from));
        for (String command : list("al_agarrar")) exec(server, fill(command, to));
        Palo.markDirty(from);
        Palo.markDirty(to);
    }

    private static int summon(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource().withSuppressedOutput();
        MinecraftServer server = source.getServer();
        ensureLoaded();
        String block = str("bloque_palo", "minecraft:light_gray_concrete");
        execAs(server, source, "summon minecraft:block_display ~ ~ ~ {Tags:[\"palo\",\"palo_vis\"],view_range:1.0f,block_state:{Name:\""
                + block + "\"},transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],scale:[0.125f,2.9375f,0.125f],translation:[-0.0625f,0f,-0.0625f]}}");
        execAs(server, source, "summon minecraft:interaction ~ ~ ~ {Tags:[\"palo\",\"palo_box\"],width:0.5f,height:3.0f,response:1b}");
        execAs(server, source, "scoreboard players add #next palo 1");
        for (String type : new String[]{"block_display", "interaction"}) {
            String sel = "@e[type=minecraft:" + type + ",tag=palo,tag=!palo_ready,limit=1,sort=nearest]";
            execAs(server, source, "scoreboard players operation " + sel + " palo_id = #next palo");
            execAs(server, source, "tag " + sel + " add palo_ready");
        }
        return 1;
    }

    private static int touch(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(ctx, "jugador");
        ensureLoaded();
        String reach = String.format(Locale.ROOT, "%.2f", num("distancia_agarre", 3.0));
        exec(player.getServer(), "execute as " + player.getGameProfile().getName()
                + " at @s if entity @e[type=minecraft:interaction,tag=palo_clicked,distance=.." + reach
                + "] run function skysquidpalo:press");
        return 1;
    }

    private static int release(CommandContext<CommandSourceStack> ctx, String function) throws CommandSyntaxException {
        Collection<ServerPlayer> players = EntityArgument.getPlayers(ctx, "jugadores");
        for (ServerPlayer p : players) {
            exec(p.getServer(), "execute as " + p.getGameProfile().getName() + " run function skysquidpalo:" + function);
        }
        return players.size();
    }

    private static int setNumber(CommandContext<CommandSourceStack> ctx, String key, double value) {
        try {
            Path path = file();
            ensureLoaded();
            String text = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
            String line = key + " = " + value;
            Matcher m = Pattern.compile("^" + key + "\\s*=.*$", Pattern.MULTILINE).matcher(text);
            text = m.find() ? m.replaceFirst(Matcher.quoteReplacement(line)) : text + "\n" + line + "\n";
            Files.write(path, text.getBytes(StandardCharsets.UTF_8));
            reload(ctx.getSource().getServer());
            return 1;
        } catch (Throwable t) {
            return 0;
        }
    }

    /** Barra de agarre en la action bar, dibujada con la fuente skysquidpalo:bar. */
    private static int bar(CommandContext<CommandSourceStack> ctx, boolean show) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(ctx, "jugador");
        MinecraftServer server = player.getServer();
        String name = player.getGameProfile().getName();
        UUID id = player.getUUID();
        if (show) {
            ensureLoaded();
            int need = Math.max(1, (int) Math.round(num("segundos_agarre", 3.0) * 20.0));
            int count = COUNT.merge(id, 1, Integer::sum);
            int frame = Math.min(FRAMES, (int) (FRAMES * (double) count / need));
            int before = (int) (FRAMES * (double) (count - 1) / need);
            if (count == 1 || frame != before || count % 20 == 0) {
                exec(server, "title " + name + " actionbar {\"text\":\"\\u" + String.format("%04x", 0xE000 + frame)
                        + "\",\"font\":\"skysquidpalo:bar\"}");
            }
        } else if (COUNT.remove(id) != null) {
            exec(server, "title " + name + " actionbar {\"text\":\"\"}");
        }
        return 1;
    }

    // ---------- ejecutar comandos ----------

    private static void exec(MinecraftServer server, String command) {
        try {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
        } catch (Throwable ignored) {
        }
    }

    private static void execAs(MinecraftServer server, CommandSourceStack source, String command) {
        try {
            server.getCommands().performPrefixedCommand(source, command);
        } catch (Throwable ignored) {
        }
    }

    private static String fill(String command, ServerPlayer player) {
        String name = player.getGameProfile().getName();
        return command.replace("%jugador%", name).replace("%player%", name).replace("{player}", name)
                .replace("%modelo%", modelFor(player)).trim();
    }

    private static String modelFor(ServerPlayer player) {
        boolean slim;
        try {
            slim = detectSlim(player.getGameProfile());
        } catch (Throwable t) {
            slim = (player.getUUID().hashCode() & 1) == 1;
        }
        return slim ? str("modelo_slim", "player_slim") : str("modelo_wide", "player_wide");
    }

    /** Lee la skin del perfil (por reflexion, para no depender de la version de authlib). */
    private static boolean detectSlim(GameProfile profile) throws Exception {
        Object properties = GameProfile.class.getMethod("getProperties").invoke(profile);
        Collection<?> textures = (Collection<?>) properties.getClass().getMethod("get", Object.class).invoke(properties, "textures");
        Iterator<?> it = textures.iterator();
        if (!it.hasNext()) throw new IllegalStateException("sin skin");
        Object property = it.next();
        String value;
        try {
            Method m = property.getClass().getMethod("getValue");
            value = (String) m.invoke(property);
        } catch (NoSuchMethodException e) {
            value = (String) property.getClass().getMethod("value").invoke(property);
        }
        String json = new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
        return Pattern.compile("\"model\"\\s*:\\s*\"slim\"").matcher(json).find();
    }

    // ---------- config/palo.toml ----------

    private static Path file() { return FMLPaths.CONFIGDIR.get().resolve("palo.toml"); }

    private static void ensureLoaded() {
        if (cfg.isEmpty() || configChanged()) {
            try {
                load();
            } catch (Throwable t) {
                fail(t);
            }
        }
    }

    private static boolean configChanged() {
        try {
            return Files.exists(file()) ? Files.getLastModifiedTime(file()).toMillis() != lastModified : lastModified != -2L;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void load() throws Exception {
        Path path = file();
        if (!Files.exists(path)) {
            Files.createDirectories(path.getParent());
            Files.write(path, DEFAULTS.getBytes(StandardCharsets.UTF_8));
        }
        lastModified = Files.getLastModifiedTime(path).toMillis();
        cfg = parse(new String(Files.readAllBytes(path), StandardCharsets.UTF_8));
    }

    private static void reload(MinecraftServer server) {
        try {
            load();
            double reach = num("distancia_agarre", 3.0), seconds = num("segundos_agarre", 3.0);
            exec(server, "scoreboard players set #maxsteps palo " + Math.max(1, (int) Math.round(reach * 4.0)));
            exec(server, "scoreboard players set #need palo " + Math.max(1, (int) Math.round(seconds * 20.0)));
        } catch (Throwable t) {
            fail(t);
        }
    }

    private static double num(String key, double fallback) {
        return cfg.get(key) instanceof Double d ? d : fallback;
    }

    private static String str(String key, String fallback) {
        return cfg.get(key) instanceof String s && !s.isEmpty() ? s : fallback;
    }

    @SuppressWarnings("unchecked")
    private static List<String> list(String key) {
        return cfg.get(key) instanceof List<?> l ? (List<String>) l : new ArrayList<>();
    }

    private static String stripComment(String line) {
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\\' && quoted) { i++; continue; }
            if (c == '"') { quoted = !quoted; continue; }
            if (c == '#' && !quoted) return line.substring(0, i);
        }
        return line;
    }

    private static List<String> strings(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = STR.matcher(text);
        while (m.find()) out.add(m.group(1).replace("\\\"", "\"").replace("\\\\", "\\"));
        return out;
    }

    private static Map<String, Object> parse(String text) {
        Map<String, Object> map = new HashMap<>();
        String[] lines = text.split("\r?\n");
        for (int i = 0; i < lines.length; i++) {
            String line = stripComment(lines[i]).trim();
            int eq = line.indexOf('=');
            if (line.isEmpty() || eq < 0) continue;
            String key = line.substring(0, eq).trim(), value = line.substring(eq + 1).trim();
            if (value.startsWith("[")) {
                StringBuilder sb = new StringBuilder(value);
                while (!sb.toString().trim().endsWith("]") && i + 1 < lines.length) sb.append('\n').append(stripComment(lines[++i]));
                map.put(key, strings(sb.toString()));
            } else if (value.startsWith("\"")) {
                List<String> found = strings(value);
                map.put(key, found.isEmpty() ? "" : found.get(0));
            } else {
                try {
                    map.put(key, Double.parseDouble(value));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return map;
    }
}
