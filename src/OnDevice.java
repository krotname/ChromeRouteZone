package io.github.krotname.splittimezone;

import android.os.Build;
import android.content.Context;
import io.github.muntashirakon.adb.AbsAdbConnectionManager;
import io.github.muntashirakon.adb.AdbStream;
import java.io.*;
import java.security.*;
import java.security.cert.Certificate;
import java.util.concurrent.*;

/** Always the current phone. There is no inbound listener or external command interface. */
final class OnDevice extends AbsAdbConnectionManager implements Chrome.Transport {
    private final KeyStore.PrivateKeyEntry entry;
    private static final ExecutorService pairing = Executors.newSingleThreadExecutor();
    private static final ScheduledThreadPoolExecutor deadlines = new ScheduledThreadPoolExecutor(1);
    static { deadlines.setRemoveOnCancelPolicy(true); }

    OnDevice(Context context,boolean create) throws Exception {
        entry = Identity.get(context,create);
        setApi(Build.VERSION.SDK_INT);
        setHostAddress(WirelessRules.LOOPBACK);
        setTimeout(6,TimeUnit.SECONDS);
        setThrowOnUnauthorised(true);
    }

    @Override protected PrivateKey getPrivateKey() { return entry.getPrivateKey(); }
    @Override protected Certificate getCertificate() { return entry.getCertificate(); }
    @Override protected String getDeviceName() { return "SplitTimeZone"; }

    // Only exception class names reach the UI. Exception messages may contain private data.
    static String reason(Throwable failure) {
        StringBuilder reason=new StringBuilder();
        for(int i=0;i<6 && failure!=null;i++,failure=failure.getCause()){
            if(reason.length()>0)reason.append(" / ");
            reason.append(failure.getClass().getSimpleName());
        }
        return reason.toString();
    }

    static boolean pairLocal(Context context,int port,String code) throws Exception {
        if (!WirelessRules.code(code)) return false;
        Future<Boolean> result = pairing.submit(() -> {
            try (OnDevice device = new OnDevice(context,true)) {
                return device.pair(WirelessRules.LOOPBACK,port,code);
            }
        });
        try { return result.get(20,TimeUnit.SECONDS); }
        finally { result.cancel(true); }
    }

    // Android's standard debugging transport handles the abstract socket. No TCP CDP port.
    @Override public Closeable open(Chrome target) throws Exception {
        AdbStream stream = openStream("localabstract:chrome_devtools_remote");
        target.in = new BufferedInputStream(stream.openInputStream());
        target.out = stream.openOutputStream();
        return () -> stream.close();
    }

    @Override public Future<?> deadline(Chrome target) {
        return deadlines.schedule(target::close,5,TimeUnit.SECONDS);
    }

    // Only the stable Chrome UID from PackageManager is used. No user input is passed to ADB.
    AdbStream observe(int uid) throws Exception {
        if (uid<10000 || uid>=100000) throw new IOException("profile");
        return openStream("exec:ip -4 neigh show; echo STZ_READY; exec cmd activity watch-uids");
    }

    String initialState(int uid) throws Exception {
        if (uid<10000 || uid>=100000) throw new IOException("profile");
        AdbStream snapshot = openStream("exec:cmd activity get-uid-state "+uid+"; sleep 1");
        try (BufferedReader r = new BufferedReader(new InputStreamReader(snapshot.openInputStream()))) {
            return r.readLine();
        } finally { snapshot.close(); }
    }
}
