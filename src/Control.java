package io.github.krotname.splittimezone;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/** Single operation per process. Holds no Activity while the UI is stopped. */
final class Control {
    interface Listener { void render(String result, boolean busy); }
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static Listener listener;
    private static String result = "";
    private static boolean busy;

    static void clear() { result = ""; }

    // Service callbacks and activity attachment are serialized on the main looper.
    static void wirelessChanged(String state) {
        if (busy) return;
        result = state;
        if (listener != null) listener.render(state, false);
    }

    static void attach(Listener view) {
        listener = view;
        view.render(WirelessService.started ? WirelessService.state : result, busy);
    }

    static void detach(Listener view) {
        if (listener == view) listener = null;
    }

    static void submit(Context app, String action, String names) {
        if (busy) return;
        busy = true;
        if (listener != null) listener.render("",true);
        new Thread(() -> {
            String response;
            try {
                response = transact(app,action,names);
            } catch (Exception | LinkageError e) {
                response = action.equals("status")?"root-unavailable":action.equals("pair")?"pair-error "+OnDevice.reason(e):"unknown";
            }
            String snapshot = response;
            main.post(() -> {
                result = snapshot;
                busy = false;
                if (listener != null) listener.render(snapshot,false);
            });
        },"configuration").start();
    }

    private static String transact(Context app, String action, String names) throws Exception {
        android.content.SharedPreferences prefs=app.getSharedPreferences("MainActivity",0);
        if (action.equals("pair")) {
            String[] parts=names.split(" ",-1);
            if (prefs.getBoolean("magisk",false) || parts.length!=2
                    || !OnDevice.pairLocal(app,WirelessRules.port(parts[0]),parts[1]))return "pair-error";
            return prefs.edit().putBoolean("paired",true).commit()?"paired":"pair-error";
        }
        if (!prefs.getBoolean("magisk",false) || WirelessService.started) return "stop-first";
        if (action.equals("status")) return run(app,action,"");
        String outcome = run(app,action,names);
        if (!outcome.isEmpty()) return outcome;
        prefs.edit().putBoolean("rootActive",!action.equals("disable")).commit();
        if (action.equals("apply")) {
            app.getSharedPreferences("MainActivity",0).edit().putString("domains",names).commit();
        }
        // The initial snapshot is written asynchronously. Only read, never replay a write.
        String status = run(app,"status","");
        if (!action.equals("disable") && ("starting".equals(status) || "stopped".equals(status))) {
            Thread.sleep(900);
            status = run(app,"status","");
        }
        return status;
    }

    private static String run(Context app, String action, String names) throws Exception {
        if (!action.matches("apply|resume|disable|status")) throw new IllegalArgumentException();
        String data = Base64.encodeToString(names.getBytes(StandardCharsets.UTF_8),Base64.NO_WRAP);
        Process p = new ProcessBuilder("su","-c","/system/bin/sh -s -- "+action+" '"+data+"'")
                .redirectErrorStream(true).start();
        try {
            // control.sh and its output are bounded below the pipe capacity.
            try (InputStream in=app.getAssets().open("control.sh"); OutputStream out=p.getOutputStream()) {
                in.transferTo(out);
            }
            if (!p.waitFor(25,TimeUnit.SECONDS)) return "timeout";
            try (InputStream in=p.getInputStream()) {
                String value = new String(in.readNBytes(2048),StandardCharsets.UTF_8).trim();
                if (p.exitValue()==0) return action.equals("status") ? value : "";
                if (action.equals("status")) return "root-unavailable";
                if (value.equals("managed")) return "managed";
                if (action.equals("apply") && p.exitValue()==3) return "wifi";
                if (action.equals("resume") && p.exitValue()==4) return "empty";
                return "unknown";
            }
        } finally {
            if (p.isAlive()) p.destroyForcibly();
        }
    }
}
