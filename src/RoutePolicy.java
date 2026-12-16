package io.github.krotname.splittimezone;

import java.net.IDN;
import java.util.*;

/** Pure decision engine. No Android services, DNS or wall clock. */
public final class RoutePolicy {
    public static final class Evidence {
        public final long generation,ageSec;
        public final String path,zone;
        public Evidence(long generation,long ageSec,String path,String zone) {
            if(generation<0 || ageSec<0 || zone==null ||
               !Arrays.asList("matched","changed_ip","conflict","unknown").contains(path))
                throw new IllegalArgumentException();
            this.generation=generation;
            this.ageSec=ageSec;
            this.path=path;
            this.zone=zone;
        }
    }
    public static final class Decision {
        public final String rule,route,zone,reason;
        Decision(String rule,String route,String zone,String reason) {
            this.rule=rule; this.route=route; this.zone=zone; this.reason=reason;
        }
    }
    private static final Set<String> ZONES=new HashSet<>(Arrays.asList(TimeZone.getAvailableIDs()));
    private final Set<String> routes=new HashSet<>();
    private final Map<String,String> rules=new HashMap<>();

    public static String domain(String input) {
        if(input==null || input.length()>1024)throw new IllegalArgumentException();
        String s=IDN.toASCII(input,IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);
        if(s.endsWith("."))s=s.substring(0,s.length()-1);
        int dot=s.lastIndexOf('.');
        if(dot<1 || dot==s.length()-1 || s.length()>253 ||
                s.substring(dot+1).matches("[0-9]+"))throw new IllegalArgumentException();
        return s;
    }
    /** Resolve a legacy single-exit list in memory. Never reads or writes device settings. */
    static RoutePolicy singleExit(List<String> domains) {
        List<String[]> entries=new ArrayList<>();
        for (String name:domains) entries.add(new String[]{name,"A"});
        return new RoutePolicy(1,Collections.singletonList("A"),entries);
    }

    static String singleExitProfile(List<String> domains) {
        RoutePolicy policy=singleExit(domains);
        if (policy.rules.isEmpty()) throw new IllegalArgumentException();
        StringJoiner list=new StringJoiner(",\n    ");
        // domain() outputs STD3 ASCII only. Never interpolate unvalidated text.
        for(String name:new TreeSet<>(policy.rules.keySet()))
            list.add("{\"domain\":\""+name+"\",\"route\":\"A\"}");
        return "{\"version\":1,\"routes\":[\"A\"],\"rules\":[\n    "+list+"\n]}";
    }

    static String currentZone(boolean active,long expected,long observed,long checked,long now,String zone) {
        return active && expected==observed && checked>0 && fresh(checked,now,300000) ? zone : "";
    }

    public RoutePolicy(int version,List<String> names,List<String[]> entries) {
        if(version!=1 || names.size()>256 || entries.size()>100000)throw new IllegalArgumentException();
        for(String name:names)
            if(name==null || !name.matches("[A-Za-z][A-Za-z0-9_-]{0,63}") ||
               "NONE".equals(name) || "DIRECT".equals(name) || !routes.add(name))
                throw new IllegalArgumentException();
        for(String[] entry:entries) {
            if(entry.length!=2 || (!routes.contains(entry[1]) && !"DIRECT".equals(entry[1])) ||
               rules.put(domain(entry[0]),entry[1])!=null)throw new IllegalArgumentException();
        }
    }
    public String match(String host) {
        String s=domain(host);
        while(true) {
            if(rules.containsKey(s))return s;
            int dot=s.indexOf('.');
            if(dot<0)return "";
            s=s.substring(dot+1);
        }
    }
    public Decision decide(String host,long generation,Map<String,Evidence> exits) {
        String rule=match(host);
        String route=rules.getOrDefault(rule,"NONE");
        String reason, zone="SYSTEM";
        if(rule.isEmpty())reason="unmatched";
        else if("DIRECT".equals(route))reason="direct";
        else {
            Evidence e=exits.get(route);
            if(e==null)reason="missing";
            else if(e.generation!=generation)reason="stale";
            else if(e.path.equals("changed_ip") || e.path.equals("conflict"))reason=e.path;
            else if(!e.path.equals("matched"))reason="unconfirmed";
            else if(!fresh(0,e.ageSec,300))reason="expired";
            else if(!ZONES.contains(e.zone))reason="unknown_zone";
            else { zone=e.zone; reason="verified"; }
        }
        return new Decision(rule,route,zone,reason);
    }
    static boolean fresh(long start,long now,long ttl) {
        return start>=0 && now>=start && now-start<ttl;
    }

    public static final class Session {
        private final Map<String,Long> tickets=new HashMap<>();
        private final Map<String,Evidence> records=new HashMap<>();
        private final Map<String,Long> times=new HashMap<>();
        private RoutePolicy policy;
        private boolean active;
        private long generation,sequence;
        public synchronized void reset(RoutePolicy next,boolean enabled) {
            policy=Objects.requireNonNull(next);
            active=enabled;
            generation++;
            tickets.clear();
            times.clear();
            records.clear();
        }
        public synchronized long begin(String name) {
            if(!active || !policy.routes.contains(name))return 0;
            tickets.put(name,++sequence);
            return sequence;
        }
        public synchronized boolean accept(String name,long ticket,String path,String zone,long now) {
            if(ticket==0 || tickets.getOrDefault(name,0L)!=ticket)return false;
            Evidence e=new Evidence(generation,0,path,zone);
            tickets.remove(name);
            records.put(name,e);
            times.put(name,now);
            return true;
        }
        public synchronized Decision decide(String host,long now) {
            Map<String,Evidence> snapshot=new HashMap<>();
            for(Map.Entry<String,Evidence> entry:records.entrySet()) {
                Evidence e=entry.getValue();
                long at=times.get(entry.getKey());
                long age=fresh(at,now,300000)?(now-at)/1000:300;
                snapshot.put(entry.getKey(),new Evidence(generation,age,e.path,e.zone));
            }
            return policy.decide(host,generation,snapshot);
        }
    }
}
