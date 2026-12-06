# Checks the coop decisions of docs/coop-design.md (E1..E76) in a running test game, only through
# the debug API (coop/DebugApi.java). Start with: coop-test.sh start [visible] && coop-test.sh newgame
# Prints one line per decision, details go to build/coop-test/decisions.md.
# Usage: python3 -I decisions.py [E-numbers...]   (default: all scenarios)
import os
import re
import socket
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import pause  # noqa: E402

PORTS = {"host": 7101, "client": 7102}
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "build", "coop-test", "decisions.md")


class Api:
    def __init__(self, who):
        self.sock = socket.create_connection(("127.0.0.1", PORTS[who]), timeout=15)
        self.f = self.sock.makefile("rw", encoding="utf-8", newline="\n")

    def __call__(self, cmd):
        self.f.write(cmd + "\n")
        self.f.flush()
        return self.f.readline().rstrip("\n")


H = C = None
# the games run with -Dspd.coop.speed (coop-test.sh, default 3): pauses for animations shrink with it
SPEED = float(os.environ.get("SPEED", "5"))


def nap(seconds):
    pause.check()
    time.sleep(seconds / SPEED)


def do(cmd, timeout=10):
    """A set-up command on the host, repeated while the game is busy; returns its answer."""
    r = wait(lambda: (lambda a: a if not a.startswith("busy") else None)(H(cmd)), timeout)
    return r or "busy"


def idle(api):
    """Lets a turn pass, but strikes back at an enemy in sight instead of standing still."""
    enemy = fields(api("info")).get("enemy", "-")
    if enemy != "-":
        api(f"tap {enemy.split(':')[0]}")
    else:
        api("rest")


def fields(line):
    return dict(re.findall(r"(\w+)=(\S+)", line))


def hero(i):
    return fields(H(f"hero {i}"))


def wait(cond, timeout=15, step=0.1):
    end = time.time() + timeout
    while time.time() < end:
        pause.check()
        r = cond()
        if r:
            return r
        time.sleep(step)
    return None


def host_ready():
    """The host on turn: if the client is, it lets its turn pass."""
    def step():
        if hero(0).get("ready") == "true" and "windows=" not in H("state"):
            return True
        if re.search(r"\| h1 [^|]*ready=true", C("state")):
            idle(C)
            nap(0.5)
        return False
    return wait(step, 20)


def client_ready():
    return wait(lambda: re.search(r"\| h1 [^|]*ready=true", C("state")) and "windows=" not in C("state"))


def target(api):
    """A known, reachable cell a few steps away from the hero."""
    info = fields(api("info"))
    for k in ("unexplored", "heap", "exit"):
        if info.get(k, "-1") not in ("-1", "-"):
            return int(info[k])
    return None


def calm():
    """Back to a state where someone waits for input: windows closed, walks stopped (a tap on the own hero)."""
    for api in (H, C):
        api("close")
    # only the enemies a scenario spawns itself: after the stairs tests the heroes are deeper than level 1 allows
    do("clearmobs")
    # every scenario starts with full health, a revive with 10 % or 30 % must not decide the next one
    for i in (0, 1):
        h = hero(i)
        if h.get("downed") == "false" and "hp" in h:
            wait(lambda: H(f"sethp {i} {h['hp'].split('/')[1]}") == "ok", 10)
    for i, api in ((0, H), (1, C)):
        s = re.search(rf"\| h{i} [^|]*", H("state")).group(0)
        if "act=-" not in s:
            api(f"tap {fields(s)['pos']}")
    return wait(lambda: hero(0).get("ready") == "true" or hero(1).get("ready") == "true", 20)


def game_over():
    return "Lade letzten Spielstand" in H("buttons")


def take_turns(n):
    """Both players let n turns pass (rest), whoever is on turn."""
    for _ in range(n):
        if hero(0).get("ready") == "true":
            idle(H)
        elif re.search(r"\| h1 [^|]*ready=true", C("state")):
            idle(C)
        nap(0.6)


# ---- scenarios: each returns (ok, detail) ----

def e68_timeline():
    if not host_ready():
        return False, "host not on turn"
    t = target(H)
    H(f"tap {t}")
    h0 = wait(lambda: hero(0) if hero(0).get("ready") == "false" else None, 5)
    if not h0:
        return False, "host still ready after an input"
    if not client_ready():
        return False, "client not on turn after the host's input"
    before = hero(0)["pos"]
    tc = target(C)
    C(f"tap {tc}")
    moved = wait(lambda: hero(0)["pos"] != before, 10)
    return bool(moved), f"host target {t}, client target {tc}, host moved after the client's input: {bool(moved)}"


