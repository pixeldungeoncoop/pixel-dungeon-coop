# Pixel Dungeon COOP – Balancing

All balance values in one place. The source of truth is the table `coop/BalanceParam.java`
(`core/src/main/java/com/shatteredpixel/shatteredpixeldungeon/`); whoever changes a value there updates this
file. The rules behind the values are in `docs/coop-design.md` (3.8, E52, E55, E56, E81).

- **Setting:** button "Difficulty" on the host's hero selection (player 2 sees the choice). Two choices:
  **Easy** (the game can be saved and the last save loaded after game over) and **Normal** (no saving; the
  running game is still kept so it can be continued). Both use the Medium values, which are not shown to
  players; the Easy and Hard columns are only used by tools and old saves.
- **Medium** equals the values before the presets were introduced, except the crab's meat chance (17 % instead
  of 16.7 %).
- **Old saves:** easy games from before this rule keep the Easy values and can still be saved; missing values are "Medium"; saves without any sliders load with strength 200 %.
- **Ranges:** if a "maximum" is below its "minimum", the minimum applies.
- **Dependency:** every involved hero gets the full EXP of a kill, so `CoopBalance.scaleExp` divides the EXP per
  enemy by the number factor (E56).
- **Debug interface:** `balance [PART_OF_NAME]` shows the values of the running game.

## Evaluating games

`coop/BalanceLog.java` records everything balance related on the device that runs the game logic, so **in co-op
on the host**: file `balance_log.txt` in the game's data folder, at most 30,000 lines. It is appended to the debug
log as `--- balance, this session ---` and `--- balance, session before ---`. Every line starts with the time,
game time `t`, depth `d` (`b` for side branches) and the kind, followed by `key=value` pairs.

| Kind | Content |
|---|---|
| `config` | on start and load: difficulty (`easy`, `medium`, `hard`, `own`; the values; `medium` for all new games), `saving` (`true` is "Easy"), seed, game version, all values |
| `floor_start` | floor, number of enemies, gold, upgrades used, per hero class, level, HP, strength, weapon, armor |
| `floor_content` | enemies by type and max HP, items lying on the floor (also in shops) |
| `inventory` | per hero everything carried and worn with quantity and level, gold, energy (on every floor start and at game over) |
| `use` | every item action of a hero: item, action (drink, eat, read, zap, throw, equip …), quantity, HP |
| `talent` | every talent point spent: talent, points |
| `floor_end` | summary of the floor: turns, seconds, per hero damage dealt and taken, absorbed by shields, healed, attacks, hits, dodges, kills, times down, revivals, lowest HP in %; damage taken per source |
| `summary` | the same for the current floor, when the log is shared |
| `damage` | every damage: source, causing hero, target, damage, absorbed by shield, HP after |
| `heal` | every heal, also regeneration (`cause=Regeneration`, missing from the game log): target, amount actually healed, buff, HP after |
| `hit`, `miss` | every attack: attacker, defender |
| `kill` | enemy, cause, hero, max HP, EXP |
| `down`, `revive`, `level_up`, `game_over` | hero events |

Healing raises HP in over 40 places, so `BalanceLog.watchHealing` compares the HP of all characters after every
action and logs the actual increase. Example: a hero's hit rate is `grep " hit attacker=h0"` against
`grep " miss attacker=h0"`; how dangerous an enemy is shows in `damage_by=` of the `floor_end` lines.

## Deliberately not in the menu

| Place | Value | Why not |
|---|---|---|
| `levels/TideLevel.java`, `POOL`, `RING_1`–`RING_3`, `WALL`, `GALLERY`, `SIZE`, `ROOM` | layout of the cistern | blueprints: wrong combinations break the map |
| `levels/TideLevel.java`, `FIRST_FLOOD` | 12 turns | time to the first flood after arriving, part of `TIDE_EBB` |
| `levels/RegularLevel.java`, `mobLimit` | `3 + depth % 5 + random(0–2)` | formula of the original, scaled by `MOB_COUNT` |
| `levels/RegularLevel.java`, `createItems` | 3/4/5 (60/30/10 %) | formula of the original, scaled by `ITEM_MULT` |

## All values

The groups from "Tide cistern" on belong to the experimental test level (`docs/coop-design.md` 10); its values
are first estimates and untested.

### Enemies

| Parameter | Meaning | Range (step) | Easy | Medium | Hard |
|---|---|---|---|---|---|
| `MOB_STRENGTH` | Strength (health) | 50–300 % (25) | 75 | 100 | 150 |
| `MOB_COUNT` | Number | 50–300 % (25) | 75 | 100 | 125 |

### Items

| Parameter | Meaning | Range (step) | Easy | Medium | Hard |
|---|---|---|---|---|---|
| `UPGRADE_MULT` | Upgrades, strength | 1–4× (1) | 3 | 2 | 2 |
| `ITEM_MULT` | Items per floor | 1–4× (1) | 3 | 2 | 2 |
| `FOOD_MULT` | Food | 1–4× (1) | 3 | 2 | 2 |

### Downed and revive

