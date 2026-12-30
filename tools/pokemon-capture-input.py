"""One private X11 client input for the disposable capture fixture."""
import ctypes as C
import os
from pathlib import Path
import re
import subprocess as sp
import time


def throw_ball(client, xvfb, lab, game, xenv, verify, hold=0.15):
    return controlled_input(client, xvfb, lab, game, xenv, verify, key="1", button=3, hold=hold)


def controlled_input(client, xvfb, lab, game, xenv, verify, *, key=None, button=None,
                     position=None, screenshot=None, hold=0.15, right_shift=False):
    display = xenv["DISPLAY"]
    verify(display, xvfb, display, xenv)
    path = Path("/proc") / str(client.pid)
    actual_env = path.joinpath("environ").read_bytes().split(b"\0")
    assert ("DISPLAY=" + display).encode() in actual_env
    assert ("XAUTHORITY=" + xenv["XAUTHORITY"]).encode() in actual_env
    assert client.poll() is None and path.joinpath("cwd").readlink() == game
    assert game.parent == lab
    tree = sp.check_output(["xwininfo", "-display", display, "-root", "-tree"], env=xenv, text=True, timeout=5)
    windows = re.findall(r'^\s*(0x[0-9a-f]+) "(?:Minecraft|BigMonCraft)[^"]*"', tree, re.M)
    assert len(windows) == 1, "Expected one Minecraft window in private display"
    window = int(windows[0], 16)
    x11 = C.CDLL("libX11.so.6")
    xtest = C.CDLL("libXtst.so.6")
    x11.XOpenDisplay.argtypes = [C.c_char_p]
    x11.XOpenDisplay.restype = C.c_void_p
    x11.XSetInputFocus.argtypes = [C.c_void_p, C.c_ulong, C.c_int, C.c_ulong]
    x11.XGetInputFocus.argtypes = [C.c_void_p, C.POINTER(C.c_ulong), C.POINTER(C.c_int)]
    x11.XFlush.argtypes = x11.XCloseDisplay.argtypes = [C.c_void_p]
    xtest.XTestFakeMotionEvent.argtypes = [C.c_void_p, C.c_int, C.c_int, C.c_int, C.c_ulong]
    xtest.XTestFakeButtonEvent.argtypes = xtest.XTestFakeKeyEvent.argtypes = [
        C.c_void_p, C.c_uint, C.c_int, C.c_ulong]
    x11.XKeysymToKeycode.argtypes = [C.c_void_p, C.c_ulong]
    old_authority = os.environ.get("XAUTHORITY")
    try:
        os.environ["XAUTHORITY"] = xenv["XAUTHORITY"]
        d = x11.XOpenDisplay(display.encode())
    finally:
        if old_authority is None:
            os.environ.pop("XAUTHORITY", None)
        else:
            os.environ["XAUTHORITY"] = old_authority
    assert d
    shift = None
    try:
        x11.XSetInputFocus(d, window, 2, 0)
        x11.XFlush(d)
        time.sleep(.4)
        focus, revert = C.c_ulong(), C.c_int()
        x11.XGetInputFocus(d, C.byref(focus), C.byref(revert))
        assert focus.value == window
        if screenshot is not None:
            assert screenshot.parent == lab
            from PIL import ImageGrab
            try:
                os.environ["XAUTHORITY"] = xenv["XAUTHORITY"]
                ImageGrab.grab(xdisplay=display).save(screenshot)
            finally:
                if old_authority is None:
                    os.environ.pop("XAUTHORITY", None)
                else:
                    os.environ["XAUTHORITY"] = old_authority
            return
        if right_shift:
            # Raid Dens only exposes its overlay buttons while the cursor key is held.
            assert position is not None and key is None
            shift = x11.XKeysymToKeycode(d, 0xFFE2)  # XK_Shift_R
            assert shift
            xtest.XTestFakeKeyEvent(d, shift, 1, 0)
            x11.XFlush(d)
            time.sleep(.4)
        if position is not None:
            x, y = position
            assert 0 <= x < 960 and 0 <= y < 640
            xtest.XTestFakeMotionEvent(d, 0, x, y, 0)
            x11.XFlush(d)
            time.sleep(.2)
        if key is not None:
            keysym = x11.XKeysymToKeycode(d, ord(key))
            assert keysym
            xtest.XTestFakeKeyEvent(d, keysym, 1, 0)
            x11.XFlush(d)
            time.sleep(.1)
            xtest.XTestFakeKeyEvent(d, keysym, 0, 0)
            x11.XFlush(d)
            time.sleep(.3)
        if button is not None:
            xtest.XTestFakeButtonEvent(d, button, 1, 0)
            x11.XFlush(d)
            time.sleep(hold)
            xtest.XTestFakeButtonEvent(d, button, 0, 0)
            x11.XFlush(d)
    finally:
        if shift:
            xtest.XTestFakeKeyEvent(d, shift, 0, 0)
            x11.XFlush(d)
        x11.XCloseDisplay(d)
