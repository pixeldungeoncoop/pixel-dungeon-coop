# Pixel Dungeon COOP – Design

Status: 2026-12-06 · Base: Shattered Pixel Dungeon v4.0.4 · Branch `coop`

This document describes how co-op works in Pixel Dungeon COOP and why: the game rules for two heroes, the
online architecture and every design decision (numbered E1–E86, see section 7). It started as the German
concept of 2026-10-21 for SPD v4.0.2 and was rewritten in English for v0.1.0, matching the current game.

Related documents:
- `docs/networking.md` – online play: state sync, transport, connecting, encryption, robustness
- `docs/balancing.md` – all balancing parameters and the balance log
- `tools/coop-test/README.md` – testing with two desktop instances and the debug interface

## 1. Goal and key decisions

Two players explore one dungeon together, **online, each on their own device**. One player hosts, the
other joins with an invite. (→ E1, E48, E83)

History: the plan had two stages. Stage 1 was local co-op on one device (hot-seat), stage 2 online co-op.
Both were built in that order; the game rules (section 3) come from stage 1. Online play then became the
only mode: the hot-seat menu entry was removed on 2026-10-28 (E75), and on 2026-12-06 solo play and
hot-seat were removed completely (E83).

| Topic | Decision |
|---|---|
| Mode | online co-op, or with the bot as player 2 (→ E85); no solo, no hot-seat (→ E1, E83) |
| Players | exactly 2 (internally a list) (→ E2) |
| Turn model | shared timeline: every hero keeps their own time/speed, the game waits for the hero whose turn it is (→ E3, E68) |
| Floors | the party stays together, there is always exactly one active level (→ E4, E27, E28, E44, E45) |
| Death | "knocked down": the partner can revive; game over only when both are down (→ E5, E25, E36) |
| Loot | own inventory per hero, gold and energy shared, items can be handed over (→ E9, E10, E32, E46) |
| Upgrades | guaranteed scrolls of upgrade and potions of strength are 1.5 times as many (→ E11) |
| EXP | every hero involved in a fight gets the full EXP (see 3.8) (→ E17–E21, E34, E56) |
| Classes | free choice, the same class twice is allowed (→ E14) |
| Difficulty | Easy (with saving) or Normal (without), chosen at the start of a new game |
| Connection | host and client, invite shared over a messenger; direct UDP connection, public MQTT relays as fallback, end-to-end encrypted (→ E48, E54) |
| Platform | Android, built on a PC; desktop version for development and tests (→ E7, E8) |
| All decisions | full log with rejected alternatives: section 7 |

## 2. Starting point in the code

SPD has about 234,000 lines of Java in 1,323 files and no network code (apart from news and update check).
Measured on v4.0.2:

| Coupling | Extent |
|---|---|
| `Dungeon.hero` (global, static) | 2,159 uses in 325 files (items 101, mobs 58, ui/windows/scenes 46, levels 27, buffs 23) |
| `Dungeon.level` (global) | 2,487 uses, harmless because there is still one active level |
| `level.heroFOV`, `visited`, `mapped` | about 370 uses |
| `instanceof Hero` / `== Dungeon.hero` | 164 / 221 uses |
| game logic opens UI (`GameScene.show/selectCell/selectItem`) | 166 places in actors/items/levels |
| game logic accesses sprites | 774 places |
| global `Random` (generator stack) | 1,691 calls |
| `Dungeon.quickslot` and `Statistics` (global) | 378 uses |

**What helps:**
- The game is turn based. The scheduler `Actor.process()` always picks the actor with the lowest time;
  a second hero fits in naturally.
- The logic runs on its own actor thread, separate from the render thread.
- `Hero.act()` sets `ready = true` and waits for input. Input per hero can be hooked in there.
- The whole game state can be serialized with `Bundle` (213 classes, JSON based). Saves and the network
  sync both use it.
- Every `Char` already has its own `fieldOfView`, and `Actor.id()` / `Actor.findById()` give stable IDs.

**What was missing:** items (`Item`) had no stable ID. Online play needs one (4).

## 3. Game rules for two heroes

### 3.1 A party instead of a single hero

New class `Party`:

```java
public class Party {
    public static ArrayList<Hero> heroes;     // exactly 2
    public static Hero acting();              // the hero whose turn it is (or was last)
    public static Hero local();               // the hero of the player on this device
    public static Hero nearest(int pos);      // nearest living hero who is not down
    public static boolean anyHero(Predicate<Hero> p);
    public static boolean allDowned();
}
```

**Migration:** `Dungeon.hero` first stayed as an alias for **hero 1**, so the game kept running after every
step. Then each of the 2,159 uses was assigned to one of four categories and changed:

| Category | Example | Replacement |
|---|---|---|
| A: "the owner/user" | item used, buff on a hero, talent | `curUser`, `target`, `owner` or a parameter; buffs and items know their bearer |
| B: "any hero" | is a hero in view? | `Party.anyHero(...)` |
| C: "the hero that matters to a monster" | target choice, chasing | `Party.nearest(pos)` or the current `enemy` |
| D: "interface/camera" | status pane, inventory, camera | `Party.local()` or the hero shown |

Finally `Dungeon.hero` is removed, so the compiler finds every missed use. `Dungeon.quickslot` becomes
`hero.quickslot` (per hero).

**Why hero 1 and not the acting hero:** `Party.acting()` changes with every turn. Code that was not yet
migrated would hit hero 1 or hero 2 depending on who acted last; such bugs are hardly reproducible. With
hero 1 as a fixed alias, bugs are unambiguous (the effect always lands on hero 1) and visible at once.
Input always went explicitly through `Party.acting()`.

**More global state per hero:**
- `Combo.moveBeingUsed`/`furyHitsLeft` (gladiator combos) become fields of the `Combo` buff.
- `ActionIndicator.action` (the action button) is bound again when the shown hero changes.
- `Item.curUser`/`curItem` can stay static: the scheduler guarantees that only one hero acts at a time,
  and a check makes sure of it.

### 3.2 Turn order

- Both heroes are in `Actor.all` with `HERO_PRIO`. The one with the lower time acts. (→ E3) On a tie both
  players choose, then both heroes act; after their input a hero is no longer "on turn". (→ E68)
- When `Hero.act()` waits for input (`ready = true`), `Party` records the acting hero. Each device only
  sends input for its own hero (`Party.local()`); the host executes it (4).
