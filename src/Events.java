package io.github.krotname.splittimezone;

import android.os.FileObserver;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.function.Consumer;

/** The two readers block in the kernel. No alarms, wake locks or interval jobs. */
final class Events {
    private final Gate gate;
    private final File homeFile;
    private volatile String gateway = "", hardware = "";
    private final FileObserver settings;
    private final List<Process> sources = new ArrayList<>();
    private final FileObserver packageObserver;
    private volatile boolean stopped;

    Events(Gate gate, File directory) throws Exception {
        this.gate = gate;
        homeFile = new File(directory,"home");
        settings = new FileObserver(directory, FileObserver.MOVED_TO | FileObserver.DELETE | FileObserver.CLOSE_WRITE) {
            public void onEvent(int event, String path) {
                if ("home".equals(path)) gate.networkEvent();
            }
        };
        File apk = new File(System.getenv("CLASSPATH"));
        packageObserver = new FileObserver(apk, FileObserver.DELETE_SELF | FileObserver.MOVE_SELF) {
            public void onEvent(int event, String path) { System.exit(0); }
        };
    }

    private void pipe(String name, Consumer<String> handler, String... command) throws IOException {
        Process process = new ProcessBuilder(command).start();
        sources.add(process);
        Thread reader = new Thread(() -> {
            try (BufferedReader input = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line=input.readLine())!=null) handler.accept(line);
            } catch (IOException ignored) {
                // A missing event source must never leave an active polling loop behind.
            } finally {
                if (!stopped) System.exit(2);
            }
        }, name);
        reader.setDaemon(true);
        reader.start();
    }

    void start(int uid) throws Exception {
        packageObserver.startWatching();
        settings.startWatching();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            stopped = true;
            for (Process p : sources) p.destroy();
        }));
        pipe("network-events", line -> {
            if (line.contains(" dev wlan0") || line.contains("lookup ") || line.contains("default ")
                    || line.startsWith(gateway+" ")) {
                if (line.contains("lladdr ") && !line.contains(gateway+" ")) return;
                if (line.contains("lladdr "+hardware+" ") && gate.home()
                        && !line.startsWith("Deleted") && !line.contains("FAILED")) return;
                gate.networkEvent();
            }
        // Keep the monitor tied to our stdin pipe even when Android kills the VM
        // without running shutdown hooks. Only the child holds the stdout pipe.
        }, "/system/bin/sh", "-c", "/system/bin/ip -4 monitor address route rule neigh </dev/null & "
                + "net=$!; exec 1>&-; trap 'kill $net 2>/dev/null' EXIT; "
                + "trap 'exit 0' TERM HUP; read -r unused");
        pipe("chrome-events", line -> {
            if (line.startsWith("Watching uid states")) {
                try {
                    gate.foreground(Exit.output("/system/bin/cmd","activity","get-uid-state",
                            Integer.toString(uid)).trim().equals("2 (TOP)"));
                } catch (Exception ignored) { gate.foreground(false); }
            } else gate.activity(line,uid);
        }, "/system/bin/cmd","activity","watch-uids");
    }

    volatile boolean vpn;
    boolean isHome() {
        vpn=false;
        try {
            String[] home = Files.readAllLines(homeFile.toPath()).get(0).split(" ");
            if (home.length!=2 || Route.number(home[0])<0
                    || !home[1].matches("([0-9a-f]{2}:){5}[0-9a-f]{2}")) return false;
            gateway=home[0];
            hardware=home[1];
            String route = Exit.output("/system/bin/ip","-4","route","get","1.1.1.1");
            vpn=route.contains(" dev tun") || route.contains(" dev ppp") || route.contains(" dev wg");
            if (!route.contains(" via "+gateway+" dev wlan0 ")) return false;
            String neighbour = Exit.output("/system/bin/ip","-4","neigh","show",gateway,"dev","wlan0");
            return neighbour.contains("lladdr "+hardware+" ") && !neighbour.contains("FAILED");
        } catch (Exception e) { return false; }
    }
}
