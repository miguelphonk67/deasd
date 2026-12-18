tag @s add palo_held
execute if entity @s[type=minecraft:block_display] run data merge entity @s {view_range:0.0f}
execute if entity @s[type=minecraft:interaction] run data merge entity @s {width:0.0f,height:0.0f}
