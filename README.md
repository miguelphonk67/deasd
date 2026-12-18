# Sky Squid Game Utils (Forge 1.20.1)

## Compilar
- Con Java 17: `./gradlew build` (Windows: `gradlew.bat build`). El jar queda en `build/libs/` (skysquidutils-forge-1.20.1-1.0.0.jar).
- Sin instalar nada: sube la carpeta a un repo de GitHub (incluida `.github`) y descarga el jar en Actions > build > Artifacts.

## Instalar
1. En servidor y en cada jugador: este mod, Morpher (versión Forge 1.20.1) y GeckoLib.
2. Al iniciar, el mod copia `downed.animation.json` a `morpher/animations/` (si no existe).
3. Haz `/morpher reload`.

## Cómo se juega
- Con `downded true`, las muertes tumban al jugador, salvo caída y vacío (cambia con `falldeath`).
  Del vacío vuelve al último suelo que pisó. Para matar usa `eliminate`.
- Un golpe o clic derecho a un tumbado: te subes encima y empieza el duelo.
- Cada tecla aparece en un punto al azar; púlsala cuando el aro blanco toque la franja roja. Un intento por ronda.
- Si nadie remata al tumbado, al acabarse el tiempo se levanta como si hubiera ganado.
- Empuje: con F, muy cerca y mirando a alguien. Mismo duelo; el perdedor sale empujado y pierde vida.
  La tecla se puede cambiar en Controles.
- Gana quien acierte más. Empate: hasta 3 rondas extra; si sigue, gana el tumbado.
- Si gana el tumbado: se levanta con 75% de vida y el atacante pierde 1 corazón.
- Si gana el atacante: remate y eliminación.

## Comandos (op)
    /skysquidutils counter <muertos> <limite>
    /skysquidutils counter add [cantidad]      (suma eliminaciones; 1 si no pones cantidad)
    /skysquidutils counter remove [cantidad]   (resta)
    /skysquidutils counter show | hide        (el HUD viene oculto)
    /skysquidutils counter reset              (deja el contador en 0/0)
    /skysquidutils downded true | false      (tumbar en vez de morir; viene desactivado)
    /skysquidutils downded player <jugadores> true | false   (por jugador)
    /skysquidutils falldeath true | false     (la caída y el vacío matan; viene activado)
    /skysquidutils push true | false          (el empuje viene desactivado)
    /skysquidutils counter position top_left | top_right | bottom_left | bottom_right
    /skysquidutils counter offset <x> <y>
    /skysquidutils counter scale <0.5-6>
    /skysquidutils counter color <RRGGBB>
    /skysquidutils counter background <true|false>
    /skysquidutils counter text <formato>   ({muertos} {limite} {faltan})
    /skysquidutils counter auto <true|false>   (contar solo las muertes, incluidas las del duelo, tiempo agotado y empuje)
    /skysquidutils down | revive | eliminate <jugadores>
    /skysquidutils duel <atacante> <tumbado>
    /skysquidutils reload

## Config
- `config/skysquidutils.toml`: cuánto dura alguien tumbado, qué pasa al acabarse el tiempo y los
  nombres de las animaciones/emotes. Se crea al arrancar y se relee al guardar.
- `config/skysquidutils.json`: rondas, velocidad (slotTicks), vida al liberarse, daño al atacante y contador.

## Animaciones (en downed.animation.json)
specialpose.* / idle / walk ... (tumbado), duel_top, duel_bottom, freed_winner, freed_loser,
finish_attacker, finish_victim.

## El palo
- Item: un stick con CustomModelData (ver `[palo]` en el .toml). Darlo: `/skysquidutils palo give <jugador>`.
  Activar: `/skysquidutils palo true` (viene desactivado).
- En la mano: Resistencia I, Lentitud I, empuje extra al pegar y las animaciones del archivo `finalpalo`
  con specialpose. Sin el palo en la mano se quitan y vuelven las animaciones por defecto.
- Agacharse con el palo = cubrirse de frente. Aguanta 4 golpes y se rompe 8 segundos.
- F con alguien que tenga el palo (o si lo tienes tú): duelo de espacios. Gana quien llene la barra.
  Si gana el del palo, empuja el doble. Si gana el otro, le quita el palo y empuja igual.
- Remate a un tumbado que tiene el palo: si pierde no muere; pierde el palo y sigue tumbado con menos tiempo.
- Emotes nuevos en `finalpalo.animation.json`: palo_space_holder, palo_space_rival, palo_push_win,
  palo_push_lose, palo_steal_win, palo_steal_lose.

## Palo en el mundo + palo de item (versión 1.9)
- El poste del mundo (datapack `skysquidpalo`) se agarra manteniendo click derecho hasta llenar la barra.
  Al llenarla se entrega el item del palo y se ponen el modelo y la layer. Config: `config/palo.toml`.
- Comandos del poste: `/skysquidutils palo summon | reset <j> | quitar <j> | agarrar true|false |
  distancia <n> | segundos <n> | recargar`.
- Las animaciones del palo solo se aplican con el item en la mano (eso lo maneja el mod, no palo.toml).
- Si en un duelo le quitan el palo a alguien, el item, el poste (scoreboard palo_has) y el modelo/layer pasan al ganador.
- `DownedGuard` tumba antes de que un golpe letal se aplique; la guardia del palo se revisa ahí primero.
