scoreboard players remove @s palo_hold 1
scoreboard players add @s palo_prog 1
scoreboard players operation #pid palo = @s palo_look
execute if score @s palo_prog < #need palo run skysquidutils palo barra @s mostrar
execute if score @s palo_prog >= #need palo run function skysquidpalo:grab
