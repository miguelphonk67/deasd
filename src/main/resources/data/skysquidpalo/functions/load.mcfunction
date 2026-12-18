scoreboard objectives add palo dummy
scoreboard objectives add palo_prog dummy
scoreboard objectives add palo_hold dummy
scoreboard objectives add palo_pct dummy
scoreboard objectives add palo_has dummy
scoreboard objectives add palo_id dummy
scoreboard objectives add palo_look dummy
scoreboard players set #100 palo 100
execute unless score #enabled palo matches 0..1 run scoreboard players set #enabled palo 1
