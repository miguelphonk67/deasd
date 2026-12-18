execute unless score #enabled palo matches 1 as @a[scores={palo_prog=1..}] run function skysquidpalo:miss
execute unless score #enabled palo matches 1 run return 0
execute as @e[type=minecraft:interaction,tag=palo_box,tag=!palo_held] if data entity @s interaction run function skysquidpalo:click
execute as @a[scores={palo_hold=1..}] run function skysquidpalo:charge
execute as @a[scores={palo_prog=1..,palo_hold=..0}] run function skysquidpalo:miss