| Parameter | Meaning | Range (step) | Easy | Medium | Hard |
|---|---|---|---|---|---|
| `REVIVE_TURNS` | Turns to revive | 1–8 (1) | 1 | 1 | 1 |
| `REVIVE_COOLDOWN` | Turns until a revived hero can be revived again | 0–100 (5) | 25 | 25 | 25 |
| `INVOLUNTARY_REVIVE_HP` | Health, forced floor change | 5–50 % (5) | 20 | 10 | 5 |
| `EXHAUSTED_DURATION` | Exhausted (only after a forced floor change), turns | 10–150 (10) | 30 | 50 | 80 |
| `EXHAUSTED_DAMAGE` | Exhausted, damage | 30–100 % (5) | 90 | 75 | 60 |
| `EXHAUSTED_ACCURACY` | Exhausted, accuracy | 30–100 % (5) | 90 | 80 | 65 |

### Moving together

| Parameter | Meaning | Range (step) | Easy | Medium | Hard |
|---|---|---|---|---|---|
| `STAIRS_DISTANCE` | Stairs, max distance | 1–6 (1) | 3 | 2 | 1 |
| `PARTNER_DETOUR` | Detour when planning | 0–8 (1) | 2 | 2 | 2 |
| `PARTNER_DETOUR_NEAR` | Detour in front of partner | 0–16 (2) | 8 | 8 | 8 |
| `PARTNER_WAITS` | Turns waiting | 0–5 (1) | 2 | 2 | 2 |
| `GIVE_TIME` | Turns to hand over | 1–5 (1) | 1 | 1 | 1 |

### Tide cistern

| Parameter | Meaning | Range (step) | Easy | Medium | Hard |
|---|---|---|---|---|---|
| `TIDE_EBB` | Low tide, turns | 4–40 (3) | 25 | 19 | 13 |
| `TIDE_STEP` | Turns per water step | 1–5 (1) | 3 | 2 | 2 |
| `TIDE_HIGH` | High tide, turns | 4–32 (4) | 8 | 12 | 16 |
| `TIDE_MOBS_MIN` | Enemies, at least | 1–14 (1) | 5 | 6 | 8 |
| `TIDE_MOBS_MAX` | Enemies, at most | 1–16 (1) | 6 | 8 | 10 |
| `TIDE_WEIGHT_CRAB` | Share of crabs | 0–10 (1) | 6 | 5 | 4 |
| `TIDE_WEIGHT_JELLY` | Share of jellies | 0–10 (1) | 3 | 4 | 4 |
| `TIDE_WEIGHT_CLAM` | Share of clams | 0–10 (1) | 1 | 2 | 3 |
| `TIDE_WEIGHT_SHEPHERD` | Share of shepherds | 0–10 (1) | 2 | 2 | 3 |
| `TIDE_ITEMS_MIN` | Extra items, at least | 0–6 (1) | 3 | 2 | 1 |
| `TIDE_ITEMS_MAX` | Extra items, at most | 0–8 (1) | 4 | 3 | 2 |
| `TIDE_DRIFT_COUNT` | Finds at low tide | 0–10 (1) | 6 | 4 | 2 |
| `TIDE_DRIFT_GOLD_MIN` | Find, gold at least | 5–100 (5) | 20 | 15 | 10 |
| `TIDE_DRIFT_GOLD_MAX` | Find, gold at most | 5–150 (5) | 50 | 40 | 25 |
| `TIDE_CALLED_WATER` | Called water, turns | 2–20 (2) | 6 | 10 | 14 |

### Tide crab

| Parameter | Meaning | Range (step) | Easy | Medium | Hard |
|---|---|---|---|---|---|
| `CRAB_HP` | Health | 5–60 (5) | 15 | 20 | 25 |
| `CRAB_DEF` | Dodging | 0–20 (1) | 4 | 6 | 8 |
| `CRAB_ATK` | Accuracy | 4–30 (2) | 10 | 12 | 16 |
| `CRAB_DMG_MIN` | Damage, at least | 0–12 (1) | 1 | 2 | 3 |
| `CRAB_DMG_MAX` | Damage, at most | 1–20 (1) | 4 | 6 | 8 |
| `CRAB_EXP` | Experience | 1–15 (1) | 4 | 4 | 4 |
| `CRAB_MAX_LVL` | Exp until hero level | 1–30 (1) | 12 | 12 | 12 |
| `CRAB_DR_WATER_MIN` | Armor in water, at least | 0–8 (1) | 1 | 2 | 3 |
| `CRAB_DR_WATER_MAX` | Armor in water, at most | 0–12 (1) | 3 | 5 | 7 |
| `CRAB_DR_LAND_MIN` | Armor on land, at least | 0–4 (1) | 0 | 0 | 1 |
| `CRAB_DR_LAND_MAX` | Armor on land, at most | 0–6 (1) | 1 | 1 | 2 |
| `CRAB_SPEED_WATER` | Speed in water | 100–400 % (25) | 150 | 200 | 250 |
| `CRAB_SPEED_LAND` | Speed on land | 25–100 % (25) | 50 | 50 | 75 |
| `CRAB_LOOT` | Meat chance | 2–97 % (5) | 27 | 17 | 12 |

