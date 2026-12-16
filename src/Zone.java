package io.github.krotname.splittimezone;

import java.io.*;
import java.net.*;
import java.util.*;
import java.nio.channels.FileLock;
import org.json.*;

public final class Zone {
    volatile Route route;
    volatile long acceptedEpoch=-1;
    Chrome.Transport transport;
    java.util.function.Consumer<String> publish;
    volatile boolean stopped;
    void halt() {
        stopped=true;
        gate.foreground(false);
        gate.home(false);
        gate.networkEvent();
    }
    final String dir;
    final Map<String,Page> pages=new HashMap<>();
    final java.util.concurrent.ExecutorService recent=java.util.concurrent.Executors.newFixedThreadPool(3);
    final java.util.concurrent.ExecutorService background=java.util.concurrent.Executors.newFixedThreadPool(2);
    final java.util.concurrent.atomic.AtomicInteger changed=new java.util.concurrent.atomic.AtomicInteger();
    final java.util.concurrent.atomic.AtomicInteger reset=new java.util.concurrent.atomic.AtomicInteger();
    volatile Exit exit=new Exit();
    final File directory;
    String status="starting",error="";
    volatile int cycle;
    final java.util.concurrent.atomic.AtomicInteger matches=new java.util.concurrent.atomic.AtomicInteger();
    volatile String lastStep="idle";
    volatile String lastFailure="";
    volatile int lastMatchCycle;
    static final class Page {
        final String id;
        final java.util.concurrent.atomic.AtomicBoolean busy=new java.util.concurrent.atomic.AtomicBoolean();
        volatile boolean retired;
        volatile String host="",applied="",lastError="",appliedHost="";
        volatile long due;
        volatile int revision;
        int failures;
        Chrome socket;
        Page(String id){this.id=id;}
        void stop(){
            Chrome c=socket;socket=null;
            if(c!=null)c.close();
            applied="";
        }
    }
    Zone(String data,String state)throws Exception{directory=new File(data);dir=state;}
    static String host(JSONObject entry){
        try{
            String raw=entry.optString("url");
            int start=raw.indexOf("://");
            if(start<1)return "";
            int end=raw.length();
            for(char sep:new char[]{'/','?','#'}){
                int found=raw.indexOf(sep,start+3);
                if(found>=0)end=Math.min(end,found);
            }
            URI uri=new URI(raw.substring(0,end));
            if(!"https".equals(uri.getScheme())&&!"http".equals(uri.getScheme()))return "";
            String h=uri.getHost().toLowerCase(Locale.ROOT);
            return h.endsWith(".")?h.substring(0,h.length()-1):h;
        } catch(Exception ex){return "";}
    }
    static String type(Throwable t){return t.getClass().getSimpleName();}
    final Gate gate = new Gate();
    final java.util.concurrent.ExecutorService refresh = java.util.concurrent.Executors.newSingleThreadExecutor();
    java.util.concurrent.Future<?> work;
    volatile long next;
    volatile int requests;

    void refreshIfDue() {
        if (Exit.now()<next || (work!=null && !work.isDone())) return;
        Exit current=exit;
        requests++;
        work=refresh.submit(()->{
            if (current!=exit || !gate.active()) return;
            long delay=90000;
            try { current.update(); }
            catch (Exception ex) { current.status=type(ex); delay=current.checked==0?5000:15000; }
            synchronized(this) {
                if (current==exit) next=Exit.now()+delay;
            }
        });
    }