def e69_no_effect():
    calm()
    if not host_ready():
        return False, "host not on turn"
    H("tap 0")
    nap(0.5)
    s = hero(0)
    return s.get("ready") == "true", f"tap on unknown cell 0: host ready={s.get('ready')}"


def e70_replan():
    if not host_ready():
        return False, "host not on turn"
    a = target(H)
    H(f"tap {a}")
    if not client_ready():
        return False, "client not on turn"
    p = int(hero(0)["pos"])
    w = int(fields(H("state"))["w"])
    partner = int(hero(1)["pos"])
    # a neighbour cell which is neither the first target nor the partner (that would be a swap)
    b = next(c for c in (p + 1, p - 1, p + w, p - w) if c not in (a, partner))
    H(f"tap {b}")
    nap(0.8)
    act = re.search(r"h0 [^|]*act=(\S+)", H("state")).group(1)
    C(f"tap {target(C)}")
    return act.endswith(f"@{b}"), f"first target {a}, new target {b} in the partner's turn, action now {act}"


def e25_downed():
    calm()
    do("down 0")
    s = wait(lambda: hero(0) if hero(0).get("downed") == "true" else None, 5)
    if not s:
        return False, "host not downed"
    on = client_ready()
    return bool(on) and not game_over(), f"downed={s.get('downed')}, no game over: {not game_over()}, client keeps playing: {bool(on)}"


def e24_no_bleeding():
    take_turns(6)
    s = hero(0)
    return s.get("downed") == "true" and not game_over(), f"after 6 turns: still downed={s.get('downed')}, no game over: {not game_over()}"


def e36_revive():
    if hero(0).get("downed") != "true":
        calm()
        host_ready()
        do("down 0")
        wait(lambda: hero(0).get("downed") == "true", 5)
    ht = int(hero(0)["hp"].split("/")[1])
    revive(0)
    s = hero(0)
    hp = int(s["hp"].split("/")[0])
    want = round(ht * 0.10)
    ok = s.get("downed") == "false" and abs(hp - want) <= 1
    return ok, f"downed={s.get('downed')} hp={hp}/{ht}, expected about {want} (10 %)"


def e36_regen_after_revive():
    """Right after e36: the revived host heals over time again (regeneration used to stop for good)."""
    if hero(0).get("downed") != "false":
        return False, "host not revived"
    hp = int(hero(0)["hp"].split("/")[0])
    take_turns(60)
    after = int(hero(0)["hp"].split("/")[0])
    return after > hp and hero(0).get("downed") == "false", f"hp {hp} -> {after} after about 30 turns of the host"


def e28_floor_change_revives():
    calm()
    do("down 0")
    wait(lambda: hero(0).get("downed") == "true", 5)
    ht = int(hero(0)["hp"].split("/")[1])
    d = int(fields(H("world"))["depth"])
    wait(lambda: H("descend").startswith("ok"), 10)
    wait(lambda: fields(H("world")).get("depth") == str(d + 1) and "GameScene" in H("state"), 30)
    s = hero(0)
    hp = int(s["hp"].split("/")[0])
    want = max(1, round(ht * 0.10))
    return s.get("downed") == "false" and abs(hp - want) <= 1, f"after the floor change: downed={s.get('downed')} hp={hp}/{ht}, expected about {want} (10 %)"


def e27_stairs():
    calm()
    exit_cell = int(fields(H("info"))["exit"])
    d = fields(H("world"))["depth"]
    # partner far away: the stairs refuse
    wait(lambda: H(f"place 0 {exit_cell}").startswith("ok"), 10)
    far = int(fields(H("info"))["partnerExitDist"])
    host_ready()
    H(f"tap {exit_cell}")
    nap(2)
    # refused right away (E69): the host keeps the turn instead of waiting for the partner's choice
    stayed = fields(H("world")).get("depth") == d and hero(0).get("ready") == "true"
    # partner next to the stairs: they work
    placed = wait(lambda: (lambda r: r if r.startswith("ok") else None)(H(f"place 1 {exit_cell}")), 10)
    near = fields(H("info")).get("partnerExitDist")
    ready = host_ready()
    H(f"tap {exit_cell}")

    # shared timeline: the stairs wait for the client's choice
    def down():
        if fields(H("world")).get("depth") == str(int(d) + 1) and "GameScene" in H("state"):
            return True
        if re.search(r"\| h1 [^|]*ready=true", C("state")):
            idle(C)
        return False
    went = wait(down, 30)
    return stayed and bool(went), (f"partner {far} away: stayed and kept the turn={stayed}; partner placed ({placed}) {near} away, "
                                   f"host ready={bool(ready)}: went down={bool(went)}")


