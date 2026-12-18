scoreboard players operation #pid palo = @s palo_id
tag @s add palo_clicked
execute on target run skysquidutils palo toque @s
tag @s remove palo_clicked
data remove entity @s interaction
