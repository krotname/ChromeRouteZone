package io.github.krotname.splittimezone;

import java.io.*;
import java.net.*;
import java.util.*;
import org.json.*;
import javax.net.ssl.HttpsURLConnection;
import android.os.SystemClock;

final class Exit {
    static long now(){return SystemClock.elapsedRealtime();}
    static String output(String... args) throws Exception{
        Process p=new ProcessBuilder(args).redirectErrorStream(true).start();
        try(BufferedReader r=new BufferedReader(new InputStreamReader(p.getInputStream()))){
            String line;StringBuilder b=new StringBuilder();
            while((line=r.readLine())!=null&&b.length()<8192)b.append(line).append('\n');
            return b.toString();
        }finally{p.destroy();}
    }
    private volatile boolean cancelled;
    private final Set<HttpsURLConnection> live = java.util.concurrent.ConcurrentHashMap.newKeySet();
    void cancel() {
        cancelled = true;
        for (HttpsURLConnection connection : live) connection.disconnect();
    }
    String get(String url)throws Exception{
        HttpsURLConnection c=(HttpsURLConnection)new URL(url).openConnection();
        try{
            live.add(c);
            if (cancelled || Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            c.setUseCaches(false);c.setInstanceFollowRedirects(false);c.setRequestProperty("Cache-Control","no-cache");
            c.setConnectTimeout(6000);c.setReadTimeout(6000);
            if(c.getResponseCode()!=200)throw new IOException("response");
            try(BufferedReader r=new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8"))){
                StringBuilder b=new StringBuilder();String line;
                while((line=r.readLine())!=null){
                    if(b.length()+line.length()>16384)throw new IOException("size");
                    b.append(line).append('\n');
                }
                return b.toString();
            }
        }finally{live.remove(c);c.disconnect();}
    }
    static String zoneOf(String ip,JSONObject data){
        if(Route.number(ip)<0||!data.optBoolean("success",true)||!ip.equals(data.optString("ip")))return "";
        JSONObject obj=data.optJSONObject("timezone");
        String zone=obj==null?data.optString("timezone"):obj.optString("id");
        if(zone.length()>80||!(zone.equals("UTC")||zone.contains("/")))return "";
        return TimeZone.getTimeZone(zone).getID().equals(zone)?zone:"";
    }
    volatile String ip="",zone="",status="initial";
    volatile long checked,resolved;
    void clear(){zone="";ip="";resolved=checked=0;}
    synchronized void observe(String value){
        if(!value.equals(ip)){clear();ip=value;}
    }
    static final String[] endpoints={
        "https://cleanip.io/cdn-cgi/trace",
        "https://ipinfo.io/json",
        "https://ipwho.is/?fields=success,ip,timezone.id"
    };
    static final class Record{
        final String ip,zone;
        final int source;
        Record(int source,String ip,String zone){this.source=source;this.ip=ip;this.zone=zone;}
    }
    Record lookup(int source)throws Exception{
        String raw=get(endpoints[source]),value="",z="";
        if(source==0){
            for(String line:raw.split("\n"))if(line.startsWith("ip="))value=line.substring(3).trim();
        }else{
            JSONObject data=new JSONObject(raw);
            value=data.optString("ip");z=zoneOf(value,data);
            if(z.isEmpty())throw new IOException("geo");
        }
        if(Route.number(value)<0||Route.local(value))throw new IOException("address");
        return new Record(source,value,z);
    }
    static final java.util.concurrent.ExecutorService pool=java.util.concurrent.Executors.newFixedThreadPool(3,r->{
        Thread t=new Thread(r,"zone-health");t.setDaemon(true);return t;
    });
    static String pair(Record a,Record b){
        if(a.source==b.source||!a.ip.equals(b.ip))return "";
        if(!a.zone.isEmpty()&&!b.zone.isEmpty()&&!a.zone.equals(b.zone))return "";
        return a.zone.isEmpty()?b.zone:a.zone;
    }
    synchronized void remember(Record answer, String z) {
        observe(answer.ip);
        zone=z;resolved=checked=now();status="ok";
    }
    synchronized Exit snapshot() {
        Exit copy=new Exit();
        if (checked>0 && now()-checked < 90000 && !zone.isEmpty()) {
            copy.ip=ip;copy.zone=zone;copy.checked=checked;
            copy.resolved=resolved;copy.status="cached";
        }
        return copy;
    }
    void update() throws Exception {
        java.util.concurrent.CompletionService<Record> results=new java.util.concurrent.ExecutorCompletionService<>(pool);
        List<java.util.concurrent.Future<Record>> calls=new ArrayList<>();
        List<Record> answers=new ArrayList<>();
        try {
            boolean known=!zone.isEmpty()&&now()-resolved<21600000L;
            if(known) {
                try{
                    Record trace=lookup(0);
                    if(ip.equals(trace.ip)){checked=now();status="ok";return;}
                    observe(trace.ip);answers.add(trace);
                }catch(Exception ignored){}
            }
            if(cancelled)throw new InterruptedIOException();
            if(!known)calls.add(results.submit(()->lookup(0)));
            calls.add(results.submit(()->lookup(1)));
            calls.add(results.submit(()->lookup(2)));
            long until=now()+10000;
            for(int j=0;j<calls.size();j++){
                java.util.concurrent.Future<Record> f=results.poll(Math.max(1,until-now()),java.util.concurrent.TimeUnit.MILLISECONDS);
                if(f==null)break;
                Record answer;
                try{answer=f.get();}catch(Exception ignored){continue;}
                if(answer.source==0)observe(answer.ip);
                for(Record prior:answers){
                    String z=pair(prior,answer);
                    // When trace is still pending, do not accept a pair from a different exit.
                    if (prior.source!=0 && answer.source!=0 && j+1<calls.size()) continue;
                    if(z.isEmpty())continue;
                    boolean conflict=false;
                    for(Record item:answers)if(item.source==0&&!item.ip.equals(answer.ip))conflict=true;
                    if(conflict)continue;
                    remember(answer,z);return;
                }
                answers.add(answer);
            }
            if (answers.size()==2 && answers.get(0).source!=0 && answers.get(1).source!=0) {
                String fallback = pair(answers.get(0),answers.get(1));
                if (!fallback.isEmpty()) {
                    remember(answers.get(0),fallback);return;
                }
            }
            throw new IOException("no verified pair");
        }finally{for(java.util.concurrent.Future<Record> f:calls)f.cancel(true);}
    }
}
