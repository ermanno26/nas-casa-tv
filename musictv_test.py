#!/usr/bin/env python3
"""
musictv_test.py - Test automatico di riproduzione per Music TV (si collega al player dell'app via ADB).

Prima: apri Music TV sulla TV, fai partire una playlist o un album con almeno 4 brani e lascia suonare.
Poi, da PowerShell in C:\\platform-tools:
  py musictv_test.py 192.168.1.12            (controlla per 9 minuti)
  py musictv_test.py 192.168.1.12 12         (controlla per 12 minuti)
  py musictv_test.py 192.168.1.12 9 pl.u-xxxx  (prima avvia quella playlist/album/stazione)

Non tocca nessun tasto: guarda solo cosa fa il player. Segnala: brani suonati e per quanto, cambi brano
anticipati (salti), blocchi (il tempo non avanza), buffering, memoria, errori e riavvii del motore web.
Scrive il resoconto anche sul Desktop: musictv_test.txt
"""
import base64
import json
import os
import re
import socket
import struct
import subprocess
import sys
import time
import urllib.request

PKG = "it.music.tv.personal.v2"
ACT = PKG + "/com.megarohas.amtv.MainActivity"
PORT = 9333
STATE = {0: "none", 1: "loading", 2: "playing", 3: "paused", 4: "stopped", 5: "ended", 6: "seeking", 8: "waiting", 9: "stalled"}


def adb(*a):
    r = subprocess.run(["adb", *a], capture_output=True, text=True)
    return (r.stdout + r.stderr).replace("\r", "")