def e26_ankh():
    calm()
    host_ready()
    do("give 0 Ankh")
    do("down 0")
    wait(lambda: hero(0).get("alive") == "true" and "Ankh" not in hero(0).get("items", ""), 5)
    s = hero(0)
    w = H("world")
    ok = s.get("alive") == "true" and s.get("downed") == "false" and "Ankh" not in s.get("items", "")
    return ok, f"alive={s.get('alive')} downed={s.get('downed')} items={s.get('items')}"


def e73_game_over():
    calm()
    host_ready()
    do("down 0")
    wait(lambda: hero(0).get("downed") == "true", 5)
    wait(lambda: do("down 1").startswith("ok"), 15)
    over = wait(lambda: "Lade letzten Spielstand" in H("buttons") and "Wieder beitreten" in C("buttons"), 15)
    if not over:
        return False, "no game over buttons"
    C("click Wieder beitreten")
    wait(lambda: "net=CLIENT" in C("state") and "scene=GameScene" not in C("state"), 10)
    H("click Lade letzten Spielstand")
    back = wait(lambda: "scene=GameScene" in C("state") and "h1" in C("state") and hero(0).get("alive") == "true", 40)
    return bool(back), f"game over buttons on both, loaded and joined again: {bool(back)}"


# ---- group 2: combat, rewards, items ----

def world():
    return fields(H("world"))


def mobs():
    return re.findall(r"(\w+)@(\d+):(\d+)/(\d+):(\w+)", H("world"))


def together():
    """Both heroes standing next to each other, the host on turn."""
    calm()
    p0 = int(hero(0)["pos"])
    wait(lambda: H(f"place 1 {p0 + 1}").startswith("ok"), 10)
    return host_ready()


def fresh_mob(name="Rat"):
    p0 = int(hero(0)["pos"])
    before = {m[1] for m in mobs()}
    wait(lambda: H(f"spawn {name} {p0 - 1}").startswith("ok"), 10)
    for m in mobs():
        if m[0] == name and m[1] not in before:
            return m
    return None


def mob_at(cell):
    return [m for m in mobs() if m[1] == str(cell)]


def fight(cell, who=("host", "client"), seconds=30):
    """The given players attack the mob on cell until it's gone."""
    end = time.time() + seconds
    while time.time() < end:
        alive = [m for m in mobs() if m[1] == str(cell)]
        if not alive:
            return True
        if "host" in who and hero(0).get("ready") == "true":
            H(f"tap {cell}")
        elif "client" in who and re.search(r"\| h1 [^|]*ready=true", C("state")):
            C(f"tap {cell}")
        elif hero(0).get("ready") == "true":
            idle(H)
        elif re.search(r"\| h1 [^|]*ready=true", C("state")):
            idle(C)
        nap(0.5)
    return not [m for m in mobs() if m[1] == str(cell)]


def hit_by_client(cell, ht, seconds=20):
    """The client attacks until the mob on cell has lost health, the host only waits meanwhile."""
    end = time.time() + seconds
    while time.time() < end:
        cur = mob_at(cell)
        if not cur or int(cur[0][2]) < ht:
            return True
        if re.search(r"\| h1 [^|]*ready=true", C("state")):
            C(f"tap {cell}")
        elif hero(0).get("ready") == "true":
            H("rest")
        nap(0.5)
    return False


def revive(i, seconds=20):
    """The partner of hero i revives it: one tap on the lying hero, then the action runs by itself for its turn(s)."""
    me, api = (1, C) if i == 0 else (0, H)
    end = time.time() + seconds
    while time.time() < end and hero(i).get("downed") == "true":
        st = re.search(rf"\| h{me} [^|]*", H("state")).group(0)
        if "ready=true" in st:
            if fields(api("info")).get("enemy", "-") != "-":
                idle(api)
            elif "act=Revive" not in st:
                api(f"tap {hero(i)['pos']}")
        nap(0.5)
    return hero(i).get("downed") == "false"


