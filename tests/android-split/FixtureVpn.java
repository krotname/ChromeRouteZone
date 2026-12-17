package org.example.splittimezone.lab;

import android.content.Intent;
import android.net.VpnService;
import android.os.*;
import java.io.IOException;

public final class FixtureVpn extends VpnService {
    private ParcelFileDescriptor device;
    private final Handler timer = new Handler(Looper.getMainLooper());

    final class Control extends Binder {
        void select(boolean page) throws Exception {
            close();
            // Only one test UID and one documentation address. No packet processing.
            device = new Builder().setSession("SplitTimeZone lab")
                .addAllowedApplication(page ? Page.PACKAGE : getPackageName())
                .addAddress(Page.ADDRESS, 32).addRoute("192.0.2.2", 32).establish();
            if (device == null) throw new IOException("VPN unavailable");
            timer.postDelayed(this::close, 6500);
        }
        void close() {
            timer.removeCallbacksAndMessages(null);
            if (device != null) {
                try { device.close(); } catch (IOException ignored) {}
                device = null;
            }
        }
    }

    private final Control control = new Control();
    public IBinder onBind(Intent intent) {
        return SERVICE_INTERFACE.equals(intent.getAction()) ? super.onBind(intent) : control;
    }
    public void onDestroy() {
        control.close();
        super.onDestroy();
    }
}
