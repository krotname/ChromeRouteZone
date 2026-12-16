"""Linux loopback integration test. Requires curl with HTTP/2, openssl, h2 and aioquic.

Run with the path to a verified, extracted CLI release. All network traffic stays on
loopback. The two source addresses represent distinct paths, not real VPN gateways.
"""
import asyncio
import json
from pathlib import Path
import ssl
import subprocess
import sys
from tempfile import TemporaryDirectory

from aioquic.asyncio import QuicConnectionProtocol, serve
from aioquic.h3.connection import H3Connection
from aioquic.h3.events import DataReceived, HeadersReceived
from aioquic.quic.configuration import QuicConfiguration
from aioquic.quic.connection import QuicConnection
from h2.config import H2Configuration
from h2.connection import H2Connection
from h2.events import RequestReceived

LOCAL = "127.0.0.1"
SECOND = "127.0.0.2"
SITES = {"A": "example.org", "B": "demo.example.net"}


def require(condition, label):
    if not condition:
        raise RuntimeError(label)


def headers(site, port):
    return [(b":method", b"GET"), (b":scheme", b"https"),
            (b":authority", f"{site}:{port}".encode()), (b":path", b"/")]


async def respond_h2(reader, writer):
    try:
        tls = writer.get_extra_info("ssl_object")
        require(tls.selected_alpn_protocol() == "h2", "HTTP/2 negotiation")
        conn = H2Connection(config=H2Configuration(client_side=False))
        conn.initiate_connection()
        writer.write(conn.data_to_send())
        while data := await reader.read(65536):
            for event in conn.receive_data(data):
                if isinstance(event, RequestReceived):
                    conn.send_headers(event.stream_id, [(b":status", b"200")])
                    peer = writer.get_extra_info("peername")[0].encode()
                    conn.send_data(event.stream_id, peer, end_stream=True)
            writer.write(conn.data_to_send())
            await writer.drain()
    finally:
        writer.close()


class Http3(QuicConnectionProtocol):
    def __init__(self, quic, stream_handler=None):
        super().__init__(quic, stream_handler)
        self.h3 = H3Connection(quic)
        self.result = asyncio.get_running_loop().create_future()
        self.body = bytearray()

    def datagram_received(self, data, addr):
        self.peer = addr[0]
        super().datagram_received(data, addr)

    def quic_event_received(self, event):
        for part in self.h3.handle_event(event):
            if isinstance(part, HeadersReceived):
                fields = dict(part.headers)
                if fields.get(b":method") == b"GET":
                    self.h3.send_headers(part.stream_id, [(b":status", b"200")])
                    self.h3.send_data(part.stream_id, self.peer.encode(), end_stream=True)
                    self.transmit()
                else:
                    require(fields.get(b":status") == b"200", "HTTP/3 response")
            if isinstance(part, DataReceived):
                self.body.extend(part.data)
                if part.stream_ended and not self.result.done():
                    self.result.set_result(self.body.decode("ascii"))


async def request_h3(site, port, cert):
    config = QuicConfiguration(is_client=True, alpn_protocols=["h3"], server_name=site)
    config.load_verify_locations(cafile=str(cert))
    quic = QuicConnection(configuration=config)
    transport, client = await asyncio.get_running_loop().create_datagram_endpoint(
        lambda: Http3(quic), local_addr=(LOCAL, 0))
    try:
        client.connect((LOCAL, port))
        await client.wait_connected()
        stream = quic.get_next_available_stream_id()
        client.h3.send_headers(stream, headers(site, port), end_stream=True)
        client.transmit()
        return await client.result
    finally:
        client.close()
        transport.close()


async def observe(site, port, cert, source):
    cmd = ["curl", "-q", "--noproxy", "*", "-fsS", "--http2", "--max-time", "5",
           "--interface", source, "--cacert", str(cert), "--resolve", f"{site}:{port}:{LOCAL}",
           "-w", " %{http_version}", f"https://{site}:{port}/"]
    tcp = await asyncio.to_thread(subprocess.check_output, cmd, text=True)
    peer, version = tcp.split()
    require(version == "2" and peer == source, "HTTP/2 source")
    udp = await asyncio.wait_for(request_h3(site, port, cert), timeout=5)
    require(udp == LOCAL, "HTTP/3 source")
    return "matched" if peer == udp else "conflict"


def verify(cli, path, host, code, reason, zone):
    run = subprocess.run([cli, "explain", cli.parent / "rules.example.json", host,
                          "--snapshot", path, "--json"], capture_output=True, timeout=8)
    result = json.loads(run.stdout)
    require((run.returncode, result["reason"], result["zone"]) == (code, reason, zone), host)


async def run_lab(cli, root):
    cert, key = root / "cert.pem", root / "key.pem"
    subprocess.run(["openssl", "req", "-x509", "-nodes", "-newkey", "ec",
                    "-pkeyopt", "ec_paramgen_curve:P-256", "-days", "1",
                    "-subj", "/CN=example.org", "-addext", "subjectAltName=" +
                    ",".join("DNS:" + site for site in SITES.values()),
                    "-keyout", key, "-out", cert], check=True, stderr=subprocess.PIPE)
    tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    tls.load_cert_chain(cert, key)
    tls.set_alpn_protocols(["h2"])
    config = QuicConfiguration(is_client=False, alpn_protocols=["h3"])
    config.load_cert_chain(cert, key)
    snapshot = root / "observations.json"
    async with await asyncio.start_server(respond_h2, LOCAL, 0, ssl=tls) as server:
        port = server.sockets[0].getsockname()[1]
        udp = await serve(LOCAL, port, configuration=config, create_protocol=Http3)
        try:
            for split in (None, "A", "B", None):
                exits = {}
                for route, site in SITES.items():
                    state = await observe(site, port, cert, SECOND if route == split else LOCAL)
                    exits[route] = dict(generation=1, ageSec=0, path=state, zone="America/New_York")
                snapshot.write_text(json.dumps(dict(generation=1, exits=exits)), encoding="utf-8")
                for route, site in SITES.items():
                    expected = (3, "conflict", "SYSTEM") if route == split else (0, "verified", "America/New_York")
                    verify(cli, snapshot, site, *expected)
                verify(cli, snapshot, "local.example.org", 0, "direct", "SYSTEM")
                print("HTTP/2 + HTTP/3", *(f"{r}={e['path']}" for r, e in exits.items()), "DIRECT=SYSTEM")
        finally:
            udp.close()


if __name__ == "__main__":
    with TemporaryDirectory(prefix="splittimezone-") as folder:
        asyncio.run(run_lab(Path(sys.argv[1]).resolve(), Path(folder)))
