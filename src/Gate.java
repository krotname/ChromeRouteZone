package io.github.krotname.splittimezone;

final class Gate {
    private boolean home, top;
    private long generation;
    private boolean checkNetwork = true;

    synchronized void networkEvent() {
        checkNetwork = true;
        generation++;
        notifyAll();
    }

    synchronized void home(boolean value) {
        if (value != home) {
            home = value;
            generation++;
            notifyAll();
        }
    }

    synchronized void foreground(boolean value) {
        if (value != top) {
            top = value;
            generation++;
            notifyAll();
        }
    }

    synchronized void activity(String line, int uid) {
        String prefix = uid + " ";
        if (!line.startsWith(prefix)) return;
        String event = line.substring(prefix.length());
        if (event.startsWith("procstate ")) foreground(event.startsWith("procstate TOP "));
        else if (event.equals("gone") || event.equals("cached")) foreground(false);
    }

    synchronized boolean takeNetworkEvent() {
        boolean wasSet = checkNetwork;
        checkNetwork = false;
        return wasSet;
    }

    synchronized long generation() { return generation; }
    synchronized boolean home() { return home; }
    synchronized boolean active() { return home && top && !checkNetwork; }

    // A zero timeout means an indefinite wait. Never miss a transition during a scan.
    synchronized void await(long seen, long activeDelay) throws InterruptedException {
        if (seen == generation && !checkNetwork) wait(active() ? activeDelay : 0);
    }
}
