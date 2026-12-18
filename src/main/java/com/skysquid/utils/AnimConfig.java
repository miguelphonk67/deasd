package com.skysquid.utils;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

/** config/skysquidutils.toml. Forge lo crea solo y relee los cambios al guardar. */
public final class AnimConfig {
    public static final ForgeConfigSpec.IntValue PALO_MODEL, PALO_RES, PALO_SLOW, PALO_KB, PALO_SHIELD_HITS,
            PALO_SHIELD_COOLDOWN, PALO_SHIELD_RECOVER, PALO_SHIELD_ANGLE, SPACE_SECONDS, PALO_TICKS,
            PALO_PUSH_DELAY, PALO_STEAL_DELAY;
    public static final ForgeConfigSpec.DoubleValue SPACE_STEP, PALO_MULT, PALO_LOSS_TIME;
    public static final ForgeConfigSpec.BooleanValue PALO_SHIELD;
    public static final ForgeConfigSpec.ConfigValue<String> PALO_ITEM, PALO_FILE, PALO_SPACE_HOLDER, PALO_SPACE_RIVAL,
            PALO_PUSH_WIN, PALO_PUSH_LOSE, PALO_STEAL_WIN, PALO_STEAL_LOSE;
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.IntValue SECONDS, HIT_DELAY, FREED_TICKS, FINISH_TICKS,
            WINDOW, PUSH_ROUNDS, PUSH_COOLDOWN, PUSH_TICKS, PUSH_DELAY;
    public static final ForgeConfigSpec.DoubleValue PUSH_RANGE, PUSH_BLOCKS, PUSH_DAMAGE;
    public static final ForgeConfigSpec.ConfigValue<String> PUSH_FILE, PUSH_STRUGGLE, PUSH_WIN, PUSH_LOSE;
    public static final ForgeConfigSpec.BooleanValue SPECIAL_POSE, SHOW_TIME;
    public static final ForgeConfigSpec.ConfigValue<String> ON_TIMEOUT, FILE, RESTORE_FILE, EMOTE_COMMAND,
            DOWNED, DUEL_TOP, DUEL_BOTTOM, FREED_WINNER, FREED_LOSER, FINISH_ATTACKER, FINISH_VICTIM;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        b.push("tumbado");
        SECONDS = b.comment("Cuantos segundos dura alguien tumbado. 0 = sin limite. Se pausa durante el duelo.")
                .defineInRange("segundos", 60, 0, 3600);
        ON_TIMEOUT = b.comment("Que pasa al acabarse el tiempo: \"eliminar\" o \"revivir\"")
                .defineInList("al_terminar", "revivir", List.of("eliminar", "revivir"));
        SHOW_TIME = b.comment("Mostrarle al tumbado los segundos que le quedan")
                .define("mostrar_tiempo", true);
        HIT_DELAY = b.comment("Ticks tras caer en los que un golpe todavia no inicia el duelo (20 = 1 segundo)")
                .defineInRange("espera_golpe_ticks", 20, 0, 200);
        SPECIAL_POSE = b.comment("Ejecutar tambien /morpher <jugador> specialpose true")
                .define("specialpose", true);
        b.pop();

        b.comment("Nombres de las animaciones. Dejar \"\" para no reproducir ninguna.").push("animaciones");
        FILE = b.comment("Archivo en morpher/animations (sin .animation.json)").define("archivo", "downed");
        RESTORE_FILE = b.comment("Archivo al que vuelve el jugador al levantarse. \"empty\" = por defecto")
                .define("archivo_al_levantarse", "empty");
        DOWNED = b.comment("Emote en bucle mientras esta tumbado").define("tumbado", "downed");
        DUEL_TOP = b.comment("Duelo: el de arriba (bucle)").define("duelo_arriba", "duel_top");
        DUEL_BOTTOM = b.comment("Duelo: el de abajo (bucle)").define("duelo_abajo", "duel_bottom");
        FREED_WINNER = b.comment("Se libera: el que estaba abajo").define("liberado", "freed_winner");
        FREED_LOSER = b.comment("Se libera: el que estaba arriba").define("empujado", "freed_loser");
        FINISH_ATTACKER = b.comment("Remate: el atacante").define("remate_atacante", "finish_attacker");
        FINISH_VICTIM = b.comment("Remate: la victima").define("remate_victima", "finish_victim");
        EMOTE_COMMAND = b.comment("Comando para reproducir un emote. {player} y {anim} se reemplazan")
                .define("comando_emote", "morpher {player} play {anim} true forced");
        FREED_TICKS = b.comment("Duracion de la escena de liberacion, en ticks")
                .defineInRange("duracion_liberacion", 32, 1, 600);
        FINISH_TICKS = b.comment("Duracion de la escena de remate, en ticks")
                .defineInRange("duracion_remate", 40, 1, 600);
        b.pop();

        b.push("duelo");
        WINDOW = b.comment("Margen para acertar, en milisegundos. Menos = mas dificil")
                .defineInRange("ventana_ms", 180, 60, 600);
        b.pop();

