package io.github.krotname.routezone;

import java.util.Arrays;

public class GateTest {
    public static void main(String[] args) throws Exception {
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
