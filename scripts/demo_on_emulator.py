#!/usr/bin/env python3
"""Walks the demo app on a running emulator or device and keeps what it saw.

It taps what a person would tap, by the text on the screen, and after every
step saves a screenshot and the screen's text to the output directory. A step
that cannot find its text is written to the report and the walk goes on, so
one run shows everything that is wrong. The exit code is 1 if a step failed.

    python3 scripts/demo_on_emulator.py app/build/outputs/apk/debug/app-debug.apk out [minutes] [true]

With minutes, the walk ends by waiting that long for a notification to this
app, shows it and taps it. With true after it, the shop, search and account
steps are left out: the app is started, notifications are allowed and the
walk waits.
"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

PACKAGE = "com.segmentify.segmentifysdk"
ACTIVITY = "com.segmentify.demo.DemoActivity"

out = Path(sys.argv[2])
out.mkdir(parents=True, exist_ok=True)
report = []
failed = []
step_no = 0


def adb(*args, timeout=60, binary=False):
    result = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
    return result.stdout if binary else result.stdout.decode(errors="replace")


def shell(command, timeout=60):
    return adb("shell", command, timeout=timeout)


def say(line):
    # The log of a public repository is public: a device's push token stays out of it.
    line = re.sub(r"[\w-]{15,}:APA91[\w-]+", "<the device's token>", line)
    print(line, flush=True)
    report.append(line)


def nodes():
    """The screen's nodes, or an empty list when the screen would not settle."""
    for _ in range(4):
        shell("uiautomator dump /sdcard/window.xml", timeout=40)
        text = adb("exec-out", "cat", "/sdcard/window.xml")
        if text.startswith("<?xml"):
            try:
                found = list(ET.fromstring(text).iter("node"))
            except ET.ParseError:
                found = None
            if found is not None:
                # A slow emulator's "X isn't responding" dialog covers the app: wait, as a person would.
                waits = [node for node in found if label(node) == "Wait"]
                if waits and any("isn't responding" in label(node) for node in found):
                    x, y = center(waits[0])
                    shell(f"input tap {x} {y}")
                    time.sleep(3)
                    continue
                return found
        time.sleep(2)
    return []


def center(node):
    left, top, right, bottom = map(int, re.findall(r"-?\d+", node.get("bounds")))
    return (left + right) // 2, (top + bottom) // 2


def label(node):
    return node.get("text") or node.get("content-desc") or ""


def find(pattern, wait=20):
    deadline = time.time() + wait
    while True:
        for node in nodes():
            if re.fullmatch(pattern, label(node)):
                return node
        if time.time() > deadline:
            return None
        time.sleep(1)


def keep(name, whole=False):
    """A screenshot and the text of the screen, under the step's number. The report gets the start of each text, or all of it."""
    global step_no
    step_no += 1
    stem = f"{step_no:02d}-{name}"
    (out / f"{stem}.png").write_bytes(adb("exec-out", "screencap", "-p", binary=True))
    texts = [label(node) for node in nodes() if label(node)]
    (out / f"{stem}.txt").write_text(re.sub(r"[\w-]{15,}:APA91[\w-]+", "<the device's token>", "\n".join(texts)) + "\n")
    if whole:
        say(f"[{stem}]\n" + "\n".join(texts))
    else:
        say(f"[{stem}] " + " | ".join(text.replace("\n", " ")[:80] for text in texts)[:1500])


def tap(pattern, wait=20, required=True, then=None):
    """Taps the text. With then, the tap is repeated until that text shows: a busy emulator drops taps."""
    for _ in range(3):
        node = find(pattern, wait)
        if node is None:
            break
        x, y = center(node)
        shell(f"input tap {x} {y}")
        time.sleep(2)
        if then is None or find(then, 8) is not None:
            return True
    if required:
        failed.append(pattern)
        say(f"FAILED: nothing on the screen reads {pattern!r}" if then is None else f"FAILED: tapping {pattern!r} did not lead to {then!r}")
    return False


def expect(pattern, what, wait=30):
    if find(pattern, wait) is None:
        failed.append(what)
        say(f"FAILED: {what} (nothing reads {pattern!r})")
        return False
    say(f"ok: {what}")
    return True