        b.comment("Empuje (tecla F). Se activa con /skysquidutils push true. Si cambias la distancia usa /skysquidutils reload").push("empuje");
        PUSH_RANGE = b.comment("Que tan cerca hay que estar, en bloques").defineInRange("distancia", 0.8, 0.5, 4.0);
        PUSH_BLOCKS = b.comment("Bloques que sale empujado el perdedor").defineInRange("bloques", 4.0, 0.0, 8.0);
        PUSH_DAMAGE = b.comment("Vida que pierde (2 = 1 corazon)").defineInRange("dano", 4.0, 0.0, 20.0);
        PUSH_ROUNDS = b.defineInRange("rondas", 5, 1, 20);
        PUSH_COOLDOWN = b.comment("Segundos antes de poder empujar otra vez").defineInRange("espera_segundos", 10, 0, 600);
        PUSH_TICKS = b.comment("Duracion de los emotes finales, en ticks").defineInRange("duracion_final", 40, 1, 600);
        PUSH_DELAY = b.comment("Ticks desde que empieza el emote final hasta el empujon").defineInRange("retraso_empujon", 8, 0, 600);
        PUSH_FILE = b.comment("Archivo de animaciones donde estan estos emotes. \"\" = no cambiar el del jugador")
                .define("archivo", "");
        PUSH_STRUGGLE = b.define("emote_forcejeo", "emote.zumo_priori");
        PUSH_WIN = b.define("emote_ganador", "emote.zumo_final_win");
        PUSH_LOSE = b.define("emote_perdedor", "emote.zumo_final_lose");
        b.pop();

        b.comment("El palo. Se activa con /skysquidutils palo true y se da con /skysquidutils palo give <jugador>").push("palo");
        PALO_ITEM = b.comment("Item del palo").define("item", "minecraft:stick");
        PALO_MODEL = b.comment("CustomModelData del palo (0 = cualquier item de ese tipo)").defineInRange("custom_model_data", 1, 0, 100000000);
        PALO_FILE = b.comment("Archivo de animaciones del palo (sin .animation.json)").define("archivo", "finalpalo");
        PALO_RES = b.comment("Resistencia al llevarlo en la mano: 0 = nivel I, 1 = nivel II... -1 = nada")
                .defineInRange("resistencia", 0, -1, 10);
        PALO_SLOW = b.comment("Lentitud al llevarlo (el pequeno nerf): 0 = nivel I. -1 = nada")
                .defineInRange("lentitud", 0, -1, 10);
        PALO_KB = b.comment("Empuje (knockback) extra al pegar con el palo. 0 = nada").defineInRange("empuje", 1, 0, 5);
        PALO_SHIELD = b.comment("Agacharse con el palo = cubrirse como con un escudo").define("escudo", true);
        PALO_SHIELD_HITS = b.comment("Golpes que aguanta antes de romperse").defineInRange("escudo_golpes", 4, 1, 50);
        PALO_SHIELD_COOLDOWN = b.comment("Segundos sin poder cubrirse al romperse").defineInRange("escudo_espera_segundos", 8, 1, 300);
        PALO_SHIELD_RECOVER = b.comment("Segundos sin recibir golpes para que se reinicie la cuenta").defineInRange("escudo_reinicio_segundos", 10, 1, 300);
        PALO_SHIELD_ANGLE = b.comment("Cono que cubre, en grados (180 = todo el frente)").defineInRange("escudo_angulo", 120, 30, 360);
        SPACE_SECONDS = b.comment("Duracion maxima del duelo de espacios").defineInRange("espacio_segundos", 12, 3, 120);
        SPACE_STEP = b.comment("Cuanto mueve la barra cada pulsacion (0.04 = 25 de diferencia para ganar)")
                .defineInRange("espacio_paso", 0.04, 0.005, 0.5);
        PALO_MULT = b.comment("Multiplicador del empuje cuando se gana un duelo de espacios").defineInRange("multiplicador_empuje", 2.0, 1.0, 4.0);
        PALO_TICKS = b.comment("Duracion de los emotes finales, en ticks").defineInRange("duracion_final", 40, 1, 600);
        PALO_PUSH_DELAY = b.comment("Ticks hasta el empujon cuando gana el del palo").defineInRange("retraso_empujon", 14, 0, 600);
        PALO_STEAL_DELAY = b.comment("Ticks hasta el empujon cuando le quitan el palo").defineInRange("retraso_robo", 19, 0, 600);
        PALO_LOSS_TIME = b.comment("Si el tumbado con palo pierde: sigue tumbado sin palo con esta fraccion del tiempo de tumbado")
                .defineInRange("tiempo_al_perder_palo", 0.5, 0.05, 1.0);
        PALO_SPACE_HOLDER = b.define("emote_espacio_palo", "palo_space_holder");
        PALO_SPACE_RIVAL = b.define("emote_espacio_rival", "palo_space_rival");
        PALO_PUSH_WIN = b.define("emote_gana_palo", "palo_push_win");
        PALO_PUSH_LOSE = b.define("emote_pierde_contra_palo", "palo_push_lose");
        PALO_STEAL_WIN = b.define("emote_robo_gana", "palo_steal_win");
        PALO_STEAL_LOSE = b.define("emote_robo_pierde", "palo_steal_lose");
        b.pop();

        SPEC = b.build();
    }

    private AnimConfig() {}
}