# ---- client WebSocket minimo (solo libreria standard) ----
class WS:
    def __init__(self, url):
        m = re.match(r"ws://([^/:]+):(\d+)(/.*)", url)
        host, port, path = m.group(1), int(m.group(2)), m.group(3)
        self.s = socket.create_connection((host, port), timeout=10)
        key = base64.b64encode(os.urandom(16)).decode()
        self.s.sendall(("GET %s HTTP/1.1\r\nHost: %s:%d\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                        "Sec-WebSocket-Key: %s\r\nSec-WebSocket-Version: 13\r\n\r\n" % (path, host, port, key)).encode())
        buf = b""
        while b"\r\n\r\n" not in buf:
            c = self.s.recv(4096)
            if not c:
                raise IOError("connessione chiusa")
            buf += c
        if b" 101 " not in buf.split(b"\r\n")[0]:
            raise IOError("handshake rifiutato: " + buf.split(b"\r\n")[0].decode(errors="replace"))
        self.rest = buf.split(b"\r\n\r\n", 1)[1]

    def _read(self, n):
        while len(self.rest) < n:
            c = self.s.recv(65536)
            if not c:
                raise IOError("connessione chiusa")
            self.rest += c
        out, self.rest = self.rest[:n], self.rest[n:]
        return out

    def send(self, text):
        data = text.encode()
        head = bytearray([0x81])
        n = len(data)
        if n < 126:
            head.append(0x80 | n)
        elif n < 65536:
            head += bytes([0x80 | 126]) + struct.pack(">H", n)
        else:
            head += bytes([0x80 | 127]) + struct.pack(">Q", n)
        mask = os.urandom(4)
        self.s.sendall(bytes(head) + mask + bytes(b ^ mask[i % 4] for i, b in enumerate(data)))

    def recv(self):
        msg = b""
        while True:
            b1, b2 = self._read(2)
            op, n = b1 & 0x0F, b2 & 0x7F
            if n == 126:
                n = struct.unpack(">H", self._read(2))[0]
            elif n == 127:
                n = struct.unpack(">Q", self._read(8))[0]
            payload = self._read(n)
            if op == 8:
                raise IOError("chiuso dal player")
            if op == 9:                       # ping -> pong
                mask = os.urandom(4)
                self.s.sendall(bytes([0x8A, 0x80 | len(payload)]) + mask + bytes(b ^ mask[i % 4] for i, b in enumerate(payload)))
                continue
            if op in (1, 0):
                msg += payload
                if b1 & 0x80:
                    return msg.decode(errors="replace")


SAMPLE = ("(()=>{const m=window.MusicKit&&MusicKit.getInstance&&MusicKit.getInstance();if(!m)return JSON.stringify({nomk:1});"
          "const n=m.nowPlayingItem,a=(n&&n.attributes)||{};return JSON.stringify({st:m.playbackState,t:m.currentPlaybackTime,"
          "d:m.currentPlaybackDuration,title:a.name||(n&&n.title)||null,artist:a.artistName||null,id:n&&n.id||null})})()")


def endpoint():
    mock = os.environ.get("MUSICTV_MOCK")
    if mock:
        return "http://" + mock
    pid = adb("shell", "pidof", PKG).strip().split()
    if not pid:
        sys.exit("Music TV non e' aperta sulla TV. Aprila, fai partire dei brani e rilancia.")
    unix = adb("shell", "cat", "/proc/net/unix")
    socks = sorted(set(re.findall(r"webview_devtools_remote_(\d+)", unix)))
    mine = [p for p in socks if p in pid] or socks
    if not mine:
        sys.exit("Non trovo il canale di diagnostica dell'app (riavvia Music TV e riprova).")
    adb("forward", "tcp:%d" % PORT, "localabstract:webview_devtools_remote_%s" % mine[0])
    return "http://127.0.0.1:%d" % PORT


def page_ws(base):
    pages = json.load(urllib.request.urlopen(base + "/json", timeout=10))
    for p in pages:
        if p.get("type") == "page" and "music.apple.com" in p.get("url", ""):
            return p["webSocketDebuggerUrl"].replace("localhost", "127.0.0.1")
    sys.exit("Non trovo la pagina di Apple Music nell'app (e' aperta e collegata?).")


def mem_pss():
    out = adb("shell", "dumpsys", "meminfo", PKG)
    m = re.search(r"TOTAL PSS:\s*([\d,\.]+)|TOTAL\s+(\d+)", out)
    if not m:
        return None
    return int((m.group(1) or m.group(2)).replace(",", "").replace(".", "")) // 1024


def main():
    if len(sys.argv) < 2:
        print(__doc__)
        return
    tv = sys.argv[1] if ":" in sys.argv[1] else sys.argv[1] + ":5555"
    minutes = float(sys.argv[2]) if len(sys.argv) > 2 else 9
    start = sys.argv[3] if len(sys.argv) > 3 else None
    if not os.environ.get("MUSICTV_MOCK"):
        print(adb("connect", tv).strip())
        if start:
            print("Avvio", start)
            adb("-s", tv, "shell", "am", "start", "-n", ACT, "--es", "play", start)
            time.sleep(20)
    base = endpoint()
    ws = WS(page_ws(base))
    mid = [0]

    def sample():
        mid[0] += 1
        ws.send(json.dumps({"id": mid[0], "method": "Runtime.evaluate",
                            "params": {"expression": SAMPLE, "returnByValue": True}}))
        while True:
            r = json.loads(ws.recv())
            if r.get("id") == mid[0]:
                v = r.get("result", {}).get("result", {}).get("value")
                return json.loads(v) if v else {"err": json.dumps(r)[:200]}

    log, events, tracks = [], [], []
    cur = None                      # brano corrente
    last_t, last_move = None, time.time()
    stall_open = False
    buf_since, buf_total, buf_count = None, 0.0, 0
    mem = []
    t0 = time.time()
    end = t0 + minutes * 60
    next_mem = t0
    print("Controllo per %.0f minuti... (non toccare nulla; Ctrl+C per fermare e vedere il resoconto)" % minutes)
    try:
        while time.time() < end:
            now = time.time()
            try:
                s = sample()
            except Exception as e:
                events.append("%5.0fs  connessione al player persa: %s" % (now - t0, e))
                break
            if s.get("nomk") or s.get("err"):
                events.append("%5.0fs  player non pronto (%s)" % (now - t0, s))
                time.sleep(2)
                continue
            st, t, d = s["st"], s.get("t") or 0.0, s.get("d") or 0.0
            key = s.get("id") or s.get("title")
            if key and (cur is None or cur["key"] != key):
                if cur is not None:
                    cur["end_t"] = cur["max_t"]
                    early = cur["dur"] and cur["max_t"] < cur["dur"] - 6
                    if early:
                        events.append("%5.0fs  CAMBIO ANTICIPATO: \"%s\" interrotto a %.0f s su %.0f s"
                                      % (now - t0, cur["title"], cur["max_t"], cur["dur"]))
                cur = {"key": key, "title": s.get("title"), "artist": s.get("artist"), "dur": d, "max_t": t, "since": now - t0}
                tracks.append(cur)
            if cur:
                cur["max_t"] = max(cur["max_t"], t)
                cur["dur"] = d or cur["dur"]
            # blocco: dovrebbe suonare ma il tempo non avanza
            if st == 2:
                if last_t is not None and abs(t - last_t) < 0.05:
                    if now - last_move > 8 and not stall_open:
                        stall_open = True
                        events.append("%5.0fs  BLOCCO: in riproduzione ma il tempo e' fermo a %.0f s (\"%s\")"
                                      % (now - t0, t, cur and cur["title"]))
                else:
                    last_move = now
                    if stall_open:
                        events.append("%5.0fs  ripartito dopo il blocco" % (now - t0))
                    stall_open = False
            else:
                last_move = now
            last_t = t
            # buffering
            if st in (1, 8, 9):
                if buf_since is None:
                    buf_since, buf_count = now, buf_count + 1
            elif buf_since is not None:
                dur = now - buf_since
                buf_total += dur
                if dur > 4:
                    events.append("%5.0fs  buffering di %.0f s (\"%s\")" % (now - t0, dur, cur and cur["title"]))
                buf_since = None
            if st in (3, 4, 5, 0) and now - t0 > 30:
                if not events or "fermo" not in events[-1]:
                    events.append("%5.0fs  riproduzione ferma (stato: %s)" % (now - t0, STATE.get(st, st)))
            log.append((now - t0, st, t))
            if now >= next_mem and not os.environ.get("MUSICTV_MOCK"):
                m = mem_pss()
                if m:
                    mem.append(m)
                next_mem = now + 60
            time.sleep(2)
    except KeyboardInterrupt:
        print("\nInterrotto.")
    # resoconto
    tot = time.time() - t0
    playing = sum(1 for _, st, _ in log if st == 2) * 2.0
    lines = ["RESOCONTO TEST MUSIC TV  (durata controllo %.0f s, in riproduzione ~%.0f s)" % (tot, playing), ""]
    lines.append("Brani visti: %d" % len(tracks))
    for i, tr in enumerate(tracks, 1):
        lines.append("  %d. %s - %s   suonato %.0f s su %.0f s" % (i, tr["artist"] or "?", tr["title"] or "?", tr["max_t"], tr["dur"] or 0))
    lines.append("")
    lines.append("Buffering: %d volte, %.0f s in totale" % (buf_count, buf_total))
    if mem:
        lines.append("Memoria dell'app (MB): inizio %d, fine %d, massimo %d" % (mem[0], mem[-1], max(mem)))
    rg = "" if os.environ.get("MUSICTV_MOCK") else adb("-s", tv, "logcat", "-d", "-t", "3000", "-s", "amtv:W", "chromium:E", "AndroidRuntime:E")
    crashes = len(re.findall(r"renderer gone|FATAL EXCEPTION", rg))
    lines.append("Riavvii del motore web / crash: %d" % crashes)
    lines.append("")
    lines.append("PROBLEMI RILEVATI:" if events else "Nessun problema rilevato.")
    lines += ["  " + e for e in events]
    full = [tr for tr in tracks[:-1] if tr["dur"] and tr["max_t"] >= tr["dur"] - 6]
    lines.append("")
    lines.append("Brani finiti per intero senza salti: %d" % len(full))
    text = "\n".join(lines)
    print("\n" + text)
    desk = os.path.join(os.path.expanduser("~"), "Desktop")
    path = os.path.join(desk if os.path.isdir(desk) else os.path.expanduser("~"), "musictv_test.txt")
    open(path, "w", encoding="utf-8").write(text)
    print("\nSalvato anche in:", path)


if __name__ == "__main__":
    main()