def e9_shared_gold():
    together()
    do("gold 77")
    g = wait(lambda: fields(C("world")).get("gold") == "77", 10)
    # a weapon: it doesn't stack with another one, so it keeps its own id
    item = do("give 0 weapon.melee.Dagger").split()[-1]
    wait(lambda: f"#{item}" in hero(0).get("items", ""), 5)
    h0, h1 = hero(0).get("items", ""), hero(1).get("items", "")
    ok = bool(g) and f"#{item}" in h0 and f"#{item}" not in h1
    return ok, f"gold 77 on the client: {bool(g)}; new dagger #{item} only with hero 1 of 2: {ok} (h0 {h0}, h1 {h1})"


def e10_shared_energy():
    do("energy 5")
    e = wait(lambda: fields(C("world")).get("energy") == "5", 10)
    return bool(e), f"energy 5 on the client too: {bool(e)}"


def e52_strength():
    together()
    m = fresh_mob("Rat")
    return bool(m) and m[3] == "8", f"rat at 100 %: {m[2]}/{m[3]} HP (alone: 8)" if m else "no rat"


def e17_exp_both():
    together()
    m = fresh_mob("Rat")
    if not m:
        return False, "no rat"
    e0, e1 = int(hero(0)["exp"]), int(hero(1)["exp"])
    l0, l1 = hero(0)["lvl"], hero(1)["lvl"]
    cell = int(m[1])
    # enough health for both to hit it: the client first, then the host
    do(f"mobhp {cell} 30")
    hit_by_client(cell, 30)
    killed = fight(cell)
    wait(lambda: int(hero(1)["exp"]) != e1, 3)
    d0, d1 = int(hero(0)["exp"]) - e0, int(hero(1)["exp"]) - e1
    same_lvl = hero(0)["lvl"] == l0 and hero(1)["lvl"] == l1
    ok = killed and d0 == 1 and d1 == 1
    return ok or (killed and not same_lvl), f"rat killed together: {killed}, exp +{d0} / +{d1} (rat gives 1 at 100 %, E56)"


def e21_downed_gets_exp():
    together()
    m = fresh_mob("Rat")
    if not m:
        return False, "no rat"
    cell = int(m[1])
    # the client hits it once at least, then goes down
    hit_by_client(cell, int(m[3]))
    e1 = int(hero(1)["exp"])
    host_ready()
    do("down 1")
    killed = fight(cell, who=("host",))
    wait(lambda: int(hero(1)["exp"]) != e1, 3)
    d1 = int(hero(1)["exp"]) - e1
    # get the client up again for the next scenarios
    revive(1)
    return killed and d1 > 0, f"client hit the rat, then went down; host killed it: {killed}, client exp +{d1}"


def e38_swap():
    together()
    p0, p1 = hero(0)["pos"], hero(1)["pos"]
    H("rest")
    client_ready()
    C(f"tap {p0}")
    host_ready()
    H("rest")
    swapped = wait(lambda: hero(0)["pos"] == p1 and hero(1)["pos"] == p0, 10)
    return bool(swapped), f"client {p1} walks onto the host {p0}: swapped={bool(swapped)}"


def e41_give():
    together()
    item = do("give 0 potions.PotionOfHealing").split()[-1]
    weapon = re.search(r"WornShortswordx1#(\d+)", hero(0).get("items", ""))
    host_ready()
    H(f"item {item} GIVE")
    got = wait(lambda: f"#{item}" in hero(1).get("items", "") and f"#{item}" not in hero(0).get("items", ""), 10)
    kept = True
    if weapon:
        host_ready()
        H(f"item {weapon.group(1)} GIVE")
        nap(0.5)
        kept = f"#{weapon.group(1)}" in hero(0).get("items", "")
    return bool(got) and kept, f"potion handed over: {bool(got)}; equipped weapon stays: {kept}"


def e41_give_part():
    """A stack: the slider window chooses how many, half by default, "-" takes one away."""
    together()
    item = do("give 0 weapon.missiles.darts.Dart 10").split()[-1]
    host_ready()
    H(f"item {item} GIVE")
    shown = wait(lambda: "WndGiveAmount" in H("state"), 5)
    H("click -")
    H("click bergeben") if "bergeben" in H("buttons") else H("click hand over")
    count = lambda i: sum(int(n) for n in re.findall(r"(?:^|,)Dartx(\d+)#", hero(i).get("items", "")))
    split = wait(lambda: count(1) == 4 and count(0) == 6, 10)
    return bool(shown) and bool(split), f"window {bool(shown)}; host keeps {count(0)}, partner gets {count(1)} (expected 6/4)"


