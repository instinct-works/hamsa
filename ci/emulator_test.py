#!/usr/bin/env python3
"""Drives a real Android emulator and proves the whole Hamsa flow with screenshots.

Requires: adb on PATH, two APKs in ./apk, and HAMSA_KEY / HAMSA_WIRE in the environment.
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

def make_key_and_wire():
    """Ephemeral test key + one sealed Arabic message, generated inside CI. No real key is used."""
    import base64
    import hashlib
    from cryptography.hazmat.primitives.ciphers.aead import AESGCM

    key = base64.urlsafe_b64encode(os.urandom(32)).decode().rstrip("=")
    k = hashlib.pbkdf2_hmac("sha256", key.encode("utf-8"), b"hamsa-v1-key-salt", 210000, 32)
    msg = "الرسالة دي متشفرة، ومحدش غيرنا يقدر يقراها"
    nonce = os.urandom(12)
    sealed = AESGCM(k).encrypt(nonce, msg.encode("utf-8"), None)
    wire = base64.urlsafe_b64encode(bytes([1]) + nonce + sealed).decode().rstrip("=")
    return key, wire


KEY = os.environ.get("HAMSA_KEY", "")
WIRE = os.environ.get("HAMSA_WIRE", "")
if not KEY or not WIRE:
    KEY, WIRE = make_key_and_wire()
OUT = "screenshots"
PKG = "com.instinctworks.hamsa"
CHAT = "com.instinctworks.testchat"
report = []


def log(*a):
    line = " ".join(str(x) for x in a)
    print(line, flush=True)
    report.append(line)


def sh(cmd, timeout=120):
    return subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=timeout)


def adb(args, timeout=120):
    return sh("adb " + args, timeout=timeout)


def shot(name):
    p = os.path.join(OUT, name)
    with open(p, "wb") as f:
        f.write(subprocess.run("adb exec-out screencap -p", shell=True, capture_output=True).stdout)
    log("shot", name, os.path.getsize(p), "bytes")


def clear_dialogs():
    """Emulators throw 'isn't responding' dialogs at boot; they swallow taps and dumps."""
    for _ in range(3):
        nodes = dump()
        hit = None
        for n in nodes:
            t = n["text"]
            if "isn't responding" in t or t == "Wait" or t == "Close app":
                hit = n
                break
        if not hit:
            return
        target = None
        for n in nodes:
            if n["text"] == "Wait":
                target = n
                break
        if target:
            log("dismissing dialog:", hit["text"])
            tap(target["cx"], target["cy"])
        else:
            adb("shell input keyevent 4")
        time.sleep(1.5)


def dump(tries=5):
    sh("rm -f /tmp/ui.xml")
    for _ in range(tries):
        r = sh("adb shell uiautomator dump /sdcard/ui.xml")
        if "dumped" in (r.stdout + r.stderr).lower():
            break
        time.sleep(1)
    sh("adb pull /sdcard/ui.xml /tmp/ui.xml")
    try:
        tree = ET.parse("/tmp/ui.xml")
    except Exception:
        return []
    out = []
    for n in tree.iter("node"):
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds", ""))
        if not m:
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        out.append({
            "text": n.get("text", ""),
            "rid": n.get("resource-id", ""),
            "cls": n.get("class", ""),
            "focused": n.get("focused", "false") == "true",
            "cx": (x1 + x2) // 2, "cy": (y1 + y2) // 2,
        })
    return out


def find(nodes, text=None, rid=None, cls=None):
    for n in nodes:
        if text is not None and n["text"] != text:
            continue
        if rid is not None and n["rid"] != rid:
            continue
        if cls is not None and n["cls"] != cls:
            continue
        return n
    return None


def wait_for(text=None, rid=None, cls=None, timeout=20):
    end = time.time() + timeout
    while time.time() < end:
        clear_dialogs()
        n = find(dump(), text=text, rid=rid, cls=cls)
        if n:
            return n
        time.sleep(1)
    return None


