# Sends commands to the debug API of a test instance (coop/DebugApi.java) and prints one answer line each.
# Usage: python3 -I api.py host|client "command" ["command" ...]
import socket
import sys

PORTS = {"host": 7101, "client": 7102}

with socket.create_connection(("127.0.0.1", PORTS[sys.argv[1]]), timeout=10) as s:
    f = s.makefile("rw", encoding="utf-8", newline="\n")
    for cmd in sys.argv[2:]:
        f.write(cmd + "\n")
        f.flush()
        print(f.readline().rstrip("\n"))
