package io.github.krotname.splittimezone;

import java.util.Arrays;

public class GateTest {
    public static void main(String[] args) throws Exception {
        assert WirelessRules.LOOPBACK.equals("127.0.0.1");
        assert WirelessRules.port("1024")==1024 && WirelessRules.port("65535")==65535;
        for(String bad:Arrays.asList("0","1023","65536","-1024","abcd","1234 ","01024","1:2000","1234\n")){
            try { WirelessRules.port(bad); throw new AssertionError("bad port"); }
            catch(IllegalArgumentException expected){}
        }
        assert WirelessRules.code("000012");
        assert !WirelessRules.code("12345") && !WirelessRules.code("1234567") && !WirelessRules.code(" 12345");
        String addr="192.0.2.1";
        String neighbor=addr+" dev wlan0 lladdr 02:00:00:00:11:22 STALE";
        String saved=WirelessRules.fingerprint(addr,neighbor);
        assert saved.equals(addr+" 02:00:00:00:11:22");
        assert WirelessRules.matches(saved,WirelessRules.fingerprint(addr,neighbor.replace("STALE","REACHABLE")));
        assert !WirelessRules.matches(saved,WirelessRules.fingerprint(addr,neighbor.replace("11:22","11:33")));
        assert !WirelessRules.matches("","");
        assert WirelessRules.fingerprint("192.0.2.2",neighbor).isEmpty();
        assert WirelessRules.fingerprint(addr,neighbor.replace("wlan0","rmnet0")).isEmpty();
        assert WirelessRules.fingerprint(addr,neighbor.replace("STALE","FAILED")).isEmpty();
        Gate gate = new Gate();
        assert gate.takeNetworkEvent();
        assert !gate.active();
        gate.activity("12345 procstate TOP  seq 1", 12345);
        assert !gate.active();
        long away = gate.generation();
        Thread idle = new Thread(() -> {
            try { gate.await(away, 1); }
            catch (InterruptedException e) { throw new AssertionError(e); }
        });
        idle.start();
        Thread.sleep(150);
        assert idle.getState() == Thread.State.WAITING;
        gate.networkEvent();
        idle.join(1000);
        assert !idle.isAlive() && gate.takeNetworkEvent();
        assert gate.generation()!=away;
        Gate changed=new Gate();
        changed.takeNetworkEvent();
        changed.home(true);
        changed.foreground(true);
        long initial=changed.generation();
        changed.networkEvent();
        assert !changed.active() && changed.generation()!=initial;
        assert changed.takeNetworkEvent() && changed.active();
        gate.home(true);
        assert gate.active();
        gate.activity("123456 procstate LAST seq 2",12345);
        assert gate.active();
        gate.activity("12345 procstate TOPS seq 3",12345);
        assert !gate.active();
        gate.activity("12345 procstate TOP seq 4",12345);
        assert gate.active();
        gate.activity("12345 procstate LAST seq 5",12345);
        assert !gate.active();
        gate.home(false);
        gate.home(true);
        assert !gate.active();
        gate.activity("12345 procstate TOP seq 6",12345);
        gate.activity("12345 gone",12345);
        assert !gate.active();
        // Wi-Fi can disappear and return while the same Chrome window stays on top.
        gate.foreground(true);
        long before = gate.generation();
        gate.home(false);
        assert !gate.active() && gate.generation()!=before;
        gate.home(true);
        assert gate.active() && gate.generation()==before+2;
        gate.foreground(false);
        gate.home(false);
        gate.home(true);
        assert !gate.active();
        assert Domains.parse("Example.ORG\nexample.org,cdn.example.com")
                .equals(Arrays.asList("example.org","cdn.example.com"));
        for (String bad : new String[]{"", "a", "..com", "a.com;id","local.lan","1.2.3.4","https://x.org/path"}) {
            try { Domains.parse(bad); throw new AssertionError(bad); }
            catch (IllegalArgumentException expected) {}
        }
        System.out.println("PASS: home, away, foreground, sleep, background, exit and input validation");
    }
}