def tap(x, y):
    adb("shell input tap %d %d" % (x, y))


def tap_node(n, what=""):
    log("tap", what, n["cx"], n["cy"])
    tap(n["cx"], n["cy"])
    time.sleep(0.6)


def hide_ime():
    """Close the keyboard if it is up, so the next tap lands on the app, not on keys."""
    out = adb("shell dumpsys input_method").stdout
    if "mInputShown=true" in out:
        adb("shell input keyevent 4")
        time.sleep(0.8)


def type_text(s):
    """adb input is a stream of key events; long strings drop characters, so send it in pieces."""
    payload = s.replace(" ", "%s").replace("'", "")
    for i in range(0, len(payload), 10):
        adb("shell input text '%s'" % payload[i:i + 10])
        time.sleep(0.25)


def focus_field(rid, tries=4):
    """Tap a field and confirm it really took the focus before typing into it."""
    for i in range(tries):
        n = find(dump(), rid=rid)
        if n is None:
            time.sleep(1.5)
            continue
        if n["focused"]:
            return n
        tap_node(n, "field " + rid.split("/")[-1])
        time.sleep(1.2)
        n2 = find(dump(), rid=rid)
        if n2 and n2["focused"]:
            return n2
    return None


def field_text(rid):
    n = find(dump(), rid=rid)
    return n["text"] if n else ""


def screen():
    size = adb("shell wm size").stdout
    dens = adb("shell wm density").stdout
    w = int(re.search(r"(\d+)x(\d+)", size).group(1))
    h = int(re.search(r"(\d+)x(\d+)", size).group(2))
    d = int(re.search(r"(\d+)", dens.split(":")[-1]).group(1))
    return w, h, d


def dp(v, d):
    return int(round(v * d / 160.0))


