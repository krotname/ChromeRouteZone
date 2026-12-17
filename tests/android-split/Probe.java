package org.example.splittimezone.lab;

import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.VpnService;
import android.os.*;
import android.widget.Button;
import io.github.krotname.splittimezone.RoutePolicy;
import java.util.*;

public final class Probe extends Activity implements ServiceConnection {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final RoutePolicy rules = new RoutePolicy(1, List.of("A"),
        Collections.singletonList(new String[]{"work.example.org", "A"}));
    private IBinder page;
    private FixtureVpn.Control control;
    private Button result;
    private boolean boundPage, boundVpn, finished;
    private int step;
    private long deadline;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        result = new Button(this);
        result.setAllCaps(false);
        result.setText("Test a split VPN on two lab apps only.\nStart");
        setContentView(result);
        result.setOnClickListener(v -> {
            v.setEnabled(false);
            if (getPackageManager().checkSignatures(getPackageName(), Page.PACKAGE)
                    != PackageManager.SIGNATURE_MATCH || Page.route(this) != 0) {
                stop("Need the matching page APK and Wi-Fi without VPN");
                return;
            }
            Intent ask = VpnService.prepare(this);
            if (ask != null) startActivityForResult(ask, 1);
            else bindApps();
        });
    }

    @Override protected void onActivityResult(int code, int outcome, Intent data) {
        super.onActivityResult(code, outcome, data);
        if (code == 1 && outcome == RESULT_OK) bindApps();
        else stop("VPN permission unavailable");
    }

    private void bindApps() {
        result.setText("Probe / page\n");
        handler.postDelayed(() -> stop("Bind timeout"), 5000);
        Intent peer = new Intent().setClassName(Page.PACKAGE, Page.class.getName());
        boundPage = bindService(peer, this, BIND_AUTO_CREATE);
        boundVpn = bindService(new Intent(this, FixtureVpn.class), this, BIND_AUTO_CREATE);
        if (!boundPage || !boundVpn) stop("Cannot bind to both test apps");
    }

    public void onServiceConnected(ComponentName name, IBinder service) {
        if (finished) return;
        if (name.getPackageName().equals(Page.PACKAGE)) page = service;
        else control = (FixtureVpn.Control) service;
        if (page == null || control == null) return;
        handler.removeCallbacksAndMessages(null);
        deadline = SystemClock.elapsedRealtime() + 4500;
        observe();
    }

    public void onServiceDisconnected(ComponentName name) { stop("Service disconnected"); }

    private void observe() {
        if (finished) return;
        try {
            int first = Page.route(this), second = Page.read(page);
            if (first != (step == 1 ? 1 : 0) || second != (step == 3 ? 1 : 0)) {
                if (SystemClock.elapsedRealtime() >= deadline)
                    stop("Timeout at " + step + " observed " + first + " / " + second);
                else handler.postDelayed(this::observe, 150);
                return;
            }
            String path = first == second ? "unknown" : "conflict";
            RoutePolicy.Decision decision = rules.decide("work.example.org", step,
                Map.of("A", new RoutePolicy.Evidence(step, 0, path, "America/New_York")));
            String expected = first == second ? "unconfirmed" : "conflict";
            if (!decision.reason.equals(expected) || !decision.zone.equals("SYSTEM")) {
                stop("Unexpected policy decision");
                return;
            }
            result.append((first == 1 ? "VPN" : "Wi-Fi") + " / "
                + (second == 1 ? "VPN" : "Wi-Fi") + " " + decision.reason + " SYSTEM\n");
            if (++step == 5) {
                stop("PASS");
                return;
            }
            if (step % 2 == 0) control.close();
            else control.select(step == 3);
            deadline = SystemClock.elapsedRealtime() + 4500;
            handler.postDelayed(this::observe, 500);
        } catch (Exception e) {
            stop("Error " + e.getClass().getSimpleName());
        }
    }

    private void stop(String message) {
        if (finished) return;
        finished = true;
        handler.removeCallbacksAndMessages(null);
        if (control != null) control.close();
        // Both binds use this ServiceConnection. Android unregisters it once.
        if (boundPage || boundVpn) unbindService(this);
        result.append(message);
    }

    @Override public void onStop() {
        if (boundPage || boundVpn) stop("Interrupted");
        super.onStop();
    }
    @Override public void onDestroy() {
        stop("Closed");
        super.onDestroy();
    }
}
