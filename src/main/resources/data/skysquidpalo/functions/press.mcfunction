execute if score @s palo_has matches 1.. run return 0
execute if score @s palo_look matches 0.. unless score @s palo_look = #pid palo run function skysquidpalo:miss
execute unless score @s palo_look matches 0.. run skysquidutils palo evento al_empezar @s
scoreboard players operation @s palo_look = #pid palo
scoreboard players set @s palo_hold 8
