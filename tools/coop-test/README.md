# Testing co-op on the desktop

Two desktop instances (host and client) on one PC, driven through the debug interface
(`core/.../coop/DebugApi.java`). Saves, settings and logs are in `build/coop-test/`.

```
tools/coop-test/coop-test.sh build            # build the jars (1 GB heap, the Gradle daemon is stopped afterwards)
tools/coop-test/coop-test.sh classpath        # write the classpath again (needed after a version change)
tools/coop-test/coop-test.sh start visible    # visible in the phone view (host left, client right); without "visible" on Xvfb :99
tools/coop-test/coop-test.sh newgame          # host, join, new game (host warrior, client mage)
tools/coop-test/coop-test.sh api host state
tools/coop-test/coop-test.sh api client "click Online-Spiel beitreten"
python3 -I tools/coop-test/play_level.py 15   # both heroes play the current floor up to the stairs (max. 15 min)
python3 -I -B tools/coop-test/decisions.py    # scenarios for the design decisions, table in build/coop-test/decisions.md
tools/coop-test/coop-test.sh shot             # screenshot to build/coop-test/shot.png
tools/coop-test/coop-test.sh log client 50
tools/coop-test/coop-test.sh stop
```

- The test instances run in German (`language` in their settings), so button labels in commands are German.
- `start` deletes the test saves (otherwise all slots are taken after six `newgame`), except with
  `KEEP_SAVES=1`. Settings are kept; a fresh settings file has the tutorial switched off.
- `stop` ends every process whose command line contains `DesktopLauncher`; run it as a command of its own, not
  inside a longer shell line that mentions that name, or it ends that shell too.
- `decisions.py` and `play_level.py` open a small window on the games' screen with a progress bar and
  "Pause"/"Continue" (`pause-window.sh`, needs `zenity`); paused, the scripts stop before their next step. Scripts
  report progress with `pause.progress(done, total, text)`.

## System properties

`start` passes further Java options to both instances, e.g. `coop-test.sh start -Dspd.coop.loss=10`.

| Property | Effect |
|---|---|
| `-Dspd.coop.debugport=PORT` | turns on the debug interface on `127.0.0.1:PORT` (set by the script: host 7101, client 7102) |
| `-Dspd.coop.speed=N` | animations and effects run N times faster, the logic waits less (the script uses 5, change with `SPEED=3 coop-test.sh start`; the scripts read the same variable) |
| `-Dspd.coop.loss=P`, `-Dspd.coop.delay=MS` | simulated packet loss in percent and delay |
| `-Dspd.coop.relayonly=true` | no direct connection, only relays |
| `-Dspd.coop.trace=true` | prints every packet sent with its content |
| `-Dspd.coop.autopilot=true` | test autopilot: plays the own hero through the normal input (debug builds only) |

Debug builds write network messages with `[COOP]` to stderr (size of every state, times for capturing and applying,
checksum mismatches with a path diff).

## Debug interface

One command per line, one answer line back; every connection gets its own thread, so a script can keep its
connection open. Only active with `-Dspd.coop.debugport`, never on Android.

| Command | Effect |
|---|---|
| `state` | scene, network, turn, heroes (position, HP, level, ready, actions), ping, partner's backpack, open windows |
| `buttons` | labels of all clickable buttons, windows first; equal labels numbered #0, #1 … |
| `click TEXT[#N]` | clicks the first (or N-th) button whose label contains TEXT |
| `tap CELL` / `rel DX DY` | taps a cell / relative to the own hero |
| `ping CELL` / `chat TEXT` | points at a cell / writes to the partner |
| `ff on\|off` / `resume` | fast-forward / the resume button |
| `bag` / `close` | opens the backpack / closes all windows like the back key |
| `info` | the own hero's surroundings: exit and distance, nearest enemy (in view / at all), item, unexplored cell, partner |
| `skip CELL` | leaves a target out of `info` for a minute (unreachable) |
| `hero N` / `world` | one hero in detail (HP, level, buffs, items) / depth, gold, energy, time, boss phase, all enemies |
| `lastlog [N]` | the last N game log lines, separated by " \| " |
| `item ID [ACTION]` | uses an item of the own hero like its menu does (also on the client) |
| `answer` / `rest` | answers the window in front like the autopilot / waits a turn |
| `sethp N HP`, `place N CELL`, `down N` | host only: a hero's HP / position (moves to a free cell) / knocks the hero down |
| `give N CLASS [QTY]`, `spawn CLASS CELL` | host only: an item (relative to `items`, e.g. `potions.PotionOfHealing`) / an enemy (relative to `actors.mobs`) |
| `timebubble N TURNS`, `clearmobs` | host only: time stop for TURNS turns like a swiftthistle under hero N / remove all enemies |
| `mobhp CELL HP [HT]`, `damage CELL DMG` | host only: an enemy's HP / a hit through its own `damage()` (bosses change phase) |
| `gold N`, `energy N`, `descend [DEPTH [BRANCH]]` | host only: gold / alchemy energy / both heroes one floor down or to the given depth (e.g. `descend 13 1` for the mine) |
| `testlevel` | host only: both heroes into the experimental test level "Tide cistern" |
| `balance [NAME]`, `ballog [KIND]` | balance values of the running game / last lines of the balance log |
| `wnd log` / `wnd balance` | opens the full game log / the difficulty window without going through a scene |
| `taplog` | a real tap on the game log through the input queue |
| `evstats` | client: events received per kind |
| `camera`, `shift DX DY` | where the camera looks and whether it was moved by hand / drag the map |
| `inscribe N GLYPH` | a glyph on hero N's armor (relative to `items.armor.glyphs`) |
| `freeze SECONDS` | stops drawing, to test the hang report |

## Playing a floor

`play_level.py` plays both heroes only through the interface: attack enemies in view, revive a knocked down partner,
pick up items, explore, then go to the exit. The host takes the stairs as soon as the client is close enough. Only a
summary is printed, every input is in `build/coop-test/play.log`.

## Notes for VMs

- Little memory: Gradle with 1 GB heap, the games with 450 MB. Don't build with Gradle while both instances run.
- `pgrep`/`pkill` can block on a hanging process; the script looks for processes through `/proc` with a timeout.
- Without `visible` the test needs `Xvfb` and `openbox`.
