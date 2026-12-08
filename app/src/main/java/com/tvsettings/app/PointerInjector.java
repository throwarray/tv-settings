package com.tvsettings.app;

import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.MotionEvent;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;

/**
 * The accessibility cursor's pointer, as a daemon of its own. Shizuku starts it once (app_process, this APK on the
 * classpath, setsid like remapd); after that it keeps running without Shizuku. It listens on a loopback port and
 * serves one client at a time, which must send the secret token first. It exits after a few idle minutes, and the app
 * starts it again when it needs it.
 *
 * It injects touch events the way `input motionevent` does, so presses, drags and swipes behave the same. One
 * command per line, one "ok" or "fail" back:
 *   D x y               press at x, y          M x y   move (the press stays down)
 *   U x y               release at x, y        C x y   press and release at x, y
 *   S x1 y1 x2 y2 ms    swipe, interpolated here
 *   X                   exit
 * Started as: PointerInjector serve PORT TOKEN
 */
public final class PointerInjector {
    private static final int INJECT_ASYNC = 0;
    private static final long FRAME_MS = 16;
    private static final long IDLE_MS = 5 * 60 * 1000L;
    private static final int AUTH_TIMEOUT_MS = 3000;
    private static final int READ_TIMEOUT_MS = 30000;

    private final Object inputManager;
    private final Method inject;
    private long downTime;

    private PointerInjector() throws Exception {
        Class<?> im = Class.forName("android.hardware.input.InputManager");
        inputManager = im.getMethod("getInstance").invoke(null);
        inject = im.getMethod("injectInputEvent", InputEvent.class, int.class);
    }

    private boolean send(int action, int x, int y) {
        long now = SystemClock.uptimeMillis();
        if (action == MotionEvent.ACTION_DOWN) downTime = now;
        // A touch needs its source: without SOURCE_TOUCHSCREEN the system drops the event, so the UI never sees the
        // press (movement alone still reaches the cursor). One finger, at x, y.
        MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[1];
        props[0] = new MotionEvent.PointerProperties();
        props[0].id = 0;
        props[0].toolType = MotionEvent.TOOL_TYPE_FINGER;
        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[1];
        coords[0] = new MotionEvent.PointerCoords();
        coords[0].x = x;
        coords[0].y = y;
        coords[0].pressure = 1f;
        coords[0].size = 1f;
        MotionEvent ev = MotionEvent.obtain(downTime, now, action, 1, props, coords, 0, 0, 1f, 1f, 0, 0,
                InputDevice.SOURCE_TOUCHSCREEN, 0);
        try {
            return Boolean.TRUE.equals(inject.invoke(inputManager, ev, INJECT_ASYNC));
        } catch (Exception e) {
            return false;
        } finally {
            ev.recycle();
        }
    }

    private boolean swipe(int x1, int y1, int x2, int y2, long ms) throws InterruptedException {
        if (!send(MotionEvent.ACTION_DOWN, x1, y1)) return false;
        int steps = (int) Math.max(2, ms / FRAME_MS);
        for (int i = 1; i <= steps; i++) {
            Thread.sleep(FRAME_MS);
            int x = x1 + (x2 - x1) * i / steps;
            int y = y1 + (y2 - y1) * i / steps;
            if (!send(MotionEvent.ACTION_MOVE, x, y)) {
                send(MotionEvent.ACTION_UP, x, y);
                return false;
            }
        }
        return send(MotionEvent.ACTION_UP, x2, y2);
    }

    private static boolean run(PointerInjector p, String[] t) throws Exception {
        switch (t[0]) {
            case "D": return p.send(MotionEvent.ACTION_DOWN, Integer.parseInt(t[1]), Integer.parseInt(t[2]));
            case "M": return p.send(MotionEvent.ACTION_MOVE, Integer.parseInt(t[1]), Integer.parseInt(t[2]));
            case "U": return p.send(MotionEvent.ACTION_UP, Integer.parseInt(t[1]), Integer.parseInt(t[2]));
            case "C": {
                int x = Integer.parseInt(t[1]);
                int y = Integer.parseInt(t[2]);
                return p.send(MotionEvent.ACTION_DOWN, x, y) && p.send(MotionEvent.ACTION_UP, x, y);
            }
            case "S": return p.swipe(Integer.parseInt(t[1]), Integer.parseInt(t[2]),
                    Integer.parseInt(t[3]), Integer.parseInt(t[4]), Long.parseLong(t[5]));
            default: return false;
        }
    }

    // Serves clients until asked to exit or idle for IDLE_MS
    private static void serve(PointerInjector p, int port, String token) throws Exception {
        ServerSocket server = new ServerSocket(port, 1, InetAddress.getByName("127.0.0.1"));
        server.setSoTimeout(30000);
        long last = SystemClock.uptimeMillis();
        while (SystemClock.uptimeMillis() - last < IDLE_MS) {
            Socket accepted;
            try {
                accepted = server.accept();
            } catch (SocketTimeoutException e) {
                continue;
            }
            last = SystemClock.uptimeMillis();
            try (Socket client = accepted) {
                client.setTcpNoDelay(true);
                client.setSoTimeout(AUTH_TIMEOUT_MS);
                BufferedReader in = new BufferedReader(new InputStreamReader(client.getInputStream()));
                PrintStream out = new PrintStream(client.getOutputStream(), true);
                if (!token.equals(in.readLine())) continue;   // not our app: drop it
                client.setSoTimeout(READ_TIMEOUT_MS);
                out.println("READY");
                while (true) {
                    String line;
                    try {
                        line = in.readLine();
                    } catch (SocketTimeoutException e) {
                        if (SystemClock.uptimeMillis() - last >= IDLE_MS) return;
                        continue;
                    }
                    if (line == null) break;
                    String trimmed = line.trim();
                    if (trimmed.isEmpty()) continue;
                    if (trimmed.equals("X")) return;
                    last = SystemClock.uptimeMillis();
                    boolean ok;
                    try {
                        ok = run(p, trimmed.split("\\s+"));
                    } catch (Exception e) {
                        ok = false;
                    }
                    out.println(ok ? "ok" : "fail");
                }
            } catch (IOException ignored) {
                // a client that went away or never sent the token: wait for the next one
            }
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 3 || !args[0].equals("serve")) return;
        serve(new PointerInjector(), Integer.parseInt(args[1]), args[2]);
    }
}
