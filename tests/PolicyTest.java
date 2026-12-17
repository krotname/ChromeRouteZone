package io.github.krotname.splittimezone;

import java.io.*;
import java.util.*;

public class PolicyTest {
    static void check(boolean ok) { if(!ok)throw new AssertionError(); }
    static void states(RoutePolicy p) {
        RoutePolicy.Session s=new RoutePolicy.Session();
        s.reset(p,true);
        for(int i=0;i<3;i++) {
            try {
                new RoutePolicy(i==2?2:1,List.of("A"),List.of(
                    new String[]{"a.test","A"},new String[]{i==0?"A.test.":"b.test",i==1?"B":"A"}));
                throw new AssertionError();
            } catch(IllegalArgumentException expected) { check(s.begin("B")>0); }
        }
        String host="example.org";
        check(s.accept("A",s.begin("A"),"matched","America/New_York",0));
        check(s.accept("B",s.begin("B"),"matched","America/Chicago",0));
        long old=s.begin("A");
        check(s.accept("A",s.begin("A"),"changed_ip","",10));
        check(!s.accept("A",old,"matched","UTC",11));
        check(s.decide(host,11).reason.equals("changed_ip"));
        check(s.decide("media."+host,11).zone.equals("America/Chicago"));
        check(s.decide("home."+host,11).reason.equals("direct"));
        check(s.accept("A",s.begin("A"),"matched","America/Chicago",12));
        check(s.decide(host,12).zone.equals("America/Chicago"));
        for(int i=0;i<3;i++) {
            old=s.begin("A");
            s.reset(p,false);
            check(s.begin("A")==0);
            s.reset(p,true);
            check(!s.accept("A",old,"matched","UTC",0));
            check(s.decide(host,1).reason.equals("missing"));
        }
        s.accept("A",s.begin("A"),"matched","UTC",0);
        s.begin("A");
        check(s.decide(host,299999).reason.equals("verified"));
        check(s.decide(host,301000).reason.equals("expired"));
        s.accept("A",s.begin("A"),"conflict","UTC",1);
        check(s.decide(host,1).reason.equals("conflict"));
        check(RoutePolicy.domain("b\u00fccher.example").equals("xn--bcher-kva.example"));
    }
    // Compare the single-exit list and TTL against v2.0.0 Route.has and Zone.zone.
    static void legacyTrace() {
        List<String> names=List.of("selected.example.org","other.example.org");
        RoutePolicy list=RoutePolicy.singleExit(names);
        String direct="local.example.org", selected="www.selected.example.org";
        String ny="America/New_York";
        for(String host:List.of(direct,selected,"other.example.org","notselected.example.org",direct)) {
            boolean old=names.stream().anyMatch(n->host.equals(n)||host.endsWith("."+n));
            check(old==!list.match(host).isEmpty());
            check(old==(host.equals(selected)||host.equals("other.example.org")));
        }
        for(boolean active:List.of(true,false)) {
            for(long checked:new long[]{0,1000}) {
                for(long now:new long[]{1000,90999,91000,300999,301000,301001}) {
                    String old=active && checked!=0 && now-checked<300000?ny:"";
                    check(old.equals(RoutePolicy.currentZone(active,1,1,checked,now,ny)));
                }
            }
        }
        // Direct, selected, direct. A pause away discards the cached check in both versions.
        String system="Europe/Moscow";
        List<String> observed=new ArrayList<>();
        for(String host:List.of(direct,selected,direct)) {
            String live=RoutePolicy.currentZone(true,1,1,1000,2000,ny);
            observed.add(list.match(host).isEmpty()?system:live);
        }
        check(observed.equals(List.of(system,ny,system)));
        check(RoutePolicy.currentZone(false,1,2,1000,3000,ny).isEmpty());
        check(RoutePolicy.currentZone(true,3,3,0,4000,"").isEmpty());
        // New guard against an old response after returning to the same Wi-Fi.
        check(RoutePolicy.currentZone(true,1,3,1000,4100,ny).isEmpty());
        check(RoutePolicy.currentZone(true,3,3,4200,4201,ny).equals(ny));
    }
    public static void main(String[] args)throws Exception {
        legacyTrace();
        RoutePolicy legacy=RoutePolicy.singleExit(Arrays.asList("example.org","sub.example.org"));
        if(!legacy.match("cdn.sub.example.org").equals("sub.example.org") ||
                !legacy.match("notexample.org").isEmpty()) throw new AssertionError();
        String preview=RoutePolicy.singleExitProfile(Collections.singletonList("Example.org"));
        if(!preview.contains("\"domain\":\"example.org\",\"route\":\"A\"")) throw new AssertionError();
        for(long[] t:new long[][]{{1,1,1,1,300000,1},{1,1,1,1,300001,0},{0,1,1,1,2,0},
                {1,2,1,1,2,0},{1,2,2,0,2,0},{1,2,2,3,2,0},{1,3,3,5,6,1}}) {
            String got=RoutePolicy.currentZone(t[0]==1,t[1],t[2],t[3],t[4],"UTC");
            if(!got.equals(t[5]==1?"UTC":"")) throw new AssertionError("legacy TTL or network");
        }
        BufferedReader in=new BufferedReader(new InputStreamReader(System.in,"UTF-8"));
        String line;
        while((line=in.readLine())!=null) {
            String[] v=line.split("\t");
            List<String[]> rules=new ArrayList<>();
            for(String pair:v[1].split(","))rules.add(pair.split("="));
            RoutePolicy p=new RoutePolicy(1,Arrays.asList(v[0].split(",")),rules);
            Map<String,RoutePolicy.Evidence> exits=new HashMap<>();
            for(int i=4;i<v.length;i++) {
                String[] e=v[i].split(",");
                exits.put(e[0],new RoutePolicy.Evidence(Long.parseLong(e[1]),Long.parseLong(e[2]),e[3],e[4]));
            }
            RoutePolicy.Decision d=p.decide(v[2],Long.parseLong(v[3]),exits);
            System.out.println(String.join(",",d.route,d.zone,d.reason));
            states(p);
        }
    }
}
