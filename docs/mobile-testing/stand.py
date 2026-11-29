"""Локальный стенд для обновления профиля и сравнения HTTPS-трафика."""

import argparse
from contextlib import ExitStack, suppress
from datetime import datetime
import hashlib
import html
from http.client import HTTPSConnection
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import itertools
import json
from pathlib import Path
import ssl
import subprocess
from threading import Event, Lock, Thread

HOST = "127.0.0.1"
PROFILE = "/api/profile/42"
POSTS = "/api/profile/42/posts?limit=3"
UNREAD = "/api/notifications/unread"
PROFILE_DATA = {"id": 42, "name": "Алекс Смирнов"}
HTML = "text/html; charset=utf-8"
JSON = "application/json; charset=utf-8"


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *_):
        pass

    def reply(self, status, body, content_type=JSON):
        self.send_response(status)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def reply_json(self, status, body):
        self.reply(status, json.dumps(body, ensure_ascii=False).encode())


class Origin(Handler):
    def do_GET(self):
        if self.path == "/profile":
            self.reply(200, f"""<!doctype html><html lang="ru"><meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <link rel="icon" href="data:,"><title>Профиль · веб-версия</title>
                <main style="font: 18px system-ui; padding: 16px">
                <h1>Профиль</h1><p id="name"></p></main>
                <script>fetch("{PROFILE}").then(r => r.json()).then(p => {{
                  document.querySelector("#name").textContent = p.name;
                }});</script></html>""".encode(), HTML)
        elif self.path == PROFILE:
            self.reply_json(200, PROFILE_DATA)
        elif self.path == POSTS:
            if self.headers.get("X-Scenario") == "refresh":
                self.reply_json(503, {"error": "posts_unavailable"})
            else:
                self.reply_json(200, {"items": ["Первая запись"]})
        elif self.path == UNREAD:
            self.reply_json(200, {"unread": 1})
        else:
            self.reply_json(404, {"error": "not_found"})


class Proxy(Handler):
    def do_CONNECT(self):
        lab = self.server.lab
        if self.path != f"{HOST}:{lab.origin_port}":
            self.send_error(403)
            return
        client = "app" if self.headers.get("X-Lab-Client") == "app" else "browser"
        self.send_response_only(200, "Connection established")
        self.end_headers()
        lab.log("proxy", f"{client} CONNECT {self.path} -> 200")
        # The app can close the TLS connection immediately after rejecting the pin.
        with suppress(ConnectionResetError, ssl.SSLEOFError), lab.proxy_tls.wrap_socket(
            self.connection, server_side=True
        ) as tunnel:
            class Forward(Handler):
                def do_GET(self):
                    upstream = HTTPSConnection(HOST, lab.origin_port, context=lab.trust, timeout=5)
                    try:
                        upstream.request("GET", self.path)
                        response = upstream.getresponse()
                        body = response.read()
                    finally:
                        upstream.close()
                    content_type = response.headers["Content-Type"]
                    detail = f" body={body.decode()}" if content_type == JSON else ""
                    lab.log("proxy", f"{client} GET {self.path} -> {response.status}{detail}")
                    self.reply(response.status, body, content_type)

            Forward(tunnel, self.client_address, self.server)


class App(Handler):
    def do_GET(self):
        if self.path == "/":
            self.reply(200, Path(__file__).with_name("profile.html").read_bytes(), HTML)
        elif self.path == "/logs":
            rows = self.server.lab.read_log("app")
            content = "\n".join(
                f"<mark>{html.escape(row)}</mark>" if "refresh" in row and " GET " in row
                else html.escape(row)
                for row in rows.splitlines()
            )
            self.reply(200, f"""<!doctype html><html lang="ru"><meta charset="utf-8">
                <link rel="icon" href="data:,"><title>Журнал приложения</title>
                <style>body{{margin:24px;color:#18212c;font:16px system-ui}}
                pre{{font-size:14px;line-height:1.65}}mark{{background:#e2ebff}}</style>
                <h1>Журнал приложения</h1><pre>{content}</pre></html>""".encode(), HTML)
        else:
            self.send_error(404)

    def do_POST(self):
        lab = self.server.lab
        if self.path == "/proxy-check":
            result = lab.request("proxy-check", PROFILE, through_proxy=True)
            self.reply_json(200, {"pinRejected": result == (None, None)})
            return

        trigger = self.path.removeprefix("/")
        if trigger not in {"open", "refresh", "poll"}:
            self.send_error(404)
            return
        action = f"{trigger}-{next(lab.actions):03d}"
        lab.log("app", f"I/Profile [{action}] {trigger}")
        if trigger == "poll":
            _, unread = lab.request(action, UNREAD)
            self.reply_json(200, unread)
            return
        _, profile = lab.request(action, PROFILE)
        status, posts = lab.request(action, POSTS, scenario=trigger)
        if status != 200:
            lab.log("app", f"W/Profile [{action}] posts update skipped; HTTP {status}")
        self.reply_json(200, {"profile": profile, "posts": posts["items"] if status == 200 else None})


