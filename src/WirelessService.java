package io.github.krotname.splittimezone;

import android.app.*;
import android.content.*;
import android.net.*;
import android.net.nsd.*;
import android.os.*;
import android.util.AtomicFile;
import io.github.muntashirakon.adb.AdbStream;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Owner-started service. All state transitions except the ADB reader run on the main looper. */
public final class WirelessService extends Service {
    private static final String CHANNEL = "wireless";
    static volatile String state = "stopped";
    static volatile boolean started;

    private void publish(String value) {
        if (state.equals(value)) return;
        state=value;
        Control.wirelessChanged(value);
    }
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newCachedThreadPool();
    private ConnectivityManager cm;
    private NsdManager nsd;
    private SharedPreferences prefs;
    private Network network;
    private Network setupNetwork;
    private String gateway = "";
    private String pending;
    private int requestedPort;
    private int generation;
    private boolean retried;
    private boolean stopped;
    private Attempt current;
    private NsdManager.DiscoveryListener discovery;

    private final ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback(){
        public void onAvailable(Network n){ inspect(); }
        public void onLost(Network n){ if(n.equals(network)) reset("away"); }
        public void onLinkPropertiesChanged(Network n,LinkProperties p){ inspect(); }
        public void onCapabilitiesChanged(Network n,NetworkCapabilities c){ inspect(); }
    };

    static String gateway(ConnectivityManager cm, Network n){
        if(n==null) return "";
        NetworkCapabilities c=cm.getNetworkCapabilities(n);
        LinkProperties p=cm.getLinkProperties(n);
        if(c==null || p==null || !c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                || c.hasTransport(NetworkCapabilities.TRANSPORT_VPN) || !"wlan0".equals(p.getInterfaceName())) return "";
        for(RouteInfo route:p.getRoutes()) {
            if(route.isDefaultRoute() && route.hasGateway() && route.getGateway() instanceof Inet4Address)
                return route.getGateway().getHostAddress();
        }
        return "";
    }