    void pause(boolean networkChanged) {
        Exit old;
        synchronized(this) {
            old=exit;
            // Keep a recent result only across a short app switch at home.
            exit=!networkChanged&&gate.home()?old.snapshot():new Exit();
            next=exit.checked==0?0:exit.checked+90000;
        }
        if (work!=null) work.cancel(true);
        old.cancel();
        releaseAll();
        previousZone=previousFirst=error="";
    }
    void releaseAll(){
        for(Page p:pages.values())retire(p);
        pages.clear();
    }
    void retire(Page p){
        p.retired=true;
        if(p.busy.compareAndSet(false,true))p.stop();
    }
    String zone(){
        Exit e=exit;
        return gate.active()&&gate.generation()==acceptedEpoch&&e.checked!=0&&RoutePolicy.fresh(e.checked,Exit.now(),300000)?e.zone:"";
    }
    void schedule(Page p,boolean fast){
        if(p.retired||!p.busy.compareAndSet(false,true))return;
        (fast?recent:background).execute(()->{
            int rev=p.revision;
            String name=p.host;
            String candidate=zone();
            try{
                if(p.retired)return;
                // Reset on a hostname change before DNS or a stalled background tab can delay a direct page.
                if(p.socket!=null&&!p.applied.isEmpty()&&(!p.applied.equals(candidate)||!name.equals(p.appliedHost))){
                    p.socket.set("");p.stop();reset.incrementAndGet();
                }
                Route rules=route;
                boolean proxy=!p.retired&&gate.active()&&!candidate.isEmpty()&&!name.isEmpty()&&rules!=null&&rules.proxy(name);
                if(p.retired||rev!=p.revision||!candidate.equals(zone()))return;
                if(proxy){matches.incrementAndGet();lastMatchCycle=cycle;}
                if(!proxy){
                    if(p.socket!=null){
                        p.socket.set("");reset.incrementAndGet();p.stop();
                    }
                }else{
                    lastStep="connect";
                    if(p.socket==null)p.socket=new Chrome(p.id,transport);
                    if(p.retired||rev!=p.revision||!candidate.equals(zone())){p.stop();return;}
                    if(!candidate.equals(p.applied)){
                        lastStep="apply";
                        p.socket.set(candidate);lastStep="applied";p.applied=candidate;p.appliedHost=name;changed.incrementAndGet();
                    }else p.socket.call("Target.getTargetInfo",new JSONObject());
                }
                p.failures=0;p.lastError="";p.due=Exit.now()+90000;
            }catch(Exception ex){
                p.stop();p.lastError=type(ex);
                lastFailure=lastStep+"-"+type(ex);
                p.due=Exit.now()+Math.min(180000L,5000L<<Math.min(6,p.failures++));
            }finally{
                if(p.retired)p.stop();
                p.busy.set(false);
                if(p.retired){if(p.busy.compareAndSet(false,true))p.stop();}
                else if(rev!=p.revision||!candidate.equals(zone())){p.due=0;schedule(p,true);}
            }
        });
    }
    String previousZone="",previousFirst="";
    void scan()throws Exception{
        JSONArray entries=Chrome.list(transport);cycle++;
        String target=zone();
        boolean routeChanged=!target.equals(previousZone);
        boolean existing=!pages.isEmpty();
        previousZone=target;
        Set<String> seen=new HashSet<>();
        error="";
        int queued=0;
        for(int i=0;i<entries.length();i++){
            JSONObject t=entries.getJSONObject(i);
            if(!"page".equals(t.optString("type")))continue;
            String id=t.optString("id");if(!id.matches("[0-9]{1,12}"))continue;
            seen.add(id);
            String name=host(t);
            Page p=pages.get(id);
            boolean fresh=p==null;
            if(fresh){p=new Page(id);pages.put(id,p);}
            boolean moved=!p.host.equals(name);
            boolean primary=seen.size()==1,foreground=primary&&!id.equals(previousFirst);
            if(primary)previousFirst=id;
            if(moved||routeChanged||foreground){
                p.host=name;p.revision++;p.due=0;
            }
            if(target.isEmpty()&&p.applied.isEmpty())continue;
            if(fresh&&name.isEmpty()&&p.applied.isEmpty()){p.due=Long.MAX_VALUE;continue;}
            if(p.due>Exit.now()||p.busy.get())continue;
            boolean fast=primary||!p.applied.isEmpty()||(!fresh&&moved)||(fresh&&existing&&!routeChanged);
            if(fast)schedule(p,true);
            else if(queued<2&&((java.util.concurrent.ThreadPoolExecutor)background).getQueue().size()<3){
                schedule(p,false);queued++;
            }
        }
        for(String id:new ArrayList<>(pages.keySet()))if(!seen.contains(id))retire(pages.remove(id));
        status=target.isEmpty()?"waiting-zone":"running";
    }
    String prior="";
    long lastWrite;
    long lastScan;
    int lastApplied,lastWaiting;
    String lastState="";
    void save()throws Exception {
        Exit e=exit;
        int active=0,waiting=0;
        for(Page p:pages.values()){if(!p.applied.isEmpty())active++;if(!p.lastError.isEmpty())waiting++;}
        if(gate.active() && !status.startsWith("idle") && !status.equals("vpn")) {
            boolean scanning=false;
            for(Page p:pages.values())if(p.busy.get()){scanning=true;break;}
            lastState=!status.equals("running")?status:waiting>0?"retry":active>0?"assigned":
                scanning?"scanning":"unmatched";
            lastScan=Exit.now();
            lastApplied=active;
            lastWaiting=waiting;
        }
        JSONObject s=new JSONObject().put("pid",android.os.Process.myPid()).put("uid",android.os.Process.myUid())
            .put("status",status).put("home",gate.home()).put("requests",requests).put("geo",e.status).put("zone",e.zone)
            .put("lastState",lastState).put("lastApplied",lastApplied).put("lastWaiting",lastWaiting)
            .put("os",TimeZone.getDefault().getID()).put("active",active).put("retry",waiting)
            .put("changed",changed.get()).put("reset",reset.get()).put("error",error).put("checked",e.checked);
        String key=s.toString();
        if(publish==null && prior.equals(key) && Exit.now()-lastWrite<60000)return;
        if(publish!=null){
            publish.accept(s.put("lastScan",lastScan).put("cycles",cycle).put("at",System.currentTimeMillis()).toString());
            prior=key;lastWrite=Exit.now();return;
        }
        File temp=new File(dir,"state.next");
        try(FileOutputStream stream=new FileOutputStream(temp)){
            stream.write(s.put("lastScan",lastScan).put("cycles",cycle).put("at",System.currentTimeMillis()).toString().getBytes("UTF-8"));
        }
        if(!temp.renameTo(new File(dir,"state.json")))throw new IOException("state");
        prior=key;lastWrite=Exit.now();
    }
    void run() throws Exception {
        try (RandomAccessFile f=new RandomAccessFile(dir+"/agent.lock","rw");
             FileLock lock=f.getChannel().tryLock()) {
            if(lock==null) return;
            Events events=null;
            if(transport==null){
                events=new Events(gate,directory);
                events.start(Chrome.uid);
            }
            int missed=0;
            long previous=-1;
            while (!stopped && !Thread.currentThread().isInterrupted()) {
                boolean networkChanged=gate.takeNetworkEvent();
                if (networkChanged && events!=null) {
                    boolean home=events.isHome();
                    gate.home(home);
                }
                long epoch=gate.generation();
                if (networkChanged || previous!=epoch) {
                    pause(networkChanged);
                    if(networkChanged) route=null;
                    acceptedEpoch=epoch;
                    missed=0;
                    previous=epoch;
                }
                if (!gate.active()) {
                    status=gate.home()?"idle-chrome":events!=null&&events.vpn?"vpn":"idle-away";
                } else {
                    if(route==null) route=new Route(directory.getPath());
                    if (!gate.active() || gate.generation()!=epoch) continue;
                    try {
                        scan();
                        missed=0;
                        if (gate.active() && gate.generation()==epoch) refreshIfDue();
                    } catch (Exception ex) {
                        releaseAll();
                        missed++;
                        status="waiting-chrome";
                        error=type(ex);lastFailure="list-"+error;
                    }
                }
                save();
                if(!stopped) gate.await(epoch,missed==0?900:4000);
            }
        } finally {
            halt();
            pause(true);
            recent.shutdownNow();
            background.shutdownNow();
            refresh.shutdownNow();
        }
    }

    public static void main(String[] args)throws Exception {
        if(android.os.Process.myUid()!=2000) throw new IOException("shell required");
        Chrome.uid=Integer.parseInt(args[0]);
        if (Chrome.uid<10000 || Chrome.uid>=100000) throw new IOException("Chrome UID");
        new Zone(args[1],args[1]+"/state").run();
    }
}