- The stop condition of `Actor.process()` (`Dungeon.hero == null || !Dungeon.hero.isAlive()`) becomes
  `Party.allDowned()`.
- `interrupt()`/`resume()` stay per hero. An attack on hero 2 doesn't interrupt hero 1's walk.
- **Reach of an input:** an input only lasts until the partner's next turn; then the player decides again
  or continues. (→ E49) Optional fast-forward per player: long walks go on after the partner's turn, normal
  interruptions (enemy in view) still apply. (→ E57)
- Inputs without effect (no path, no key nearby, no charge) keep the player on turn. (→ E69) A new target
  can be set at any time, also during the partner's turn; tapping your own hero stops. (→ E70)
- **Partner in the way:** pathing goes through a partner who is moving; around a standing partner only for
  a detour of at most 2 cells (up to 8 if the partner moves on anyway), otherwise "The way is blocked" and the player
  is on turn again without losing time. If the partner stands on the target, the hero stops silently.
  (→ E65, E78, E80)
- **Swapping places:** a hero walking onto the standing partner swaps places with them (the default of
  `Char.interact()` for allies), so heroes don't block each other in corridors. Interacting with a knocked
  down partner starts reviving. (→ E38)
- **Time stop** (*Timekeeper's Hourglass*, *Swiftthistle*): monsters freeze, both heroes act normally.
  Turns of **both** heroes use up the time, and an attack by either ends the stop as in the original.
  (→ E23, E37)
- **Friendly fire:** area effects of the heroes (bombs, lightning, gases, fire) hit the partner, as in the
  original. (→ E22)

### 3.3 Vision and fog

- Every hero computes their own `fieldOfView`.
- `level.heroFOV` becomes the **union** of both fields of view: monsters, items and traps are visible if
  either hero sees them. Most of the 277 `heroFOV` uses stay valid unchanged.
- `Dungeon.observe()` used to compute `heroFOV` only for `Dungeon.hero`, including *Mind Vision*,
  *Awareness* and the *Farsight* talent. It now runs for every hero and joins the results; what one hero
  sees by *Mind Vision*, both see. Interruptions by newly seen monsters (`Hero.checkVisibleMobs()`) stay per
  hero, because they use `hero.fieldOfView`.
- `visited` and `mapped` are shared: it is one shared map.
- Places that need the view of **one specific** hero (ranged targeting, surprise attacks) use
  `hero.fieldOfView` instead of `level.heroFOV`.

### 3.4 Monster AI

- **Target choice:** in `Mob.chooseEnemy()` (formerly fixed on `Dungeon.hero`) every visible hero who is
  not down is a candidate. Without a previous target the monster picks the nearest hero.
- **Switching targets uses the existing mechanism:** the original remembers attackers in
  `recentlyAttackedBy` and switches to one in `handleRecentAttackers()` if it can attack that attacker or the attacker is
  closer than the current target. In co-op this gives natural aggro: whoever hits draws attention. (→ E39)
- `Mob.damage()` assumed `Dungeon.hero` as the attacker for damage by wands, cleric spells or armor
  abilities (`aggro(Dungeon.hero)`, `recentlyAttackedBy.add(Dungeon.hero)`). This uses
  `Party.sourceHero(src)` now.
- On noises, alarms and `beckon()` the monster goes to the position of the hero who caused it.
- Allies (`Alignment.ALLY`) follow their summoner; without one they follow the nearest hero.
- Amok/charm: "attacks the hero" becomes "attacks the nearest hero".

### 3.5 Changing floors and teleportation

- Stairs (`HeroAction.LvlTransition`) only work if **both** heroes are at most 2 cells from them. Otherwise
  the message "Wait for your partner" appears and no turn is used. (→ E27)
- **Going up:** a window offers every higher floor of the main path; you arrive at its down stairs. Not
  with the amulet (ascending floor by floor) and not in side areas. (→ E77)
- **No deliberate floor change while a hero is down:** blocked are stairs, jumping into a chasm
  (`Chasm.heroJump()`), *Lloyd's Beacon*, *Beacon of Returning*, *Scroll of Passage*, the mage's
  *Warp Beacon* and the *Escape Crystal*. Message: "Revive your partner first", no turn is used. (→ E28)
- After the change the partner lands on a free cell next to the entrance.
- **Involuntary changes** (falling into a chasm through a `PitfallTrap` or at the end of levitation,
  *Fadeleaf*, random effect of a cursed wand): the partner is taken along and lands nearby. With one active
  level this is the only clean solution. (→ E4) This also applies to a knocked down partner, who wakes up
  on the new floor with 10 % HP. (→ E28, E36)
- **Teleporting across floors** (*Lloyd's Beacon*, *Beacon of Returning*, *Scroll of Passage*,
  *Warp Beacon*, *Escape Crystal*): the partner is **always** taken along, wherever they stand, and lands
  next to the user. Deliberate use is blocked while a hero is down (E28). (→ E45)
- **Teleporting on the same floor** moves only the hero who triggered it. **Exception:** if the partner
  stands or lies right next to the user, the partner comes along and lands next to the target cell. This applies to
  random teleports (*Scroll of Teleportation*, teleport and gateway traps, *Fadeleaf*, cursed wand) and
  aimed jumps (*Stone of Blink*, *Smoke Bomb*, *Flash*, *Warp Beacon*). Effects that move another character
  (*Phase Shift*, *Displacing*, monsters like golem or necromancer) move only the target. (→ E44)
- **Boss arenas:** in the original an arena closes as soon as the hero enters a trigger area, e.g. in
  `CavesBossLevel.occupyCell()`: `ch == Dungeon.hero` → `seal()`. In co-op a boss fight starts only when
  **both heroes stand** in the trigger area; whoever arrives first waits. Tengu, the dwarf king and
  Yog-Dzewa are only created when the fight is triggered, so waiting is safe. Yog-Dzewa's and DM-300's
  levels already start in the arena, where the stairs rule (E27) fulfills the condition. A knocked down
  hero prevents the start until revived. (→ E29) Goo (sewers) has no spatial arena, the rule doesn't apply
  there (see 3.11). (→ E40)
- `Dungeon.switchLevel(level, pos)` gets a position per hero.

### 3.6 Knocked down and revived

- Lethal damage calls `Hero.die()` as before. An **ankh** still comes first:
  - **blessed:** as solo (25 % HP, briefly invulnerable).
  - **unblessed:** as solo the hero is revived and their backpack lands in the level as `LostBackpack`.
    **The level is never regenerated, though.** Solo, `InterlevelScene.resurrect()` regenerates a sealed
    level (boss arena) with `Dungeon.newLevel()`, which would drag the partner along. In co-op the hero
    gets up on a free cell of the current level, and the backpack is put there too. (→ E26)
- Without an ankh the hero gets the new buff `Downed` instead of ending the game. (→ E5) A knocked down
  hero
  - has 0 HP and cannot act; their time passes by waiting. There is no bleed-out timer. (→ E24)
  - is **invulnerable** to everything, including friendly fire, gases and traps.
  - loses all negative buffs (burning, poison, bleeding …) when going down. Hunger pauses.
  - is ignored by monsters and doesn't block them: monsters can swap places with them (as with allies via
    `Char.interact()`), so they aren't a wall in a corridor. (→ E25)