def type_into(field, text):
    """Types into the field with that label, again if the text did not arrive."""
    shown = text.replace("%s", " ")
    for _ in range(3):
        if not tap(field, required=False):
            break
        shell(f"input text '{text}'")
        time.sleep(2)
        if find(re.escape(shown), 5) is not None:
            return
    failed.append(f"typing into {field}")
    say(f"FAILED: could not type {shown!r} into {field!r}")


def hide_keyboard():
    if "mInputShown=true" in shell("dumpsys input_method"):
        shell("input keyevent KEYCODE_BACK")
        time.sleep(1)


def first_product():
    """A product card: the first text above an 'Add to basket'-less row is fragile, so take the first price."""
    for node in nodes():
        if re.search(r"\d[\d.,]*\s?(TL|₺|\$|€|USD|EUR|TRY)|(TL|₺|\$|€)\s?\d", label(node)):
            return node
    return None


def walk(push_minutes, push_only=False):
    say(adb("install", "-r", sys.argv[1], timeout=300).strip())
    # A freshly started emulator can lack a network for some seconds, and does not answer pings.
    time.sleep(20)
    shell("logcat -c")
    shell(f"am start -W -n {PACKAGE}/{ACTIVITY}")

    # Home
    expect("Vela Market", "the app starts and shows its title")
    expect("Clothing > Shirts", "the home page shows the categories")
    time.sleep(10)
    keep("home")
    if find("No recommendations came back.*", wait=0) is not None or find("Asking for the home page.*", wait=0) is not None:
        failed.append("home recommendations")
        say("FAILED: the home page shows no recommendation rows")

    if not push_only:
        # A product of the home page, added to the basket
        product = first_product()
        if product is not None:
            x, y = center(product)
            shell(f"input tap {x} {y}")
            time.sleep(8)
            keep("product")
            if tap("Add to basket"):
                keep("product-added")
            shell("input swipe 500 1700 500 500 400")
            time.sleep(2)
            keep("product-lower")
            tap("Back", required=False)
        else:
            failed.append("home products")
            say("FAILED: no product with a price on the home page")

        # Category
        # "Back" on the product page has returned to the home page. "Home" is not tapped: a category has that name too.
        if tap("Clothing > Shirts", then="Back"):
            time.sleep(8)
            keep("category")
            if first_product() is None:
                failed.append("category products")
                say("FAILED: no product with a price on the category screen")

        # Search
        if tap("Search", then="Search products"):
            time.sleep(4)
            keep("search-before-typing")
            type_into("Search products", "shirt")
            time.sleep(5)
            keep("search-as-you-type")
            hide_keyboard()
            if tap("See all results", required=False):
                time.sleep(6)
                keep("search-results")
                expect(r"\d+ results for .*", "the results page shows a result count", wait=10)

        # Basket and checkout
        if tap(r"Basket( \(\d+\))?"):
            time.sleep(3)
            keep("basket")
            if tap("Checkout", required=False):
                keep("checkout")
                tap("Continue to payment")
                keep("checkout-payment")
                tap("Place order")
                time.sleep(4)
                keep("order-placed")
                expect("Order number .*", "an order is placed", wait=10)
            else:
                failed.append("basket")
                say("FAILED: the basket has no Checkout button, so nothing was added to it")

        # Account
        if tap("Account", then="Coupons"):
            keep("account")
            type_into("E-mail", "ci-emulator@example.com")
            hide_keyboard()
            type_into(r"Full name \(to register\)", "Emulator%sRun")
            hide_keyboard()
            tap("Register")
            time.sleep(4)
            keep("account-registered")
            expect("Signed in", "registering signs the user in", wait=10)
            if tap("Consent and subscriptions", required=False):
                time.sleep(2)
                keep("consent")
                tap("Back")

    # Push
    if tap("Account", then="Coupons") and tap("Push notifications", then="Device token"):
        keep("push-before-permission")
        if tap("Allow notifications", required=False):
            tap("Allow", wait=10)
        # Firebase can refuse a freshly booted emulator ("AUTHENTICATION_FAILED") and does not try
        # again; the app asks for the token once, when it starts. So the app is started again.
        for attempt in range(4):
            deadline = time.time() + 60
            while time.time() < deadline and find("The device has no token yet.", wait=0) is not None:
                time.sleep(5)
            if find("The device has no token yet.", wait=0) is None or attempt == 3:
                break
            say(f"No token after start {attempt + 1}; starting the app again")
            time.sleep(60)
            shell(f"am force-stop {PACKAGE}")
            shell(f"am start -W -n {PACKAGE}/{ACTIVITY}")
            time.sleep(8)
            if not (tap("Account", then="Coupons") and tap("Push notifications", then="Device token")):
                break
        keep("push-after-permission", whole=True)
        if find("The device has no token yet.", wait=0) is not None:
            failed.append("push token")
            say("FAILED: Firebase gave the device no token, also after the app was started again three times")

    # Developer drawer
    if tap("Developer", then="Ids"):
        time.sleep(2)
        keep("developer")
        shell("input swipe 500 1700 500 500 400")
        time.sleep(1)
        keep("developer-requests")
        # What the first page view (the home page's) sent and what came back.
        views = [node for node in nodes() if label(node) == "PAGE_VIEW"]
        if views:
            x, y = center(views[-1])
            shell(f"input tap {x} {y}")
            time.sleep(2)
            for page in range(1, 5):
                keep(f"developer-home-page-view-{page}", whole=True)
                shell("input swipe 500 1700 500 700 400")
                time.sleep(1)
        shell("input keyevent KEYCODE_BACK")
        # One "back" can leave the sheet open, and an open sheet hides the screen a tapped notification opens.
        for _ in range(4):
            if find("Close sheet", wait=0) is None:
                break
            shell("input keyevent KEYCODE_BACK")
            time.sleep(1)
        keep("developer-closed")

    if push_minutes > 0:
        wait_for_push(push_minutes)


