scoreboard players operation @s palo_has = #pid palo
scoreboard players set @s palo_prog 0
scoreboard players set @s palo_hold 0
scoreboard players reset @s palo_look
scoreboard players reset @s palo_pct
execute as @e[type=minecraft:block_display,tag=palo] if score @s palo_id = #pid palo run function skysquidpalo:pole_hide
execute as @e[type=minecraft:interaction,tag=palo] if score @s palo_id = #pid palo run function skysquidpalo:pole_hide
skysquidutils palo barra @s ocultar
skysquidutils palo evento al_agarrar @s
