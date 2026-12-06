# Plays both heroes through the current level and down the stairs, only through the debug API
# (coop/DebugApi.java). Each hero: fight enemies in sight, revive a downed partner, pick up items,
# explore, then go to the exit and wait there until the partner is close enough for the stairs.
# Prints a summary only, every input goes to build/coop-test/play.log.
# Usage: python3 -I play_level.py [max_minutes]
import re
import socket
import sys
import os
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import pause  # noqa: E402

LOG = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "build", "coop-test", "play.log")

PORTS = {"host": 7101, "client": 7102}
STAIRS_DISTANCE = 2


class Api:
    def __init__(self, who):
        self.who = who
        self.sock = socket.create_connection(("127.0.0.1", PORTS[who]), timeout=10)
        self.f = self.sock.makefile("rw", encoding="utf-8", newline="\n")

    def __call__(self, cmd):
        self.f.write(cmd + "\n")
        self.f.flush()
        return self.f.readline().rstrip("\n")


def fields(line):
    return dict(re.findall(r"(\w+)=(\S+)", line))


def my_hero(state):
    me = fields(state).get("me")
    m = re.search(r"\| h" + str(me) + r" [^|]*", state)
    return fields(m.group(0)) if m else {}


def choose(info, who):
    """The cell to tap and why, or None to wait a turn."""
    if info.get("partnerDowned") == "true":
        return int(info["partner"]), "revive"
    if info["enemy"] != "-":
        return int(info["enemy"].split(":")[0]), "fight " + info["enemy"].split(":")[2]
    if info["heap"] != "-1":
        return int(info["heap"]), "item"
    if info["unexplored"] != "-1":
        return int(info["unexplored"]), "explore"
    exit_cell = int(info["exit"])
    exit_dist = int(info["exitDist"])
    if exit_cell < 0 or exit_dist < 0:
        return None, "no way to the exit"
    # the host takes the stairs, the client only comes close enough and waits
    if who == "client":
        return (exit_cell, "exit") if exit_dist > STAIRS_DISTANCE else (None, "wait at exit")
    if exit_dist > 0 and (exit_dist > 1 or int(info["partnerExitDist"]) <= STAIRS_DISTANCE):
        return exit_cell, "exit"
    if int(info["partnerExitDist"]) <= STAIRS_DISTANCE:
        return exit_cell, "stairs"
    return None, "wait for partner"


def main():
    minutes = float(sys.argv[1]) if len(sys.argv) > 1 else 15
    api = {w: Api(w) for w in PORTS}
    pause.start()
    start_depth = int(fields(api["host"]("state")).get("depth", 0))
    log = open(LOG, "w", encoding="utf-8")
    log.write(f"start depth {start_depth}\n")
    counts = {}
    last = {w: None for w in PORTS}
    same = {w: 0 for w in PORTS}
    actions = 0
    end = time.time() + minutes * 60
    while time.time() < end:
        done = True
        left = int(end - time.time())
        pause.progress(minutes * 60 - left, minutes * 60, f"Ebene {start_depth}, {actions} Eingaben, noch {left // 60}:{left % 60:02d} min")
        pause.check()
        for w in PORTS:
            state = api[w]("state")
            f = fields(state)
            if "scene=GameScene" not in state or "depth" not in f:
                done = False
                continue
            if int(f["depth"]) == start_depth:
                done = False
            else:
                continue
            if "windows=" in state:
                # back instead of the first button: a chasm asks whether to jump, a prompt can be skipped
                log.write(f"{w}: close {state.split('windows=')[1]}\n")
                api[w]("close")
                continue
            hero = my_hero(state)
            if hero.get("ready") != "true":
                continue
            info = fields(api[w]("info"))
            if not info:
                continue
            cell, why = choose(info, w)
            # the same position, target and enemy health several times: the target is out of reach
            key = (info["pos"], info["hp"], info["enemy"], cell, why)
            same[w] = same[w] + 1 if key == last[w] else 0
            last[w] = key
            if cell is None:
                api[w]("rest")
            elif same[w] >= 4:
                api[w](f"skip {cell}")
                why += " (stuck, skipped)"
            else:
                api[w](f"tap {cell}")
            actions += 1
            kind = why.split(" ")[0]
            counts[kind] = counts.get(kind, 0) + 1
            log.write(f"{w}: pos {info['pos']} hp {info['hp']} -> {cell} {why}\n")
            log.flush()
        if done:
            print(f"both heroes on depth {start_depth + 1} after {actions} inputs {counts}")
            return 0
        time.sleep(0.4 / float(os.environ.get("SPEED", "5")))
    print(f"time is up after {actions} inputs {counts}, log: {LOG}")
    return 1


if __name__ == "__main__":
    sys.exit(main())