def wait_for_push(minutes):
    say(f"Waiting up to {minutes} minutes for a notification to {PACKAGE}")
    shell("input keyevent KEYCODE_HOME")
    deadline = time.time() + minutes * 60
    while time.time() < deadline:
        if f"pkg={PACKAGE}" in shell("dumpsys notification --noredact"):
            say("ok: a notification arrived")
            (out / "notification.txt").write_text(shell("dumpsys notification --noredact"))
            shell("cmd statusbar expand-notifications")
            time.sleep(3)
            keep("notification-shade")
            for node in nodes():
                if node.get("package") == "com.android.systemui" and label(node) and node.get("resource-id", "").endswith("title"):
                    x, y = center(node)
                    shell(f"input tap {x} {y}")
                    break
            time.sleep(8)
            keep("after-notification-tap", whole=True)
            if tap("Account", required=False) and tap("Push notifications", required=False):
                shell("input swipe 500 1500 500 600 400")
                keep("push-last-notification", whole=True)
            return
        time.sleep(10)
    failed.append("push delivery")
    say("FAILED: no notification arrived")


try:
    walk(int(sys.argv[3]) if len(sys.argv) > 3 and sys.argv[3] else 0, push_only=len(sys.argv) > 4 and sys.argv[4] == "true")
finally:
    (out / "logcat.txt").write_text(adb("logcat", "-d", "-v", "time", timeout=120))
    say("Device log, Firebase and the app:")
    for line in [line for line in (out / "logcat.txt").read_text().splitlines()
                 if re.search(r"Firebase|FCM|FIS_|Installations|GoogleApiManager|GmsClient|FATAL EXCEPTION|E/Segmentify|W/Segmentify", line)
                 and not re.search(r"AppsFilter|Verification of|HeartBeat|SharedPreferencesImpl", line)][:150]:
        say("  " + line[:400])
    crashes = [line for line in (out / "logcat.txt").read_text().splitlines() if "FATAL EXCEPTION" in line]
    if crashes:
        failed.append("crash")
        say(f"FAILED: the log has {len(crashes)} FATAL EXCEPTION line(s)")
    say("Failed steps: " + (", ".join(failed) if failed else "none"))
    (out / "report.txt").write_text("\n".join(report) + "\n")

sys.exit(1 if failed else 0)