- **Reviving:** the partner stands next to them and interacts. It takes 1 turn and can be cancelled by own
  input; attacks and damage don't interrupt it. The hero comes back with 1 HP and is invulnerable until
  their first own turn (`ReviveShield`). (→ E36, E38)
- **Not again at once:** for 25 turns after getting up (`REVIVE_COOLDOWN`) a hero can't be revived by the
  partner again. If they fall before that, the partner has to hold out alone (`ReviveCooldown`).
- **Exhausted:** a hero who gets up again through an involuntary floor change has the new debuff `Exhausted`
  for 50 turns: less damage and accuracy, values in `BalanceParam`. A hero revived by the partner isn't
  exhausted. (→ E25, E36)
- **Rankings only at game over:** `Dungeon.fail(cause)` submits the rankings entry immediately in the
  original; it is called in 70 places in 57 files right after lethal damage. In co-op it only remembers the
  cause of death of that hero. The entry is submitted when both are down (`Party.allDowned()`).
- When both are down, the game is over. (→ E5) Rankings, bones and badges then take the normal game over
  path. A copy of the last save allows "Load last save"; online the host loads it and the client joins
  again. (→ E73)

### 3.7 Inventory, gold, keys

- `Belongings` already exist per hero. Whoever picks an item up owns it. (→ E9)
- New action **"Hand over"** in the item window: gives the item to the partner standing next to you and
  takes 1 turn. Equipped items must be taken off first; for a stack a slider chooses the amount.
  (→ E32, E41)
- Gold and energy stay global (`Dungeon.gold`/`energy`), shops work unchanged. (→ E9) Energy is shared on
  purpose: like gold it is a currency, alchemy results can be handed over anyway, and the alchemy pot is a
  shared place. Separate purses would only force handing things back and forth. Whoever levels the
  *Alchemist's Toolkit* (6 energy per level) talks to the partner first. (→ E10)
- Every hero starts with the *Velvet Pouch* (starting equipment as in the original). (→ E79)
- **Vault level (imp quest) and *Escape Crystal*:** in the original the crystal stores inventory,
  quickslots, gold and energy of the hero on entering (`EscapeCrystal.storeHeroBelongings()`), and you start
  the vault empty-handed. On leaving you get a score (exploration, dwarf tokens, imp statue, boss elemental);
  depending on it you may keep **one** vault item, everything else is given back and the hero fully healed.
  In co-op:
  - The inventories and quickslots of **both** heroes are stored separately, the shared gold and energy
    once. On leaving both get everything back and are fully healed.
  - There is **one** crystal for the party (E46). Whoever uses it takes the partner along (E45). It is
    blocked while a hero is down (E28).
  - The score counts **both** heroes: the statue counts for either, the tokens are added up.
  - The one kept item (E15) is chosen from the vault finds of **both** inventories and goes to the hero
    who carried it.
  - The normal co-op rules for going down and game over (E5) apply in the vault. The low-HP warning
    appears per hero. (→ E47)
