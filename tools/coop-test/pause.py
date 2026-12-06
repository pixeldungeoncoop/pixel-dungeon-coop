# Pause button for the test scripts: a window (pause-window.sh, zenity) on the display the games run on.
# Usage: import pause; pause.start() once, pause.check() before every step, pause.progress(done, total, text)
# for the progress bar; the window closes at exit.
import atexit
import os
import signal
import subprocess
import time

HERE = os.path.dirname(os.path.abspath(__file__))
DATA = os.path.join(HERE, "..", "..", "build", "coop-test")
FLAG = os.path.join(DATA, "pause")
PROGRESS = os.path.join(DATA, "progress")
_proc = None


def start():
    global _proc
    try:
        display = open(os.path.join(DATA, "display")).read().strip()
    except OSError:
        return
    progress(0, 1, "Start")
    env = dict(os.environ, DISPLAY=display)
    try:
        _proc = subprocess.Popen(["bash", os.path.join(HERE, "pause-window.sh"), FLAG, PROGRESS], env=env,
                                 start_new_session=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    except OSError:
        return
    atexit.register(stop)


def stop():
    if _proc and _proc.poll() is None:
        os.killpg(_proc.pid, signal.SIGTERM)
    try:
        os.remove(FLAG)
    except OSError:
        pass


def progress(done, total, text=""):
    """Shows how far the test is: done of total steps, text below the bar."""
    pct = 100 if total <= 0 else max(0, min(100, int(100 * done / total)))
    try:
        with open(PROGRESS + ".tmp", "w", encoding="utf-8") as f:
            f.write(f"{pct}|{text}".replace("\n", " "))
        os.replace(PROGRESS + ".tmp", PROGRESS)
    except OSError:
        pass


def check():
    while os.path.exists(FLAG):
        time.sleep(0.2)
