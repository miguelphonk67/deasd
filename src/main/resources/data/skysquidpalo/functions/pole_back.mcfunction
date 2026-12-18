tag @s remove palo_held
execute if entity @s[type=minecraft:block_display] run data merge entity @s {view_range:1.0f}
execute if entity @s[type=minecraft:interaction] run data merge entity @s {width:0.5f,height:3.0f}