### Bell jelly

| Parameter | Meaning | Range (step) | Easy | Medium | Hard |
|---|---|---|---|---|---|
| `JELLY_HP` | Health | 2–40 (2) | 10 | 12 | 16 |
| `JELLY_DEF` | Dodging | 0–20 (1) | 3 | 4 | 6 |
| `JELLY_ATK` | Accuracy | 4–30 (2) | 12 | 14 | 16 |
| `JELLY_DMG_MIN` | Damage, at least | 0–8 (1) | 1 | 1 | 2 |
| `JELLY_DMG_MAX` | Damage, at most | 1–12 (1) | 2 | 3 | 4 |
| `JELLY_EXP` | Experience | 1–15 (1) | 5 | 5 | 5 |
| `JELLY_MAX_LVL` | Exp until hero level | 1–30 (1) | 12 | 12 | 12 |
| `JELLY_SPEED` | Speed | 25–150 % (25) | 50 | 75 | 100 |
| `JELLY_SHOCK_MIN` | Shock, at least | 0–12 (1) | 2 | 3 | 4 |
| `JELLY_SHOCK_MAX` | Shock, at most | 1–20 (1) | 4 | 6 | 9 |
| `JELLY_CHAIN_MIN` | Jump, at least | 0–8 (1) | 1 | 2 | 3 |
| `JELLY_CHAIN_MAX` | Jump, at most | 1–12 (1) | 3 | 4 | 6 |
| `JELLY_DEATH_MIN` | Discharge, at least | 0–8 (1) | 0 | 1 | 2 |
| `JELLY_DEATH_MAX` | Discharge, at most | 0–12 (1) | 2 | 3 | 5 |
| `JELLY_WATER_RANGE` | Reach through water | 1–10 (1) | 4 | 5 | 6 |
| `JELLY_CHAIN_RANGE` | Jump distance | 1–6 (1) | 2 | 3 | 4 |

### Pearl clam

| Parameter | Meaning | Range (step) | Easy | Medium | Hard |
|---|---|---|---|---|---|
| `CLAM_HP` | Health | 8–60 (4) | 16 | 24 | 32 |
| `CLAM_DEF` | Dodging | 0–12 (1) | 1 | 2 | 3 |
| `CLAM_ATK` | Accuracy | 3–33 (2) | 11 | 13 | 17 |
| `CLAM_DMG_MIN` | Damage, at least | 0–12 (1) | 2 | 3 | 4 |
| `CLAM_DMG_MAX` | Damage, at most | 1–20 (1) | 4 | 6 | 8 |
| `CLAM_EXP` | Experience | 1–15 (1) | 6 | 6 | 6 |
| `CLAM_MAX_LVL` | Exp until hero level | 1–30 (1) | 14 | 14 | 14 |
| `CLAM_DR_MIN` | Armor, at least | 0–6 (1) | 0 | 0 | 1 |
| `CLAM_DR_MAX` | Armor, at most | 0–8 (1) | 1 | 2 | 3 |
| `CLAM_OPEN_STAGE` | Opens at water step | 1–3 (1) | 2 | 2 | 1 |
| `CLAM_RELOAD` | Turns per pearl | 1–5 (1) | 3 | 2 | 2 |
| `CLAM_GOLD_MIN` | Gold, at least | 5–100 (5) | 40 | 30 | 20 |
| `CLAM_GOLD_MAX` | Gold, at most | 5–150 (5) | 80 | 60 | 40 |

### Silt shepherd

| Parameter | Meaning | Range (step) | Easy | Medium | Hard |
|---|---|---|---|---|---|
| `SHEPHERD_HP` | Health | 6–62 (4) | 18 | 26 | 34 |
| `SHEPHERD_DEF` | Dodging | 0–20 (1) | 5 | 7 | 9 |
| `SHEPHERD_ATK` | Accuracy | 4–30 (2) | 8 | 10 | 12 |
| `SHEPHERD_DMG_MIN` | Damage, at least | 0–8 (1) | 1 | 1 | 2 |
| `SHEPHERD_DMG_MAX` | Damage, at most | 1–12 (1) | 2 | 3 | 4 |
| `SHEPHERD_EXP` | Experience | 1–15 (1) | 6 | 6 | 6 |
| `SHEPHERD_MAX_LVL` | Exp until hero level | 1–30 (1) | 13 | 13 | 13 |
| `SHEPHERD_COOLDOWN` | Turns between calls | 2–20 (2) | 14 | 10 | 6 |
| `SHEPHERD_FIRST_CALL` | Turns to first call | 0–10 (1) | 4 | 2 | 1 |
| `SHEPHERD_RANGE` | Reach of the call | 1–12 (1) | 5 | 7 | 8 |
| `SHEPHERD_RADIUS` | Water radius | 1–4 (1) | 1 | 2 | 2 |
| `SHEPHERD_KEEP_DISTANCE` | Keeps distance | 0–6 (1) | 3 | 3 | 3 |
| `SHEPHERD_LOOT` | Potion chance | 0–100 % (5) | 30 | 20 | 10 |