    // Android restricts service dumps to privileged diagnostics. Never include hosts or keys.
    @Override protected void dump(FileDescriptor fd,PrintWriter out,String[] args) {
        Attempt a=current;
        Zone z=a==null?null:a.zone;
        out.println("connected="+(a!=null && a.ready)+" active="+(z!=null && z.gate.active()));
        if(z!=null)out.println("scans="+z.cycle+" checks="+z.requests+" geo="+z.exit.status
            +" matches="+z.matches+" at="+z.lastMatchCycle+" changed="+z.changed.get()
            +" reset="+z.reset.get()+" last="+z.lastStep+" failure="+z.lastFailure);
    }

    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onCreate(){
        super.onCreate();
        cm=getSystemService(ConnectivityManager.class);
        nsd=getSystemService(NsdManager.class);
        prefs=getSharedPreferences("MainActivity",0);
        boolean ru=getResources().getConfiguration().getLocales().get(0).getLanguage().equals("ru");
        NotificationManager manager=getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,"SplitTimeZone",NotificationManager.IMPORTANCE_LOW));
        PendingIntent open=PendingIntent.getActivity(this,1,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop=PendingIntent.getService(this,2,new Intent(this,WirelessService.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE);
        startForeground(18,new Notification.Builder(this,CHANNEL)
            .setSmallIcon(getApplicationInfo().icon).setContentTitle("SplitTimeZone")
            .setContentText(ru?"Правила Chrome в домашней сети":"Chrome rules on home Wi-Fi")
            .setContentIntent(open).setOngoing(true)
            .addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,ru?"Остановить":"Stop",stop).build()).build());
        cm.registerDefaultNetworkCallback(callback,main);
        started=true;
    }

    @Override public int onStartCommand(Intent intent,int flags,int id){
        if(intent==null || "stop".equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        reset("starting");
        pending=intent.getStringExtra("domains");
        setupNetwork=pending==null ? null : cm.getActiveNetwork();
        requestedPort=intent.getIntExtra("port",0);
        inspect();
        return START_NOT_STICKY;
    }

    @Override public void onDestroy(){
        stopped=true;
        cm.unregisterNetworkCallback(callback);
        reset("stopped");
        started=false;
        io.shutdown();
        super.onDestroy();
    }

    private void reset(String status){
        generation++;
        stopDiscovery();
        if(current!=null){ current.cancel(); current=null; }
        network=null;
        gateway="";
        publish(status);
    }

    private void inspect(){
        if(stopped) return;
        Network n=cm.getActiveNetwork();
        String ip=gateway(cm,n);
        if(ip.isEmpty() || (pending!=null && !n.equals(setupNetwork))){
            if(pending!=null) { pending=null; setupNetwork=null; }
            NetworkCapabilities caps=n==null?null:cm.getNetworkCapabilities(n);
            reset(caps!=null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)?"vpn":"away");return;
        }
        if(n.equals(network) && ip.equals(gateway))return;
        reset("connecting");
        retried=false;
        network=n;
        gateway=ip;
        if(pending==null && !prefs.getString("home","").startsWith(ip+" ")) {publish("away");return;}
        int port=requestedPort;
        requestedPort=0;
        if(port>0) begin(port);
        else discover();
    }

    private void stopDiscovery(){
        NsdManager.DiscoveryListener d=discovery;
        discovery=null;
        if(d!=null)try{nsd.stopServiceDiscovery(d);}catch(RuntimeException ignored){}
    }

    // Discovery is bounded and only follows a network event or an explicit resume.
    private void discover(){
        stopDiscovery();
        publish("connecting");
        final int epoch=generation;
        discovery=new NsdManager.DiscoveryListener(){
            public void onDiscoveryStarted(String s){}
            public void onDiscoveryStopped(String s){}
            public void onStopDiscoveryFailed(String s,int e){}
            public void onServiceLost(NsdServiceInfo i){}
            public void onStartDiscoveryFailed(String s,int e){
                main.post(()->{if(discovery==this){stopDiscovery();publish("port");}});
            }
            public void onServiceFound(NsdServiceInfo i){
                main.post(()->{
                    if(discovery!=this || generation!=epoch)return;
                    NsdManager.DiscoveryListener owner=this;
                    try{
                        nsd.resolveService(i,new NsdManager.ResolveListener(){
                            public void onResolveFailed(NsdServiceInfo ignored,int error){}
                            public void onServiceResolved(NsdServiceInfo info){
                                main.post(()->{
                                    if(discovery!=owner || generation!=epoch)return;
                                    LinkProperties props=cm.getLinkProperties(network);
                                    InetAddress addr=info.getHost();
                                    if(props==null || addr==null || props.getLinkAddresses().stream()
                                            .noneMatch(a->addr.equals(a.getAddress())))return;
                                    int port=info.getPort();
                                    if(port<1024 || port>65535)return;
                                    stopDiscovery();
                                    begin(port);
                                });
                            }
                        });
                    }catch(RuntimeException ignored){}
                });
            }
        };
        try{nsd.discoverServices("_adb-tls-connect._tcp.",NsdManager.PROTOCOL_DNS_SD,discovery);}
        catch(RuntimeException e){stopDiscovery();publish("port");return;}
        NsdManager.DiscoveryListener active=discovery;
        main.postDelayed(()->{if(discovery==active){stopDiscovery();publish("port");}},20000);
    }

    private void begin(int port){
        Attempt a=new Attempt(port,network,gateway,pending);
        current=a;
        io.execute(a);
        main.postDelayed(()->{
            if(current==a && !a.ready) { current=null; a.cancel();publish("port"); }
        },16000);
    }

    private class Attempt implements Runnable {
        final int port;
        final Network wifi;
        final String ip,names;
        final AtomicBoolean cancelled=new AtomicBoolean();
        volatile OnDevice device;
        volatile Zone zone;
        volatile Thread loop;
        volatile boolean ready;

        Attempt(int p,Network n,String g,String d){
            port=p;wifi=n;ip=g;names=d;
        }
        void cancel(){
            if(cancelled.getAndSet(true))return;
            Zone z=zone;
            if(z!=null)z.halt();
            Thread t=loop;
            if(t!=null)t.interrupt();
            OnDevice dev=device;
            if(dev!=null)io.execute(()->{try{dev.disconnect();}catch(Exception ignored){}});
        }

        private boolean accept(String fingerprint) throws Exception {
            FutureTask<Boolean> commit=new FutureTask<>(()->{
                if(current!=this || cancelled.get() || !wifi.equals(cm.getActiveNetwork())
                        || !ip.equals(gateway(cm,wifi))) return false;
                if(names!=null) {
                    if(!wifi.equals(setupNetwork) || fingerprint.isEmpty())return false;
                    if(!prefs.edit().putString("home",fingerprint).putString("domains",names).commit())return false;
                    pending=null;setupNetwork=null;
                }
                return WirelessRules.matches(prefs.getString("home",""),fingerprint);
            });
            main.post(commit);
            return commit.get(4,TimeUnit.SECONDS);
        }

        @Override public void run(){
            String failure="port";
            try(OnDevice client=new OnDevice(WirelessService.this,false)){
                device=client;
                if(cancelled.get() || !client.connect(WirelessRules.LOOPBACK,port))return;
                int uid=getPackageManager().getApplicationInfo("com.android.chrome",0).uid;
                AdbStream observer=client.observe(uid);
                try(BufferedReader reader=new BufferedReader(new InputStreamReader(observer.openInputStream(),StandardCharsets.UTF_8))){
                    String fingerprint="",line;
                    while((line=reader.readLine())!=null && !line.equals("STZ_READY")){
                        String value=WirelessRules.fingerprint(ip,line);
                        if(!value.isEmpty())fingerprint=value;
                    }
                    if(line==null || cancelled.get())return;
                    if(!accept(fingerprint)){failure=names==null?"away":"wifi";return;}
                    failure="observe";
                    File dir=new File(getFilesDir(),"wireless");
                    if(!dir.isDirectory() && !dir.mkdir())throw new IOException("storage");
                    AtomicFile rules=new AtomicFile(new File(dir,"domains"));
                    FileOutputStream out=rules.startWrite();
                    try{
                        String value=prefs.getString("domains","");
                        Domains.parse(value);
                        out.write(value.getBytes(StandardCharsets.UTF_8));
                        rules.finishWrite(out);
                    }catch(Exception e){rules.failWrite(out);throw e;}
                    Zone z=new Zone(dir.getPath(),dir.getPath());
                    zone=z;
                    z.transport=client;
                    z.publish=value->main.post(()->{if(current==this)publish(value);});
                    loop=new Thread(()->{
                        try{z.run();}catch(Exception ignored){}
                        finally{try{observer.close();}catch(IOException ignored){}}
                    },"home-rules");
                    while(!cancelled.get() && (line=reader.readLine())!=null){
                        if(!ready && line.startsWith("Watching uid states")){
                            String top=client.initialState(uid);
                            if(top==null || cancelled.get())return;
                            z.gate.foreground(top.trim().equals("2 (TOP)"));
                            z.gate.home(true);
                            if(cancelled.get())return;
                            ready=true;
                            loop.start();
                        }else z.gate.activity(line,uid);
                    }
                }finally{observer.close();}
            }catch(Exception | LinkageError error){
                failure+=" "+OnDevice.reason(error);
            }finally{
                String end=failure;
                main.post(()->{
                    if(current!=this)return;
                    current=null;
                    cancel();
                    publish(end);
                    if(ready && !retried && !stopped && wifi.equals(cm.getActiveNetwork())) {retried=true;discover();}
                });
            }
        }
    }
}
