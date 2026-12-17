package io.github.krotname.splittimezone;

import android.util.Base64;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.json.*;

// Run with app_process against the installed APK. All targets and endpoints are in memory.
// See docs/android-load.md. Compile this test against the same revision as the APK.
public final class AndroidLoadTest implements Chrome.Transport {
    volatile JSONArray tabs = new JSONArray();
    final ConcurrentMap<String,String> overrides = new ConcurrentHashMap<>();
    final AtomicInteger live = new AtomicInteger(), peak = new AtomicInteger();
    volatile CountDownLatch hold;
    volatile String failOnce = "";
    String snapshot = "";

    public Future<?> deadline(Chrome c) { return null; }

    public Closeable open(Chrome c) {
        Peer peer = new Peer(c);
        c.out = peer;
        return peer;
    }

    final class Peer extends ByteArrayOutputStream {
        final Chrome c;
        String id;
        boolean closed;
        Peer(Chrome c) { this.c = c; }
        void reply(String text) { c.in = new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)); }
        @Override public void flush() throws IOException {
            try {
                byte[] data = toByteArray();
                reset();
                if (data[0] == 'G') {
                    String request = new String(data, StandardCharsets.US_ASCII);
                    if (request.startsWith("GET /json/list ")) {
                        String body = tabs.toString();
                        reply("HTTP/1.1 200 OK\r\nContent-Length: "+body.getBytes(StandardCharsets.UTF_8).length+"\r\n\r\n"+body);
                        return;
                    }
                    id = request.split(" ")[1].substring("/devtools/page/".length());
                    peak.accumulateAndGet(live.incrementAndGet(), Math::max);
                    CountDownLatch latch = hold;
                    if (latch != null && !latch.await(10,TimeUnit.SECONDS)) throw new IOException("stalled");
                    if (id.equals(failOnce)) {
                        failOnce = "";
                        reply("HTTP/1.1 500 unavailable\r\n\r\n");
                        return;
                    }
                    String key = request.split("Sec-WebSocket-Key: ")[1].split("\r\n")[0];
                    byte[] digest = MessageDigest.getInstance("SHA-1").digest(
                        (key+"258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.US_ASCII));
                    reply("HTTP/1.1 101 OK\r\nSec-WebSocket-Accept: "+Base64.encodeToString(digest,Base64.NO_WRAP)+"\r\n\r\n");
                    return;
                }
                int offset = (data[1]&127)==126 ? 4 : 2;
                int begin = offset+4;
                for(int i=begin;i<data.length;i++) data[i]^=data[offset+(i-begin)%4];
                JSONObject cmd = new JSONObject(new String(data,begin,data.length-begin,StandardCharsets.UTF_8));
                if ("Emulation.setTimezoneOverride".equals(cmd.getString("method"))) {
                    String value = cmd.getJSONObject("params").getString("timezoneId");
                    if(value.isEmpty()) overrides.remove(id);
                    else overrides.put(id,value);
                }
                byte[] reply = ("{\"id\":"+cmd.getInt("id")+",\"result\":{}}").getBytes(StandardCharsets.US_ASCII);
                ByteArrayOutputStream frame = new ByteArrayOutputStream();
                frame.write(129); frame.write(reply.length); frame.write(reply);
                c.in = new ByteArrayInputStream(frame.toByteArray());
            } catch(Exception ex) { throw new IOException(ex); }
        }
        @Override public void close() {
            if(!closed && id!=null) { overrides.remove(id); live.decrementAndGet(); }
            closed=true;
        }
    }

    static void check(boolean ok,String reason) { if(!ok)throw new AssertionError(reason); }
    static JSONObject tab(int id,boolean proxy) throws Exception {
        return new JSONObject().put("type","page").put("id",String.valueOf(id))
            .put("url",proxy?"https://sub.example.org./p?a=b":"https://example.com/");
    }
    static void waitIdle(Zone z) throws Exception {
        long end=Exit.now()+15000;
        while(z.pages.values().stream().anyMatch(p->p.busy.get())) {
            check(Exit.now()<end,"stuck busy");
            Thread.sleep(4);
        }
    }
    void run(String dir,boolean baseline) throws Exception {
        Zone z = new Zone(dir,dir);
        z.publish = text -> snapshot=text;
        z.gate.home(true); z.gate.foreground(true);
        z.gate.takeNetworkEvent(); z.acceptedEpoch=z.gate.generation();
        z.exit.zone="America/New_York"; z.exit.checked=Exit.now();
        z.route=new Route(dir); z.transport=this;
        long start=Exit.now();
        try {
            tabs.put(tab(1,true));
            z.scan(); waitIdle(z);
            check("America/New_York".equals(overrides.get("1")),"first override");
            z.exit.zone="America/Los_Angeles";
            z.scan(); waitIdle(z);
            check(z.exit.zone.equals(overrides.get("1")),"zone change");
            tabs.put(0,tab(1,false)); z.scan(); waitIdle(z);
            check(overrides.isEmpty()&&live.get()==0,"direct");
            failOnce="1"; tabs.put(0,tab(1,true)); z.scan(); waitIdle(z); z.save();
            check(new JSONObject(snapshot).getInt("retry")==1,"HTTP failure");
            if(!baseline)check("connect-http500".equals(new JSONObject(snapshot).getString("lastFailure")),"stage");
            z.gate.networkEvent(); z.scan(); waitIdle(z); z.save();
            int stale=new JSONObject(snapshot).getInt("retry");
            z.gate.takeNetworkEvent(); z.acceptedEpoch=z.gate.generation();
            tabs.put(0,tab(1,false)); z.scan(); waitIdle(z);
            hold=new CountDownLatch(1);
            for(int i=2;i<=513;i++)tabs.put(tab(i,true));
            z.scan();
            ThreadPoolExecutor pool=(ThreadPoolExecutor)z.recent;
            int queued=pool.getQueue().size();
            System.out.println("burst=512 queued="+queued+" staleRetries="+stale);
            tabs=new JSONArray().put(tab(1,false));
            z.scan(); hold.countDown(); hold=null;
            if(baseline)return;
            check(stale==0 && queued<=16,"backlog");
            // Retired pages are no longer visible to waitIdle. Their mock close()
            // removes the override by ID. Do not reuse an ID until that work ends.
            long submitted=pool.getTaskCount(), end=Exit.now()+15000;
            while(pool.getCompletedTaskCount()<submitted) {
                check(Exit.now()<end,"retired tasks");
                Thread.sleep(4);
            }
            check(live.get()==0 && overrides.isEmpty(),"retired connections");
            System.out.println("retired live=0");
            for(int round=0;round<40;round++) {
                tabs=new JSONArray();
                for(int i=1;i<=128;i++)tabs.put(tab(i,(i+round)%2==0));
                tabs.put(new JSONObject().put("type","page").put("id","bad"));
                tabs.put(new JSONObject().put("type","worker").put("id","888"));
                tabs.put(tab(999,true).put("url","chrome://settings"));
                for(int pass=0;pass<100;pass++) {
                    z.scan(); waitIdle(z);
                    if(overrides.size()==64 && z.pages.values().stream().noneMatch(p->p.due==0))break;
                }
                check(z.pages.size()==129 && overrides.size()==64,"drain "+round+
                    " pages="+z.pages.size()+" overrides="+overrides.size()+" live="+live.get()+
                    " applied="+z.pages.values().stream().filter(p->!p.applied.isEmpty()).count()+
                    " pending="+z.pages.values().stream().filter(p->p.due==0).count()+
                    " failure="+z.lastFailure);
                for(int i=1;i<=128;i++)check(((i+round)%2==0)==z.exit.zone.equals(overrides.get(""+i)),"split "+i);
            }
            z.exit.checked=0; z.scan(); waitIdle(z);
            for(int i=0;i<32 && live.get()>0;i++){z.scan();waitIdle(z);}
            check(live.get()==0 && overrides.isEmpty(),"expired");
            z.gate.foreground(false); z.pause(false);
            check(z.pages.isEmpty() && z.zone().isEmpty(),"paused");
            z.gate.home(false); z.gate.foreground(true);
            check(z.zone().isEmpty(),"away");
            System.out.println("PASS decisions=5120 peakPeers="+peak+" scans="+z.cycle+" changed="+z.changed+
                " reset="+z.reset+" live="+live+" elapsedMs="+(Exit.now()-start));
        } finally {
            if(hold!=null)hold.countDown();
            z.halt(); z.pause(true);
            z.recent.shutdownNow(); z.background.shutdownNow(); z.refresh.shutdownNow();
        }
    }
    public static void main(String[] args) throws Exception {
        try { new AndroidLoadTest().run(args[0],args.length>1 && args[1].equals("baseline")); }
        catch(Throwable ex) { ex.printStackTrace(System.out); System.exit(1); }
    }
}
