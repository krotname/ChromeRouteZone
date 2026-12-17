"""Integration tests for the diagnostic popup, using only disposable profiles and loopback."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
from pathlib import Path
import queue
import shutil
import subprocess
import tempfile
import threading
from urllib.parse import urlsplit, parse_qs
import uuid

ROOT = Path(__file__).resolve().parents[1]


class Loopback(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_GET(self):
        url = urlsplit(self.path)
        if url.path == self.server.callback:
            self.server.results.put(json.loads(parse_qs(url.query)['q'][0]))
        self.send_response(200)
        self.send_header('Content-Type', 'text/html; charset=UTF-8')
        self.end_headers()
        self.wfile.write(b'<title>Clock</title><p>Clock</p>')


def instrument(directory, engine, grant, server):
    addon = directory / 'extension'
    shutil.copytree(ROOT / 'build' / engine, addon)
    manifest = addon / 'manifest.json'
    config = json.loads(manifest.read_text(encoding='utf8'))
    assert 'host_permissions' not in config and 'background' not in config
    if grant:
        config['host_permissions'] = ['http://' + h + '.localhost/*' for h in ('a', 'b', 'direct')]
    chrome = engine == 'chrome'
    api = 'chrome' if chrome else 'browser'
    config['background'] = {'service_worker': 'setup.js'} if chrome else {'scripts': ['setup.js']}
    manifest.write_text(json.dumps(config), encoding='utf8')
    (addon / 'setup.js').write_text(
        f'{api}.runtime.onInstalled.addListener(()=>{api}.tabs.create('
        f"{{url:{api}.runtime.getURL('popup.html')}}))", encoding='utf8')
    probe = (ROOT / 'tests' / 'live_popup.mjs').read_text(encoding='utf8')
    probe = probe.replace('PORTNUMBER', str(server.server_port)).replace('WITHGRANT', json.dumps(grant))
    (addon / 'probe.mjs').write_text(probe.replace('result?', server.callback[1:] + '?'), encoding='utf8')
    page = addon / 'popup.html'
    page.write_text(page.read_text(encoding='utf8').replace(
        'src="popup.mjs"', 'src="probe.mjs"'), encoding='utf8')
    return addon


def run(engine, path, grant, launch):
    with ThreadingHTTPServer(('127.0.0.1', 0), Loopback) as server:
        server.results = queue.Queue()
        server.callback = '/' + uuid.uuid4().hex
        threading.Thread(target=server.serve_forever, daemon=True).start()
        try:
            extension = instrument(path, engine, grant, server)
            with launch(path, extension):
                report = server.results.get(timeout=45)
                print(engine, 'test host access', grant, report, flush=True)
                assert report['result'] == 'ok'
        finally:
            server.shutdown()


def chrome(binary):
    from contextlib import contextmanager

    @contextmanager
    def launch(path, extension):
        args = [binary, '--headless=new', '--no-first-run', '--no-default-browser-check',
                '--disable-background-networking', '--disable-sync', '--lang=en-US',
                f'--user-data-dir={path / "profile"}', f'--load-extension={extension}',
                f'--disable-extensions-except={extension}', 'about:blank']
        with subprocess.Popen(args) as process:
            try:
                yield
            finally:
                process.terminate()
                process.wait(timeout=12)
                # Let Chrome's child processes release their profile files on Windows.
                import time
                time.sleep(1)
    return launch


def firefox(binary):
    from contextlib import contextmanager
    import socket
    import time
    import urllib.request

    @contextmanager
    def launch(path, extension):
        with socket.socket() as sock:
            sock.bind(('127.0.0.1', 0))
            port = sock.getsockname()[1]

        def request(endpoint, data=None, method=None):
            req = urllib.request.Request('http://127.0.0.1:' + str(port) + endpoint,
                                         json.dumps(data).encode() if data is not None else None,
                                         {'Content-Type': 'application/json'}, method=method)
            with urllib.request.urlopen(req, timeout=40) as reply:
                return json.load(reply)['value']

        args = [binary, '--host', '127.0.0.1', '--port', str(port), '--profile-root', str(path)]
        with subprocess.Popen(args, stdout=subprocess.DEVNULL) as driver:
            session = None
            try:
                for _ in range(80):
                    try:
                        if request('/status')['ready']:
                            break
                    except OSError:
                        time.sleep(.1)
                options = {'args': ['-headless'], 'prefs': {'intl.locale.requested': 'en-US'}}
                info = request('/session', {'capabilities': {'alwaysMatch': {
                    'browserName': 'firefox', 'moz:firefoxOptions': options}}})
                session = '/session/' + info['sessionId']
                print('Firefox', info['capabilities']['browserVersion'], flush=True)
                eid = request(session + '/moz/addon/install', {'path': str(extension), 'temporary': True})
                assert eid == 'splittimezone@krotname.github.io'
                yield
            finally:
                try:
                    if session:
                        request(session, method='DELETE')
                finally:
                    driver.terminate()
                    driver.wait(timeout=10)
    return launch


if __name__ == '__main__':
    import argparse
    parser = argparse.ArgumentParser()
    parser.add_argument('engine', choices=['chrome', 'firefox'])
    parser.add_argument('binary', help='Chrome for Testing executable or geckodriver')
    parser.add_argument('--temp-root', help='Use a directory visible to a confined Firefox package')
    args = parser.parse_args()
    launcher = firefox if args.engine == 'firefox' else chrome
    for allowed in (False, True):
        with tempfile.TemporaryDirectory(prefix='stz-test-', dir=args.temp_root) as temp:
            run(args.engine, Path(temp).resolve(), allowed, launcher(args.binary))