def certificate(folder, name):
    cert = folder / f"{name}.pem"
    key = folder / f"{name}.key"
    subprocess.run([
        "openssl", "req", "-new", "-x509", "-newkey", "rsa:2048", "-nodes",
        "-days", "2", "-subj", f"/CN={name}", "-addext", f"subjectAltName=IP:{HOST}",
        "-out", str(cert), "-keyout", str(key),
    ], check=True, capture_output=True)
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.load_cert_chain(cert, key)
    return cert, context


class Lab:
    def __init__(self, stack, output, settings):
        self.output = output
        self.lock = Lock()
        self.actions = itertools.count(1)
        for name in ("app", "proxy"):
            (output / f"{name}.log").write_text("", encoding="utf-8")

        origin_cert, origin_tls = certificate(output, "origin")
        proxy_cert, self.proxy_tls = certificate(output, "proxy")
        self.trust = ssl.create_default_context(cadata=origin_cert.read_text() + proxy_cert.read_text())
        self.pin = hashlib.sha256(ssl.PEM_cert_to_DER_cert(origin_cert.read_text())).digest()

        origin = stack.enter_context(ThreadingHTTPServer((HOST, settings.origin_port), Origin))
        origin.socket = origin_tls.wrap_socket(origin.socket, server_side=True)
        self.origin_port = origin.server_port
        proxy = stack.enter_context(ThreadingHTTPServer((HOST, settings.proxy_port), Proxy))
        proxy.lab = self
        self.proxy_port = proxy.server_port
        app = stack.enter_context(ThreadingHTTPServer((HOST, settings.app_port), App))
        app.lab = self
        for server in (origin, proxy, app):
            Thread(target=server.serve_forever, daemon=True).start()
            stack.callback(server.shutdown)
        print(f"App: http://{HOST}:{app.server_port}", flush=True)
        print(f"Web: https://{HOST}:{self.origin_port}/profile", flush=True)
        print(f"Proxy: http://{HOST}:{self.proxy_port}", flush=True)

    def log(self, name, message):
        with self.lock, (self.output / f"{name}.log").open("a", encoding="utf-8") as stream:
            time = datetime.now().astimezone().isoformat(timespec="milliseconds")
            print(time, message, file=stream)

    def read_log(self, name):
        with self.lock:
            return (self.output / f"{name}.log").read_text(encoding="utf-8")

    def request(self, action, path, scenario="", through_proxy=False):
        port = self.proxy_port if through_proxy else self.origin_port
        connection = HTTPSConnection(HOST, port, context=self.trust, timeout=5)
        if through_proxy:
            connection.set_tunnel(HOST, self.origin_port, {"X-Lab-Client": "app"})
        try:
            connection.connect()
            peer = connection.sock.getpeercert(binary_form=True)
            if hashlib.sha256(peer).digest() != self.pin:
                self.log("app", f"E/TLS [{action}] CA/hostname OK; certificate pin mismatch; HTTP not sent")
                return None, None
            connection.request("GET", path, headers={"X-Scenario": scenario})
            response = connection.getresponse()
            body = response.read().decode()
            self.log("app", f"I/API [{action}] GET {path} -> {response.status} {body}")
            return response.status, json.loads(body)
        finally:
            connection.close()


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", type=Path, default=Path("target/mobile-testing"))
    parser.add_argument("--app-port", type=int, default=8088)
    parser.add_argument("--origin-port", type=int, default=8443)
    parser.add_argument("--proxy-port", type=int, default=8888)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    try:
        with ExitStack() as servers:
            Lab(servers, args.output, args)
            Event().wait()
    except KeyboardInterrupt:
        pass
