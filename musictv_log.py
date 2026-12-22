#!/usr/bin/env python3
"""
musictv_log.py - Raccoglie dalla TV il log di Music TV e uno screenshot, cosi' me li puoi mandare.

Uso (da PowerShell, in C:\\platform-tools):
  py musictv_log.py 192.168.1.11
Crea sul Desktop: musictv_log.txt e musictv_schermo.png
"""
import os
import subprocess
import sys

PKG = "it.music.tv.personal.v2"


def run(args, binary=False):
    r = subprocess.run(["adb", *args], capture_output=True)
    return r.stdout if binary else (r.stdout + r.stderr).decode("utf-8", "replace").replace("\r", "")


def main():
    if len(sys.argv) < 2:
        print(__doc__)
        return
    tv = sys.argv[1] if ":" in sys.argv[1] else sys.argv[1] + ":5555"
    run(["connect", tv])
    desk = os.path.join(os.path.expanduser("~"), "Desktop")
    if not os.path.isdir(desk):
        desk = os.path.expanduser("~")
    out = []
    out.append("== info ==")
    out.append(run(["-s", tv, "shell", "getprop", "ro.build.version.release"]).strip() + " (Android)")
    out.append(run(["-s", tv, "shell", "wm", "size"]).strip())
    out.append(run(["-s", tv, "shell", "wm", "density"]).strip())
    out.append(run(["-s", tv, "shell", "dumpsys", "package", "com.google.android.webview"]).split("versionName=")[1].split()[0]
               if "versionName=" in run(["-s", tv, "shell", "dumpsys", "package", "com.google.android.webview"]) else "WebView: ?")
    out.append(run(["-s", tv, "shell", "dumpsys", "meminfo", PKG]).strip()[:1500])
    out.append("== log (amtv, chromium, errori) ==")
    out.append(run(["-s", tv, "logcat", "-d", "-t", "1500", "-s", "amtv:I", "chromium:W", "AndroidRuntime:E"]))
    p = os.path.join(desk, "musictv_log.txt")
    open(p, "w", encoding="utf-8").write("\n".join(out))
    png = run(["-s", tv, "exec-out", "screencap", "-p"], binary=True)
    q = os.path.join(desk, "musictv_schermo.png")
    open(q, "wb").write(png)
    print("Fatto. Mandami questi due file dal Desktop:")
    print(" ", p)
    print(" ", q)


main()