def main():
    os.makedirs(OUT, exist_ok=True)
    log("test key length", len(KEY))

    time.sleep(10)
    # the emulator's launcher ANRs constantly under software rendering; hide those dialogs for good
    adb("shell settings put global hide_error_dialogs 1")
    adb("shell am force-stop com.google.android.apps.nexuslauncher")
    adb("shell pm disable-user --user 0 com.google.android.apps.nexuslauncher")
    adb("shell settings put secure anr_show_background 0")
    w, h, d = screen()
    log("screen", w, h, "density", d)
    log(adb("shell getprop ro.build.version.release").stdout.strip(), "API",
        adb("shell getprop ro.build.version.sdk").stdout.strip())

    log(adb("install -r apk/hamsa-1.2.apk").stdout.strip())
    log(adb("install -r apk/testchat.apk").stdout.strip())

    adb("shell appops set %s SYSTEM_ALERT_WINDOW allow" % PKG)
    adb("shell pm grant %s android.permission.POST_NOTIFICATIONS" % PKG)
    adb("shell settings put secure enabled_accessibility_services %s/%s.HamsaAccessibilityService"
        % (PKG, PKG))
    adb("shell settings put secure accessibility_enabled 1")
    time.sleep(3)
    log("accessibility:",
        adb("shell settings get secure enabled_accessibility_services").stdout.strip())

    # 1. the other app
    clear_dialogs()
    adb("shell am start -n %s/.ChatActivity" % CHAT)
    time.sleep(3)
    n = wait_for(rid=CHAT + ":id/chat_input")
    if n:
        tap_node(n, "chat input (focus it)")
    shot("01-test-chat-app.png")

    # 2. Hamsa setup screen
    adb("shell am start -n %s/.MainActivity" % PKG)
    time.sleep(4)
    clear_dialogs()
    shot("02-hamsa-setup.png")

    n = wait_for(rid=PKG + ":id/key_input")
    if not n:
        log("FAILED: key field not found")
        return 1
    n = focus_field(PKG + ":id/key_input")
    if not n:
        log("FAILED: key field never took focus")
        shot("dbg-key-focus.png")
        return 1
    type_text(KEY)
    time.sleep(1)
    got = field_text(PKG + ":id/key_input")
    log("key field holds", len(got), "chars; expected", len(KEY), "; equal:", got == KEY)
    shot("03-key-typed.png")
    hide_ime()

    hide_ime()
    n = find(dump(), text="احفظ المفتاح")
    if n:
        tap_node(n, "save key")
    time.sleep(1)
    hide_ime()
    shot("04-key-saved.png")

    hide_ime()
    n = find(dump(), text="افتح همسة")
    if not n:
        log("FAILED: start button not found")
        return 1
    tap_node(n, "start overlay")
    time.sleep(5)
    svc = adb("shell dumpsys activity services %s | grep -c OverlayService" % PKG).stdout.strip()
    log("overlay service entries on device:", svc)
    frames = adb("shell dumpsys window windows | grep -E 'Window #|mFrame=|Frames:' | grep -A2 %s" % PKG).stdout
    log("---- hamsa windows ----")
    log(frames.strip()[:1200])
    shot("05-bubble-over-chat.png")

    # 3. open the panel by tapping the bubble (position is fixed by the app)
    bx = dp(8 + 27, d)
    by = int(h * 0.42) + dp(27, d)
    log("bubble expected at", bx, by)
    tap(bx, by)
    time.sleep(2)
    shot("06-panel-over-chat.png")

    n = wait_for(rid=PKG + ":id/btn_action", timeout=8)
    if not n:
        log("panel did not open on the computed point, scanning down the bubble column")
        for y in range(by - 140, by + 260, 30):
            for x in (bx, bx + 30, bx + 60):
                tap(x, y)
                time.sleep(0.8)
                n = find(dump(), rid=PKG + ":id/btn_action")
                if n:
                    log("panel opened at", x, y)
                    break
            if n:
                break
    if not n:
        log("FAILED: overlay panel never opened")
        return 1
    shot("07-panel-open.png")

    # 4. write mode: type, seal, the sealed text goes into the chat's field
    type_text("meet me at the usual place")
    time.sleep(1)
    shot("08-typed-in-panel.png")
    tap_node(n, "seal button")
    time.sleep(2)
    shot("09-sealed-status.png")

    # 5. minimise the panel: the chat app's own field now holds the sealed text
    mini = find(dump(), text="—")
    if mini:
        tap_node(mini, "minimise")
        time.sleep(2)
    shot("10-sealed-text-in-chat-field.png")

    # 6. send it from the chat app itself
    n = find(dump(), rid=CHAT + ":id/chat_send")
    if n:
        tap_node(n, "chat send")
        time.sleep(1)
    shot("11-sent-in-chat.png")

    # 7. read mode: paste a sealed message, get the real words back
    tap(bx, by)
    time.sleep(2)
    nodes = dump()
    tab = find(nodes, text="أقرا")
    if tab:
        tap_node(tab, "read tab")
        time.sleep(1)
    inp = focus_field(PKG + ":id/input")
    if not inp:
        log("WARN: panel input did not report focus; typing anyway")
    type_text(WIRE)
    time.sleep(1)
    got = field_text(PKG + ":id/input")
    log("panel input holds", len(got), "chars; expected", len(WIRE), "; equal:", got == WIRE)
    shot("12-wire-pasted.png")
    act = find(dump(), rid=PKG + ":id/btn_action")
    if act:
        tap_node(act, "open button")
    time.sleep(2)
    shot("13-decrypted.png")

    # 8. what the app actually asked the system for
    perms = adb("shell dumpsys package %s | grep -i permission" % PKG).stdout
    log("---- declared permissions on device ----")
    log(perms)
    internet = [l for l in perms.splitlines() if "INTERNET" in l or "NETWORK" in l]
    log("network permissions found:", internet if internet else "NONE")
    log("accessibility enabled:",
        adb("shell settings get secure accessibility_enabled").stdout.strip())

    with open(os.path.join(OUT, "report.txt"), "w", encoding="utf-8") as f:
        f.write("\n".join(report))
    return 0


if __name__ == "__main__":
    sys.exit(main())