def e75_menu():
    calm()
    H("click MenuButton")
    hb = H("buttons")
    C("click MenuButton")
    cb = C("buttons")
    H("close")
    C("close")
    ok = "Gegner im Koop" not in hb and "Chat" not in hb.split("|")[0:6] and "Koop-Debug" in hb and "Koop-Debug" in cb
    return ok, f"host menu: {hb.split('| Button')[0]}; client menu: {cb.split('| Button')[0]}"


def e71_ping():
    calm()
    if not host_ready():
        return False, "host not on turn"
    p0 = int(hero(0)["pos"])
    C(f"ping {p0}")
    seen = wait(lambda: fields(H("state")).get("ping") == str(p0), 5)
    jump = "PingIndicator" in H("buttons")
    H("rest")
    gone = wait(lambda: fields(H("state")).get("ping") == "-1", 10)
    return bool(seen) and jump and bool(gone), f"client pings in the host's turn: host sees it {bool(seen)}, jump button {jump}, gone after the host's turn {bool(gone)}"


def e74_bag():
    calm()
    C("bag")
    shown = wait(lambda: fields(H("state")).get("partnerBag") == "true", 5)
    C("close")
    hidden = wait(lambda: fields(H("state")).get("partnerBag") == "false", 5)
    return bool(shown) and bool(hidden), f"client's backpack open/closed seen by the host: {bool(shown)}/{bool(hidden)}"


# ---- group 3: teleports, time stop, fast forward, saving ----

def width():
    return int(fields(H("state"))["w"])


