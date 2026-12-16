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
    public static void main(String[] args)throws Exception {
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
