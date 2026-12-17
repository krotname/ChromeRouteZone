package org.example.splittimezone.lab;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.net.*;
import android.os.*;

public final class Page extends Service {
    static final String PACKAGE = "org.example.splittimezone.lab.page";
    static final String ADDRESS = "192.0.2.1";

    // Each caller reads only its own Android default network.
    static int route(Context context) {
        ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
        Network current = cm.getActiveNetwork();
        NetworkCapabilities caps = cm.getNetworkCapabilities(current);
        if (caps == null) return -1;
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
            return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? 0 : -1;
        LinkProperties link = cm.getLinkProperties(current);
        if (link != null) {
            for (LinkAddress addr : link.getLinkAddresses())
                if (ADDRESS.equals(addr.getAddress().getHostAddress())) return 1;
        }
        return -1;
    }

    public IBinder onBind(Intent intent) {
        return new Binder() {
            @Override protected boolean onTransact(int code, Parcel in, Parcel out, int flags)
                    throws RemoteException {
                if (code != FIRST_CALL_TRANSACTION || out == null)
                    return super.onTransact(code, in, out, flags);
                out.writeInt(route(Page.this));
                return true;
            }
        };
    }

    static int read(IBinder service) throws RemoteException {
        Parcel in = Parcel.obtain(), out = Parcel.obtain();
        try {
            if (!service.transact(IBinder.FIRST_CALL_TRANSACTION, in, out, 0))
                throw new RemoteException("Probe unavailable");
            return out.readInt();
        } finally {
            in.recycle();
            out.recycle();
        }
    }
}