def dist(a, b):
    w = width()
    return max(abs(a % w - b % w), abs(a // w - b // w))


def read(i, scroll):
    """Gives hero i a scroll and reads it through the normal item input of that player."""
    item = do(f"give {i} scrolls.{scroll}").split()[-1]
    (host_ready if i == 0 else client_ready)()
    return (H if i == 0 else C)(f"item {item} READ")


def e44_teleport_same_floor():
    together()
    p0 = hero(0)["pos"]
    read(0, "ScrollOfTeleportation")
    moved = wait(lambda: hero(0)["pos"] != p0, 10)
    near = dist(int(hero(0)["pos"]), int(hero(1)["pos"])) <= 1
    # the partner far away: it stays where it is
    exit_cell = int(fields(H("info"))["exit"])
    do(f"place 1 {exit_cell}")
    p1 = hero(1)["pos"]
    p0 = hero(0)["pos"]
    read(0, "ScrollOfTeleportation")
    wait(lambda: hero(0)["pos"] != p0, 10)
    stayed = hero(1)["pos"] == p1
    return bool(moved) and near and stayed, f"next to it: came along {near}; far away: stayed {stayed}"


def e45_teleport_floors():
    calm()
    d = int(world()["depth"])
    if d < 2:
        do("descend")
        wait(lambda: world().get("depth") == str(d + 1) and "GameScene" in H("state"), 30)
        d += 1
    # blocked while a hero is lying
    host_ready()
    do("down 1")
    read(0, "exotic.ScrollOfPassage")
    nap(1)
    blocked = world().get("depth") == str(d)
    revive(1)
    # the partner comes along from far away
    calm()
    exit_cell = int(fields(H("info"))["exit"])
    do(f"place 1 {exit_cell}")
    read(0, "exotic.ScrollOfPassage")
    went = wait(lambda: world().get("depth") == str(d - 1) and "GameScene" in H("state")
                and "GameScene" in C("state"), 60)
    near = bool(went) and dist(int(hero(0)["pos"]), int(hero(1)["pos"])) <= 2
    return blocked and near, (f"blocked while downed: {blocked}; partner taken along to depth {d - 1}: {bool(went)} "
                              f"(now depth {world().get('depth')}), next to the reader: {near}")


def e23_time_stop():
    together()
    now = world()["time"]
    do("timebubble 0 4")
    for api, ready in ((H, host_ready), (C, client_ready), (H, host_ready), (C, client_ready)):
        ready()
        api("rest")
        nap(0.5)
    frozen = world()["time"] == now
    # the bubble is used up by both heroes' turns: time goes on again
    for _ in range(3):
        host_ready()
        H("rest")
        client_ready()
        C("rest")
    moving = wait(lambda: world()["time"] != now, 10)
    return frozen and bool(moving), f"4 turns of both heroes in the time bubble: time stood still {frozen}; afterwards it goes on {bool(moving)}"


def e57_fast_forward():
    together()
    C("ff off")
    host_ready()
    H(f"tap {hero(0)['pos']}")  # the host waits a turn (tap on itself)
    client_ready()
    target_cell = target(C)
    C(f"tap {target_cell}")
    # the host's next turn cuts the long walk off
    host_ready()
    paused = wait(lambda: re.search(r"h1 [^|]*last=Move", H("state")), 10)
    C("ff on")
    H("rest")
    resumed = wait(lambda: re.search(r"h1 [^|]*act=Move", H("state")), 10)
    C("ff off")
    calm()
    return bool(paused) and bool(resumed), f"walk paused at the partner's turn: {bool(paused)}; fast forward switched on: goes on by itself {bool(resumed)}"


def e64_autosave():
    calm()
    saves = os.path.join(os.path.dirname(OUT), "host", ".ceddie", "spd-koop")
    files = [os.path.join(saves, d, "game.dat") for d in os.listdir(saves) if d.startswith("game") and "-" not in d]
    files = [f for f in files if os.path.exists(f)]
    if not files:
        return False, "no save"
    f = max(files, key=os.path.getmtime)
    before = os.path.getmtime(f)
    saved = wait(lambda: os.path.getmtime(f) > before, 40)
    return bool(saved), f"{os.path.basename(os.path.dirname(f))}/game.dat saved again within 40 s of real time: {bool(saved)}"


def e77_choose_floor():
    """Stairs up on depth 4: a window offers floors 3, 2 and 1, both heroes arrive at the stairs down of 2."""
    calm()
    if int(world()["depth"]) < 4:
        do("descend 4")
        if not wait(lambda: world().get("depth") == "4" and "GameScene" in H("state") and "GameScene" in C("state"), 60):
            return False, f"depth 4 not reached (depth {world().get('depth')})"
        calm()
    d = int(world()["depth"])
    entrance = int(fields(H("info"))["entrance"])
    do(f"place 0 {entrance}")
    do(f"place 1 {entrance + 1}")
    host_ready()
    H(f"tap {entrance}")

    # shared timeline: the client chooses first (it rests), then the host's step onto the stairs is carried out
    def window():
        if "WndChooseFloor" in H("state"):
            return True
        if re.search(r"\| h1 [^|]*ready=true", C("state")):
            C("rest")
        return False
    shown = wait(window, 15)
    options = H("buttons")
    H("click 2")
    went = wait(lambda: world().get("depth") == "2" and "GameScene" in H("state") and "GameScene" in C("state"), 60)
    at_exit = bool(went) and dist(int(hero(0)["pos"]), int(fields(H("info"))["exit"])) <= 1
    return bool(shown) and bool(went) and at_exit, (f"window on depth {d}: {bool(shown)} ({options[:60]}); "
                                                   f"chose 2: depth {world().get('depth')}, at its stairs down {at_exit}")


# ---- group 4: bosses ----

def boss():
    return world().get("boss")


def tengu():
    return next((int(m[1]) for m in mobs() if m[0] == "Tengu"), None)


def e29_tengu_pause():
    calm()
    do("descend 10")
    if not wait(lambda: world().get("depth") == "10" and "GameScene" in H("state") and "GameScene" in C("state"), 60):
        return False, f"depth 10 not reached (depth {world().get('depth')})"
    do("clearmobs")
    # both heroes into tengu's cell: phase 1 starts
    do("place 0 936")
    do("place 1 940")
    if not wait(lambda: boss() == "FIGHT_START" and tengu() is not None, 10):
        return False, f"phase 1 did not start (boss {boss()})"
    t = tengu()
    ht = int(next(m[3] for m in mobs() if m[0] == "Tengu"))
    do(f"mobhp {t} {ht // 2 + 1} {ht}")
    do(f"damage {t} 1")
    if not wait(lambda: boss() == "FIGHT_PAUSE" and tengu() is None, 10):
        return False, f"tengu did not leave at half health (boss {boss()})"
    # one hero at the top of the hallway: tengu waits, and says so once
    hints = lambda: len(re.findall(r"Tengu (wartet|waits)", H("lastlog 20")))
    do("place 0 234")
    hinted = wait(lambda: hints() == 1, 5)
    do("place 0 266")
    nap(1)
    once = hints() == 1
    waiting = boss() == "FIGHT_PAUSE"
    # the partner three cells below the doorway, where it used to be too far down
    do("place 1 330")
    arena = wait(lambda: boss() == "FIGHT_ARENA" and tengu() is not None, 10)
    return bool(hinted) and once and waiting and bool(arena), (
        f"one hero up: tengu waits {waiting}, hint {bool(hinted)} (once {once}); "
        f"partner below the doorway: arena {bool(arena)}")


SCENARIOS = [
    ("E3/E68", "Gemeinsame Zeitachse", e68_timeline),
    ("E69", "Eingaben ohne Wirkung", e69_no_effect),
    ("E70", "Ziel neu setzen", e70_replan),
    ("E5/E25", "Niedergestreckt, Partner spielt weiter", e25_downed),
    ("E24", "Kein Ausbluten", e24_no_bleeding),
    ("E36", "Wiederbeleben gibt 10 %", e36_revive),
    ("E36", "Regeneration nach dem Wiederbeleben", e36_regen_after_revive),
    ("E28", "Etagenwechsel richtet Liegende mit 10 % auf", e28_floor_change_revives),
    ("E27", "Treppe nur gemeinsam", e27_stairs),
    ("E9", "Gold geteilt, Inventar getrennt", e9_shared_gold),
    ("E10", "Energie geteilt", e10_shared_energy),
    ("E52", "Gegnerstärke 100 % wie allein", e52_strength),
    ("E17/E56", "Volle Erfahrung für beide Beteiligten", e17_exp_both),
    ("E21", "Niedergestreckter Beteiligter bekommt Erfahrung", e21_downed_gets_exp),
    ("E38", "Platztausch", e38_swap),
    ("E32/E41", "Übergeben, ausgerüstet nicht", e41_give),
    ("E41", "Übergeben eines Teilstapels", e41_give_part),
    ("E75", "Menü", e75_menu),
    ("E71", "Ping", e71_ping),
    ("E74", "Rucksack des Partners", e74_bag),
    ("E44", "Teleport auf derselben Ebene", e44_teleport_same_floor),
    ("E45", "Teleport über Ebenen", e45_teleport_floors),
    ("E23/E37", "Zeitstopp für beide", e23_time_stop),
    ("E57", "Schnellvorlauf", e57_fast_forward),
    ("E64", "Automatische Sicherung", e64_autosave),
    ("E77", "Treppe hinauf zu einer beliebigen Ebene", e77_choose_floor),
    # the ankh leaves the host with "lost inventory", new items wouldn't show up in later scenarios
    ("E26", "Ankh im Koop", e26_ankh),
    ("E73", "Game Over und letzter Spielstand", e73_game_over),
    # leaves the game in the fight against tengu on depth 10, so it comes last
    ("E29", "Tengu: Phasenwechsel erst mit beiden Helden", e29_tengu_pause),
]


def main():
    global H, C
    H, C = Api("host"), Api("client")
    pause.start()
    only = set(sys.argv[1:])
    lines = ["| Entscheidung | Thema | Ergebnis | Details |", "|---|---|---|---|"]
    passed = 0
    run = [s for s in SCENARIOS if not only or any(o in s[0].split("/") for o in only)]
    for n, (code, name, fn) in enumerate(run):
        pause.progress(n, len(run), f"{n + 1}/{len(run)}: {code} {name} ({passed} bestanden)")
        pause.check()
        try:
            ok, detail = fn()
        except Exception as e:
            ok, detail = False, f"error: {e!r}"
        passed += ok
        print(f"{code}: {'ok' if ok else 'FAIL'}", flush=True)
        lines.append(f"| {code} | {name} | {'bestanden' if ok else 'NICHT bestanden'} | {detail} |")
        # after each scenario, so an aborted run keeps what it found
        with open(OUT, "w", encoding="utf-8") as f:
            f.write("\n".join(lines) + "\n")
    pause.progress(1, 1, f"fertig: {passed}/{len(run)} bestanden")
    print(f"{passed}/{len(run)} passed, details: {OUT}")
    return 0 if passed == len(run) else 1


if __name__ == "__main__":
    sys.exit(main())
