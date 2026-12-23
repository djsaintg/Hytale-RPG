#!/usr/bin/env python3
"""Headless Hytale test: start the server in ./run with the plugin, wait for a marker line, stop.

Usage: python3 -I -u tools/hytale_test.py <hytale_game_dir> [--selftest] [--pos X,Y,Z] [--wait SECONDS] [--xmx 3G]
Prints plugin lines, warnings/errors and SELFTEST output; the full log goes to run/test.log.
"""
import queue, re, subprocess, sys, threading, time

game = sys.argv[1]
selftest = "--selftest" in sys.argv
wait = int(sys.argv[sys.argv.index("--wait") + 1]) if "--wait" in sys.argv else 240
xmx = sys.argv[sys.argv.index("--xmx") + 1] if "--xmx" in sys.argv else "3G"
pos = sys.argv[sys.argv.index("--pos") + 1] if "--pos" in sys.argv else None
cmd = ["java", f"-Xmx{xmx}"] + (["-Dhytalerpg.selftest=1"] if selftest else []) + ([f"-Dhytalerpg.selftest.pos={pos}"] if pos else []) + [
    "-jar", f"{game}/Server/HytaleServer.jar", "--assets", f"{game}/Assets.zip", "--auth-mode", "offline", "--disable-sentry"]
p = subprocess.Popen(cmd, cwd="run", stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, bufsize=1)
q = queue.Queue()
threading.Thread(target=lambda: [q.put(l) for l in p.stdout], daemon=True).start()
ansi = re.compile(r"\x1b\[[0-9;]*m")
interesting = re.compile(r"HytaleRPG|Hytale RPG|SELFTEST|Rpg_|Town build|Fairford|Endless|SEVERE|ERROR|Exception", re.I)
end, done = time.time() + wait, False
with open("run/test.log", "w") as log:
    while time.time() < end and p.poll() is None:
        try:
            line = ansi.sub("", q.get(timeout=1)).rstrip()
        except queue.Empty:
            continue
        log.write(line + "\n")
        if interesting.search(line) and "Reallocate" not in line and "Missing interaction" not in line:
            print(line[:300], flush=True)
        if "SELFTEST DONE" in line or (not selftest and "Enabled plugin HytaleRPG" in line):
            done = True
            break
if p.poll() is None:
    p.stdin.write("stop\n")
    p.stdin.flush()
    try:
        p.wait(timeout=60)
    except subprocess.TimeoutExpired:
        p.kill()
print("== finished" if done else "== timed out waiting for the marker", flush=True)
