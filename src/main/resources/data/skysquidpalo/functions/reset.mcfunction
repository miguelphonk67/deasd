execute unless score @s palo_has matches 1.. run return 0
scoreboard players operation #pid palo = @s palo_has
execute as @e[type=minecraft:block_display,tag=palo] if score @s palo_id = #pid palo run function skysquidpalo:pole_back
execute as @e[type=minecraft:interaction,tag=palo] if score @s palo_id = #pid palo run function skysquidpalo:pole_back
scoreboard players reset @s palo_has
skysquidutils palo evento al_soltar @s