- **Unique items stay unique:** artifacts (each at most once per game, `Generator.removeArtifact()`), the
  four bags (*Velvet Pouch*, *Scroll Holder*, *Potion Bandolier*, *Magical Holster*), the trinket catalyst,
  quest rewards, the amulet and the boss drops (*Goo Blobs*, *Metal Shards*, Goo's floor key). They are
  neither multiplied (E12) nor given per hero, so each bag only goes to one of the two heroes.
  **Exceptions:** Tengu's mask and the king's crown exist per hero because they are progression (see 3.11),
  the *Velvet Pouch* as starting equipment (E79) and the blacksmith's pickaxe (E82). (→ E46, E16)
- Keys are already in the shared journal (`Notes`) and work for both.
- Quest NPCs: the quest belongs to the party. As in the original there is **one reward per quest**;
  whoever talks to the NPC chooses it, the players agree among themselves. This holds for all four quests
  (ghost, wandmaker, blacksmith, imp). (→ E15, E46)

### 3.8 Progression and balancing

All values are in one place, the table `coop/BalanceParam.java`; `docs/balancing.md` lists them. At the
start of a new co-op game the host chooses Easy (with saving) or Normal (without saving); both have the same values, which are not shown.
The choice is fixed for the whole game and saved with it. (→ E52, E55, E81)

| Setting | Value | Implementation |
|---|---|---|
| Scrolls of upgrade / potions of strength | ×1.5 (in turns two and one) | `Dungeon.souNeeded()` / `posNeeded()` and the matching `LimitedDrops` (→ E11) |
| Monster strength (HP) | adjustable, see `docs/balancing.md` | multiplier on `HT`/`HP`, **only when spawned in the level** (generation, respawn), not in the constructor, so clones stay correct (e.g. *Swarm*, which passes its HP on when splitting). Allies and summons of the heroes are never scaled (→ E13, E35, E52) |
| Number of monsters | adjustable | EXP per kill is divided by the number factor, so each hero gets as much EXP per floor as solo (→ E52, E56) |
| Boss HP | per boss | own scaling per boss; bosses with absolute phase limits get relative ones (see 3.11) (→ E35) |
| EXP | 100 % for every hero involved | in `Mob.die()`: `earnExp` for every involved hero instead of just `Dungeon.hero` (rules below) (→ E17) |
| Items | ×1.5 per floor | in `RegularLevel.createItems()` (→ E12); unique items excepted (→ E46) |
| Food | ×2 | hunger affects two heroes, and fights last longer (→ E12) |

**Why ×1.5:** two heroes share what they find, so each one is a little weaker than solo. Two heroes deal twice the
damage and share the monsters' damage between them; with ×1.5 monster HP co-op would be clearly easier
than solo. Items and upgrades were ×2 until 0.2.3, food still is. (→ E12, E35)

Class specifics (huntress and plants, cleric effects, talents like *Soul Siphon* in `Mob.java`) refer to
the **hero who triggered the effect**, so there are no double effects with the same class. (→ E14)

**Involvement in a fight and EXP**

Rules:
- A hero is **involved** in the fight against a monster as soon as they
  1. deal **damage** to it (also indirectly, see table),
  2. **weaken** it (harmless debuff: slow, blind, root, paralyze, charm …),
  3. are **attacked** by it (tanking, even if the attack misses), or
  4. **support the partner** fighting it: heal, shield or buff them. (→ E18)
- (→ E17, E21) On the kill **every involved hero gets the full EXP**, even if they are down at that moment.
- If **no** hero is involved (trap, chasm, ally without a summoning hero, another monster), **both** get
  the full EXP, as in the original, where every kill gives EXP. (→ E20)
- Whether there is EXP is checked **per hero**: the monster's `maxLvl` against that hero's level, the
  ascension challenge rule per hero.

Damage and debuffs also count if the hero only caused them (→ E18):

| Damage source (`src` in `damage(dmg, src)`) | Causing hero |
|---|---|
| the hero directly (melee) | the hero |
| weapon, thrown weapon, wand, spell | owner or user of the item |
| damage over time (burning, poison, bleeding, ooze …) | the hero who caused the buff; buffs store a `sourceHeroId` |
| gas clouds and fire (`Blob`) from thrown potions/bombs | the thrower; blobs store the `sourceHeroId` of the last trigger |
| summons and allies (mirror images, spirit hawk, shadow clone …) | their summoner (`summonerId`) |
| trap, environment, other monster | nobody |

**Support is assigned through shared involvement.** If hero A heals, shields or buffs their partner B, A
becomes involved with all monsters that
- are hunting B (`state == HUNTING` and `enemy == B`), or
- B is already involved with. (→ E19)

While a buff from A on B is active (e.g. a blessing before the fight), every new involvement of B is passed
on to A, so a buff before the fight counts too. (→ E34)

Implementation:
- One method `Party.sourceHero(Object src)` resolves every source to a hero (or `null`).
- Every mob keeps a set `participants` (actor IDs of heroes), saved in its `Bundle`. Entries come from four
  places:
  - `Mob.damage()` for damage,
  - attaching a negative buff (`Buff.type == buffType.NEGATIVE`) with `sourceHeroId` for weakening,
  - `Mob.attack()` against a hero for tanking,
  - `Party.onSupport(helper, partner)` for support.
- `Party.onSupport()` is called when a hero gives another a positive buff (`Buff.type ==
  buffType.POSITIVE`), which covers `Healing` and shields (`Barrier`). The few direct heals of other targets
  are hooked up one by one: *Lay on Hands*, *Hallowed Ground*, *Wand of Transfusion*, the thrown *Elixir of
  Honeyed Healing* and *Sungrass*. Self heals (most of the 41 `HP +=` places) need nothing.
- Some effects of one hero's items also reach the partner (`Party.withPartner`, `Plant.sharedWithPartner`):
  the *Scrolls of Lullaby, Recharging, Anti-Magic, Foresight* and *Mystical Energy* apply to both standing
  heroes (Anti-Magic therefore also stops the partner's scrolls and wands for a while); *Sungrass, Earthroot,
  Starflower* and *Mageroyal* also act on a partner standing next to the plant. Harmful plants only hit whoever
  steps on them or stands in their area. Every hero has their own *Prismatic Image*.
- Other kill effects in `Mob.die()` go to every involved hero by their own class: monk energy, ring
  identification in the vault, talents.
- Enemies that become allies (e.g. by the *Wand of Corruption*) give EXP like a kill via `AllyBuff` in the
  original; the same involvement rule applies. (→ E17)
- Statistics (`enemiesSlain`), bestiary and badges count every kill exactly once.
- In the game: whoever takes part, as attacker, healer or tank, gets the EXP. Only a hero who stays out of
  the fight entirely, e.g. exploring elsewhere, gets nothing.

### 3.9 Saves

- Co-op save type: `Dungeon.saveGame()` saves `heroes` as an array instead of a single `hero`.
- `GamesInProgress` shows co-op saves with both classes. Only the host continues a co-op game ("Host online
  game" → "Continue a coop game"); the client gets the state from the host. Solo saves of older versions
  are kept but can't be continued. (→ E83)
- Every run has an autosave slot of its own (from `game100` on), plus 20 manual slots with an optional title. The host saves every 30 s at a safe point (→ E64)
  and on pause. In an easy game a copy of the last save can be loaded after game over.
- All saves, rankings, badges and the journal can be exported to one file and imported on another device
  (Settings → data tab → "Transfer saves", see 10).
- The rankings only show co-op runs. (→ E43)
- In co-op, badges are only awarded for events that clearly belong to one hero; the rest is switched off,
  so solo badges keep their meaning. (→ E43)

### 3.10 Interface

Every device shows **its own** hero: camera, inventory, quickslots, action button and status pane belong
to `Party.local()`. (→ E42 is obsolete since E83: there is no camera switching between heroes any more.)

- **Whose turn:** "Your turn" stays visible while it is yours; a short banner shows when the turn changes.
  A pause sign appears when an action was cut off by the partner's turn. (→ E66)
- **Partner:** a compact row under the status pane (portrait, HP bar, buffs, EXP and level; a tap shows
  details). A backpack icon above the partner shows when their backpack is open. Arrows in your own avatar
  frame point to the partner and their target. (→ E66, E74)
- **Actions:** a small marker in the partner's color at the target of their chosen action, without the path
  (→ E51); your own running action is marked the same way in your color (→ E59). Only the hero on turn sees
  the cells they can reach before the partner's turn. (→ E50)
- **Inventory outside your turn:** can always be looked at; during the partner's turn items only show their
  info, using them waits for your own turn. (→ E60) Examining the map works at any time; searching (second
  tap, long press) needs your own turn. (→ E79)
- **Log:** lines of a player are in their color without a prefix; red warnings stay red. Names are
  language-neutral markers, every device shows P1/P2 in its own language. (→ E58)
- **Camera:** a new state from the host doesn't move the camera; it only follows the movement of your own
  hero. (→ E80)
- **Starting a game:** the host chooses their hero and the difficulty; player 2 chooses in the normal hero
  selection on their device and waits there for the host. When continuing, the heroes come from the save.
  (→ E53, E63, E75)
- **Ping:** an exclamation mark in the player's color on a map cell, staying until after the partner's
  turn, with a jump button at the bottom right. (→ E71)
- **Chat:** buttons on the left above the response time display, one line with send/cancel. (→ E72)
- **Game log:** one entry per message with the device's time; a tap opens the full log since the start of the
  game (`WndGameLog`, up to 5,000 entries, not kept across app restarts).
- Own seeds are possible; there are no co-op dailies. (→ E33)

### 3.11 Boss fights

All five bosses were checked in the code. Their behavior is tied to the single hero to very different
degrees, from 4 `Dungeon.hero` uses in Goo to over 30 in Tengu and Yog-Dzewa.

**Rules for all bosses:**
- **Target of boss abilities:** single attacks and abilities go to the boss's current target (`enemy`,
  with the normal target switching from 3.4). Abilities with several parts are spread over both heroes,
  e.g. Yog's extra beams. (→ E30) Every hardcoded `Dungeon.hero` is replaced accordingly.
- **`LockedFloor`:** `Level.seal()` gives this buff, which limits regeneration in boss fights; it used to go
  only to `Dungeon.hero`. In co-op both heroes get it, and `unseal()` removes it from both. Effects that
  change its timer (Goo healing, pylons, fists) affect both.
- **Rewards per hero:** Tengu drops a *Tengu mask* for **every hero without a subclass**, the dwarf king
  **two** *king's crowns*. *Lloyd's Beacon* is upgraded for every bearer. Debuffs that end with a boss's
  death (the dwarf king's `Degrade`) are removed from both. (→ E16) The other boss drops (*Goo Blobs*,
  *Metal Shards*) stay unique. (→ E46)
- **Knocked down in a boss fight:** bosses ignore heroes who are down, like other monsters. The standing
  hero fights on alone and can revive.
- **HP scaling:** phase limits relative to `HT` scale automatically; absolute limits are rewritten as
  relative ones (see table).
- **Score:** `bossScores` and `qualifiedForBossChallengeBadge` apply to the party.
- **Blacksmith:** every hero gets their own pickaxe from the blacksmith; all are returned at the end. (→ E82)

| Boss | Ties to one hero (code) | Co-op solution | Effort |
|---|---|---|---|
| Goo (sewers) | No spatial arena: Goo calls `seal()` once awake, which only floods the exit. Phases relative (`HP*2 <= HT`). 4 `Dungeon.hero` uses. | The arena rule from 3.5 doesn't apply (→ E40), both are in the level anyway. `LockedFloor` and score as above. | low |
| Tengu (prison) | 33 uses. Phase 1 in a 7×7 cell: `placeTrapsInTenguCell()` places traps around `Dungeon.hero` and guarantees a safe path only for the hero. Jump targets keep 5–7 cells from the hero. All bomb, fire and shocker throws aim at the hero, who triggers the phase change (`FIGHT_PAUSE`) by returning to the corridor. At the end only the hero is teleported. Phases relative (`HT/2`, `HT/8`). | Traps guarantee paths for both heroes. Jumps keep distance to both. Throws go to the current target. (→ E30) Fight start and phase change only when both stand in the area; for the phase change the whole upper corridor up to the first cell doors counts, and whoever arrives alone gets a hint. (→ E29) The final teleport affects both. | high, hardest boss |
| DM-300 (caves) | 20 uses. Chasing and supercharge fixed on `Dungeon.hero`. The activated pylon is never the one nearest to the hero. Phases relative (`HT/3`, `HT/4`). | Chasing goes to the current target or the nearest hero. The activated pylon is neither of the two nearest to a hero. Falling rocks paralyze everyone hit, as before. | medium |
| Dwarf king (city) | 10 uses. Phase 2 starts at absolute HP ≤ 50 (of 300). Summoning waves at shield ≤ 300/150 or 200/100. The arena closes when the hero enters the throne room. `Degrade` is removed only from `Dungeon.hero`. One crown. | Limits become relative: phase 2 at 1/6 `HT`, shield and waves proportional to the scaling. The king appears only when both have entered the throne room standing. (→ E29) `Degrade` is removed from both, there are two crowns. (→ E16) | medium |
| Yog-Dzewa (halls) | 31 uses (with fists). The beams aim at `Dungeon.hero`, extra beams around the hero. The warning time depends on the hero's attack speed. Number of beams and phases depend on absolute HP (`HT - 300 * phase`, one beam per 400 HP lost). The fists blind or put out the light only for the hero. | The first beam goes to the current target, more to the other hero. (→ E30) The warning time follows the slower hero. Phase and beam limits become relative to `HT`. Blinding and light affect both. | high |

**Amulet and victory:** there is only one Amulet of Yendor. Both win when the party reaches the surface
with it (stairs rule from 3.5). On the optional ascent **both** heroes carry the ascension curse
(`AscensionChallenge`), whoever carries the amulet. Both get the victory in the rankings. (→ E31)

## 4. Online play

Only the host runs the game logic; the client sends intents and gets the resulting states as small deltas
with a checksum (no lockstep, → E61). Devices connect with an invite over UDP, directly or over public MQTT
relays, end-to-end encrypted (→ E48, E54). Intents refer to items by a stable `Item.id`, saved with the game.
Everything about state sync, transport, connecting, encryption and robustness is in `docs/networking.md`.

### 4.1 Playing with the bot

"Play together with Bot" in the coop menu starts a game without a network: this device is the host, and
`BotPartner` takes the place of the remote player (`NetHost.startBot()`, `NetHost.bot`). Its moves go through
`CoopInput` like those of a person, and what the game asks its hero (target, item, window) is answered by
`BotPartner.PROMPT` instead of being sent. (→ E85)

- **Decisions:** `BotSight` collects what the hero knows (no hidden information), `BotBrain` finds the ways,
  does the chores (equip, eat, use upgrades, sell spare gear) and offers up to 14 options. Fixed rules choose
  one. A small neural net (`BotNet`) takes over as soon as its weights are in `assets/bot/partner.net`. It is
  trained by self-play in a simulator outside of this repository; options and inputs have to stay the same on
  both sides. The file isn't included yet: on 2026-12-23 the net played as well as the rules, not better.
- **The person leads:** the bot explores and collects only near them, follows when they get too far away,
  comes where they point (ping), waits at the stairs and never takes them, buys nothing with the shared gold,
  brings food to a hungry partner and helps them up.
- **Loot:** the bot rolls a die once for every item it finds, half of them it leaves to the person. It always
  takes what belongs to both (gold, keys, energy), its own missiles, and food or dew when in need. What the
  person points at it fetches, what they put down it leaves alone. Chests and locked doors are theirs to open.
- **Chat:** a few messages (`BotChat`), each with a long pause. The bot doesn't understand what is written.
- Long walks are never cut off by the bot's turns, as with fast forward on both sides.
- Every coop save can be continued with the bot or with a person.

## 5. Implementation order

Every milestone ended with a playable version that was tested. All are done; M0–M6 were built as
hot-seat (stage 1), M7–M9 for online play (stage 2).

| # | Milestone | Result |
|---|---|---|
| M0 | build on the PC, fork with own package and app name | first debug APK runs on the phone next to the original |
| M1 | introduce `Party`, `Dungeon.hero` as alias, second hero created and saved | two heroes in the level |
| M2 | turn order, input routing, camera, status pane | both heroes controllable |
| M3 | shared vision, monster AI with several targets | fights make sense |
| M4 | floor changes, knocked down/revive, hand over | complete runs possible |
| M5 | categories A–D: items, buffs, talents, bosses, quests; remove `Dungeon.hero` | no single-hero assumptions left |
| M6 | `CoopBalance`, saves, rankings | **stage 1 done** |
| M7 | `PlayerPrompt` interface, item IDs | basis for the network, tested locally |
| M8 | network with state sync, lobby, reconnect | playable online |
| M9 | events and animations, chat, ping | **stage 2 done** |

M5 was the biggest part, split by package (items → buffs → mobs/bosses → levels → ui) and tested piece by
piece. The bosses were tested by jumping straight to their floors with debug tools, in order of effort:
Goo → DM-300 → dwarf king → Yog-Dzewa → Tengu.

## 6. Risks

- **Hidden single-hero assumptions:** many special cases (talents, artifacts, bosses) only show up while
  playing. Countermeasure: `Dungeon.hero` was removed completely, and targeted tests use debug seeds and
  the desktop test harness (`tools/coop-test`).
- **Time effects:** the time stop of *Timekeeper's Hourglass* and *Swiftthistle* was built for one hero;
  the change (E23, E37) needs its own tests.
- **Updates of the original:** SPD is actively developed. The more code changes, the harder it is to merge
  new versions. Countermeasure: new logic goes into own classes (`coop/`), and the base version is recorded
  (currently v4.0.4).
- **Public services:** online play without direct connection depends on public MQTT brokers and STUN
  servers that can change or disappear. Countermeasure: several brokers, user-configurable list, brokers by
  name only (no hardcoded IP addresses), DNS over HTTPS as fallback.
- **License:** GPLv3. A published version must also be GPLv3 with source code, carry its own name and must
  not pose as the official SPD.

## 7. Decision log

Every design decision has a fixed number. The decision itself is described where the document refers to it as
"(→ E12)"; the column "Section" names those places. This log only keeps what is said nowhere else: the
rejected alternatives and how decisions changed. E1–E33 and E44–E84 were decided by the project owner,
E34–E43 were proposals accepted together on 2026-10-21.

### 7.1 Decisions

**Basics**

| No. | Topic | Rejected alternatives / history | Section |
|---|---|---|---|
| E1 | Mode | only local; online right away. **History:** hot-seat left the menu on 2026-10-28 (E75), online only since 2026-12-06 (E83) | 1 |
| E2 | Players | up to 4 | 1, 3.1 |
| E3 | Turn model | strictly alternating; simultaneous rounds | 1, 3.2 |
| E4 | Floors | split freely; pull the partner along by teleport | 1, 3.5 |
| E5 | Death | ghost until the next floor; permadeath for all | 1, 3.6 |
| E6 | Connection | relay server; both. **History:** first a direct connection by IP/LAN with one player hosting, replaced by E48 and E54 | 4 |
| E7 | Platform | – | 1 |
| E8 | Build | GitHub Actions; Termux | 1 |

**Loot and progression**

| No. | Topic | Rejected alternatives / history | Section |
|---|---|---|---|
| E9 | Inventory and gold | everything separate; one shared inventory | 1, 3.7 |
| E10 | Energy | energy per hero | 1, 3.7 |
| E11 | Upgrades | unchanged. **History:** ×2 until 0.2.3, now ×1.5 | 1, 3.8 |
| E12 | Items and food | keep them scarce. **History:** first "a bit more loot" (+25 % items, +50 % food), then ×2; since 0.2.4 items ×1.5, food stays ×2 | 3.8 |
| E13 | Difficulty | more monsters; no change. **History:** replaced by E52/E81 | 3.8 |
| E14 | Classes | force different classes | 1, 3.8 |
| E15 | Quests | one reward per hero. **History:** first one per hero, changed with E46 on 2026-10-21 | 3.7 |
| E16 | Mask and crown | one copy each hero can use once; strictly unique. **History:** confirmed as an exception to E46 on 2026-10-21 | 3.7, 3.11 |
| E46 | Unique items | mask and crown unique too | 3.7, 3.8, 3.11 |

**Experience (EXP)**

| No. | Topic | Rejected alternatives / history | Section |
|---|---|---|---|
| E17 | Basic rule | **History:** first "both always full EXP", then "only who deals damage", finally extended by support | 1, 3.8 |
| E18 | What counts as involvement | only direct damage; excluding healing (hardly simpler) | 3.8 |
| E19 | Assigning support | time window | 3.8 |
| E20 | No hero involved | nobody; whoever triggered the trap | 3.8 |
| E21 | Involved hero who is down | only standing heroes | 3.8 |

**Combat and death**

| No. | Topic | Rejected alternatives / history | Section |
|---|---|---|---|
| E22 | Friendly fire | partner immune; half damage | 3.2 |
| E23 | Time stop | only the user acts; half duration | 3.2 |
| E24 | Bleeding out | timer, then dead; timer with max-HP penalty | 3.6 |
| E25 | Knocked down | safe without penalty; vulnerable | 3.6 |
| E26 | Unblessed ankh | like blessed; immediate self revive | 3.6 |

**Floors and bosses**

| No. | Topic | Rejected alternatives / history | Section |
|---|---|---|---|
| E27 | Stairs | right next to them; voting | 3.5 |
| E28 | Floor change with a hero down | **History:** first "taken along over the stairs", changed on 2026-10-21. Rejected for involuntary changes: revive automatically before; prevent the change | 3.5, 3.6 |
| E29 | Boss arena | **History:** first "the trigger teleports the partner in", changed on 2026-10-21. Rejected: as in the original | 3.5, 3.11 |
| E30 | Target of boss abilities | always the current target; strictly alternating | 3.11 |
| E31 | Amulet and victory | curse only for the bearer | 3.11 |
| E44 | Teleport on the same floor | exception only for random teleports; never take a hero who is down | 3.5 |
| E45 | Teleport across floors | – | 3.5 |

**Other**

| No. | Topic | Rejected alternatives / history | Section |
|---|---|---|---|
| E32 | Handing items over | hand over at a distance; only drop and pick up | 3.7 |
| E33 | Seed and daily runs | both at once; neither. **History:** co-op dailies were planned after stage 2 and not built | 3.10 |
| E47 | Vault and Escape Crystal | kept item only from the user's inventory | 3.7 |
| E48 | Online connection | TCP with full snapshots (old version, diverged); join code to type; WireGuard in the game. **History:** Tailscale as fallback, replaced by E54 | 4 |
| E49 | Reach of an input | walk orders over several partner turns | 3.2 |
| E50 | Showing the reach | always show the reach of both | 3.10 |
| E51 | Partner's action | target with path; color by kind of action | 3.10 |
| E52 | Enemy strength and number | fixed multipliers. **History:** extended by E81 | 3.8 |
| E53 | Hero choice online | list in the join window | 3.10 |
| E54 | Relay | embedding Tailscale (Go, big APK, login); TURN with an account; own server | 4 |
| E55 | Fixing the balance | the host changes them during the game | 3.8 |
| E56 | EXP and number of enemies | full EXP regardless of the number | 3.8 |
| E57 | Fast-forward | always stop; always go on | 3.2 |
| E58 | Log attribution | "P1:" prefix; colored prefix | 3.10 |
| E59 | Own action | mark only the partner | 3.10 |
| E60 | Inventory outside your turn | locked until your own turn | 3.10 |
| E61 | Shared random seed (lockstep) | lockstep with a shared PRNG | 4 |
| E62 | Errors on devices | only the system log (logcat) | 4 |
| E63 | Joining | hero choice right after joining | 3.10 |
| E64 | Automatic backup | only on floor change and pause (original) | 3.9 |
| E65 | Pathing in co-op | partner always an obstacle; stop at once. **History:** refined by E78, E80 | 3.2 |
| E66 | Orientation | only a banner on turn change | 3.10 |
| E67 | Test autopilot | tests only by mouse click scripts | 8 |
| E68 | Shared timeline | execute input at once | 3.2 |
| E69 | Input without effect | the turn passes to the partner | 3.2 |
| E70 | Setting a new target | only in your own turn | 3.2 |
| E71 | Ping | flash of light for 2 s | 3.10 |
| E72 | Chat and pointing | entries in the game menu | 3.10 |
| E73 | Game over | only a new game | 3.6, 3.9 |
| E74 | Partner info | only the HP bar | 3.10 |
| E75 | Menu | visible in game; local co-op in the menu | 3.10 |
| E76 | Test control | mouse click scripts | 8 |
| E77 | Going up | only the floor above as in the original | 3.5 |
| E78 | Partner in the way | wait up to 3 turns, then stop | 3.2 |
| E79 | Examining and starting bag | examine only in your own turn; bag only for hero 1 | 3.7, 3.10 |
| E80 | Camera and partner in the way | camera to the hero on every state; stop at once with a message | 3.2, 3.10 |
| E81 | Difficulty | only two sliders for strength and number | 3.8 |
| E82 | Pickaxe in co-op | one pickaxe for both | 3.11 |
| E83 | Online only | keep hot-seat; keep solo | 1, 3.9, 4 |
| E84 | First start | SPD's tutorial run | 8 |
| E85 | Play together with Bot | the bot as a second device over the network; only fixed rules | 4.1 |
| E86 | Long press on the wait button | rest until healed at once; now asks for the number of turns, resting is a button there | 8 |

### 7.2 Accepted proposals

Proposed during the design and accepted together on 2026-10-21; numbers were starting values to be tuned in
tests.

| No. | Topic | History | Section |
|---|---|---|---|
| E34 | Buff before the fight counts | – | 3.8 |
| E35 | Starting balance values | replaced by E52/E81 (monster HP ×2, boss HP ×1.75) | 3.8, 3.11 |
| E36 | Numbers for going down | until Dec. 2026: 3 turns and 30 % HP to revive | 3.5, 3.6 |
| E37 | Time stop in detail | – | 3.2 |
| E38 | Swapping places | – | 3.2 |
| E39 | Monster target switching | – | 3.4 |
| E40 | Goo | – | 3.5, 3.11 |
| E41 | Handing over | slider for stacks added on 2026-10-29 | 3.7 |
| E42 | Hot-seat controls | the camera switched heroes only on input, optional "pass the device" screen; obsolete since E83 | – |
| E43 | Badges and rankings | – | 3.9 |

## 8. Platform

The game targets Android (→ E7): minSdk 24 (Android 7.0), libGDX, permissions `INTERNET` and
`ACCESS_NETWORK_STATE`; online games also use a foreground service.

- **Build:** with Gradle on the PC (→ E8), see "Building" in `README.md`.
- **Development:** game logic is tested first with the desktop version, two instances against each other,
  driven through a debug interface on a local port (`tools/coop-test`, → E67, E76). Debug APKs go on the
  phone regularly; the final test runs on two Android devices.
- **Fork settings** (`build.gradle`): own name "Pixel Dungeon COOP", own package
  `com.ceddie.pixeldungeoncoop`, so it installs next to the original with its own saves. The
  `appVersionCode` continues SPD's numbering (932) and is never reset, otherwise SPD's compatibility logic
  for old versions fails; `appVersionName` is the fork's own version plus the SPD base, e.g.
  `0.1.0-spd4.0.3`. Own icon and title logo; the credits of the original stay (GPLv3).
- **First start:** welcome screen, then the main menu; no tutorial run (→ E84). All heroes are
  unlocked from the start.
- **Signing:** debug builds with the debug key; releases with an own release key that must be kept safe,
  because updates only install with the same key. F-Droid builds and signs its own version.
- Network thread, app lifecycle, foreground service and error reports: `docs/networking.md` (3.6, 5).

## 9. Code map

New code lives in the package `coop` (and `coop.net` for online play, see `docs/networking.md` 9); changes in
SPD's own classes are kept small and marked with "coop" comments. Texts: `messages/coop/coop.properties`
(English) and `coop_de.properties` (German).

| Class | Task |
|---|---|
| `Party` | the heroes, `acting()`, `local()` (hero shown on this device), `viewer()`, `nearest()`, `allDowned()` … |
| `CoopState` | state across turns, `sourceHero(src)`/`contextHero()` (who caused something), support (`onSupport`) |
| `BalanceParam`, `CoopBalance` | all balance values with presets (`docs/balancing.md`) and their use |
| `CoopRules` | stairs and floor change rules, ankh in co-op, waking up after an involuntary floor change, turn start, pending plans, repair of old saves |
| `CoopLevels` | placing the heroes, swapping with a hero who is down, taking the partner along on teleports |
| `CoopItems`, `WndGiveAmount` | "Hand over", with a slider for stacks |
| `CoopInput` | every game-changing input (cell, item, rest, search, talent, action button …); executed directly on the host, sent as an intent by the client |
| `CoopUI` | player names and colors, log attribution, turn change |
| `CoopOverlay` | on the map: reach until the partner's turn, action markers |
| `Downed`, `Exhausted`, `ReviveShield` | buffs for going down and reviving |
| `WndChooseFloor` | going up: choice of the target floor (E77) |
| `CoopAlchemy` | brewing and energizing for player 2, who sees the normal alchemy scene |
| `CoopSaves`, `SaveTransfer` | copy of the last save for "Load last save", copying slots, export/import of all saves |
| `BalanceLog` | balance log for evaluating games (`docs/balancing.md`) |
| `DebugLog`, `CrashReport`, `HangWatch` | diagnostics (`docs/networking.md` 5) |
| `bot.BotPartner`, `BotBrain`, `BotSight`, `BotNet`, `BotChat` | the bot as player 2 (4.1) |
| `DebugApi`, `AutoPilot` | desktop tests only (`tools/coop-test/README.md`) |

## 10. Implementation notes

Things that are not obvious from the rules above:

- **Turn start:** becoming ready again without time passing (an action failed at execution and cost no time)
  counts as the same turn (`Hero.turnStartTime`, `CoopRules.onTurnStart`), so it doesn't cut off the partner's
  walk. Queued input is checked in advance (`Hero.coopInputFails()`: no path, rooted, no key next to the door,
  enemy neither in reach nor reachable, stairs of a sealed boss floor), so input without effect keeps the
  player on turn (E69).
- **Log attribution:** log lines carry language-neutral markers instead of names (`CoopUI.logName`); every
  device shows the names in its language. Lines with "you/your" are attributed to the hero meant, also from
  buffs and enemy turns; messages after `spendAndNext()` belong to the actor whose `act()` is running
  (`Actor.actingActor()`). The debug log keeps a prefix.
- **Regeneration and hunger** only pause while a hero is down (in the original they stop for good when the hero
  dies); saves with stopped buffs are repaired on the hero's next turn (`CoopRules.resumeStoppedBuffs`).
- **Camera:** once the player moves the map by hand (`Camera.userMoved`), steps of the own hero don't pull it
  back; a tap on the own portrait, a floor change or a teleport do. A tap on the partner's portrait or the ping
  indicator counts as moving by hand.
- **Shared favor:** both heroes pay the blacksmith from the same favor; every purchase checks the price again
  when paying, because an open window shows the favor from when it opened.
- **Old saves:** all co-op readers tolerate missing fields. Saves without the marker `coop_pouches` give every
  partner without one a *Velvet Pouch* on loading (E79); a running blacksmith quest hands out missing pickaxes
  (`CoopRules.handOutPickaxes`, E82). Solo saves stay on disk but can't be continued (E83).
- **Saving:** "Save game" in the game menu (host only, easy games only) saves the current slot or copies the game into another
  slot (`CoopSaves.copySlot`); the copy stays unchanged while play continues in the current slot.
- **Save transfer:** title screen → Settings → data tab → "Transfer saves" (`WndSaveTransfer`, `SaveTransfer`). The export is a zip of
  all slots (also the autosaves `game100` and up, `game100-last`), `coop_notes/` and the `*.dat` files (rankings, badges, journal,
  bones) as one base64url text line with the prefix `PDCOOPSAVE1.` in a `.spdkoop` file, shared like an invite.
  Import only on the title screen and offline, after confirmation: slots in the export replace slots with the
  same number, others stay; settings are not transferred. Paths are checked (game data only, no `..`), files up
  to 32 MB (`SaveTransfer.MAX_BYTES`).
- **Moving from the old test builds:** they used the package `com.cedric.spdkoop`. `./gradlew -PlegacyPackage
  android:assembleDebug` builds an update of the old app that can export its saves. On the desktop the save
  folder moved from `.cedric/spd-koop` to `.ceddie/spd-koop`; the first start copies it
  (`DesktopLauncher.migrateSaves`, the old folder stays).
- **Test level "Tide cistern"** (`levels/TideLevel`, own branch `TideLevel.BRANCH`): an experimental level with
  tides and four own enemies, not part of the main game and only reachable through the debug interface
  (`testlevel`). Graphics come from `tools/tide-sprites`, its values are in `docs/balancing.md`.
- **Unreachable code:** the hot-seat branch of `CoopUI.onHeroReady` stays as a fallback but can't be reached
  since E83.
