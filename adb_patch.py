"""Apply the local stream-open fix only to the exact, digest-checked upstream release."""
from io import BytesIO
import re
from zipfile import ZipFile


def prepare_adb(work, content, source):
    # The annotation-only dependency isn't part of the runtime APK.
    source = re.sub(r"import androidx\.annotation\.\w+;", "", source)
    source = re.sub(r'@(?:GuardedBy\("lock"\)|NonNull|Nullable|WorkerThread)', "", source)
    for marker in ("private int mLastLocalId;", "waitingStream.readyForWrite();",
                   "// Send OPEN", "// Check if the OPEN request was rejected"):
        if source.count(marker) != 1:
            raise ValueError("ADB source no longer matches the reviewed stream contract")
    source = source.replace("private int mLastLocalId;", """private int mLastLocalId;
    private final java.util.Set<AdbStream> opening =
            java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());""")
    source = source.replace("waitingStream.readyForWrite();",
                            "waitingStream.readyForWrite();\n                                    opening.remove(waitingStream);")
    # A loopback OKAY can arrive before open() calls wait(). Record it under the same
    # stream monitor as the reader and bound the wait even when the peer never answers.
    start = source.index("// Send OPEN")
    end = source.index("// Check if the OPEN request was rejected", start)
    source = source[:start] + """synchronized (stream) {
            opening.add(stream);
            try {
                sendPacket(AdbProtocol.generateOpen(localId, Objects.requireNonNull(destination)));
                long until = System.nanoTime() + 4000000000L;
                while (opening.contains(stream) && !stream.isClosed()) {
                    long left = until - System.nanoTime();
                    if (left <= 0) throw new java.net.SocketTimeoutException("ADB OPEN");
                    java.util.concurrent.TimeUnit.NANOSECONDS.timedWait(stream, left);
                }
            } catch (IOException | InterruptedException error) {
                mOpenedStreams.remove(localId);
                throw error;
            } finally {
                opening.remove(stream);
            }
        }

        """ + source[end:]
    (work / "AdbConnection.java").write_text(source, encoding="utf-8")
    target = work / "adb.jar"
    with ZipFile(BytesIO(content)) as original, ZipFile(target, "w") as output:
        prefix = "io/github/muntashirakon/adb/AdbConnection"
        if prefix + ".class" not in original.namelist():
            raise ValueError("Missing ADB implementation")
        for path in original.namelist():
            if path != prefix + ".class" and not path.startswith(prefix + "$"):
                output.writestr(path, original.read(path))
