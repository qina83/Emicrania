import hmac
import json
import os
import re
import sqlite3
import ssl
import unicodedata
import uuid
from datetime import datetime
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer


MAX_RECORDS = 100
MAX_BODY = 128 * 1024
MAX_REVISION = 2**63 - 1
FIELDS = {"id", "occurred_at", "aura", "medication_id", "medication_name", "effect", "revision"}
OPTIONAL_FIELDS = {"intensity", "associated_symptoms"}
UTC_TIMESTAMP = re.compile(r"^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{1,6})?Z$")


class InvalidRequest(Exception):
    pass


class Conflict(Exception):
    def __init__(self, reason):
        self.reason = reason


def unique_object(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise InvalidRequest()
        result[key] = value
    return result


def validate(payload):
    if not isinstance(payload, dict) or set(payload) != {"records"}:
        raise InvalidRequest()
    records = payload["records"]
    if not isinstance(records, list) or not 1 <= len(records) <= MAX_RECORDS:
        raise InvalidRequest()
    seen = set()
    for record in records:
        if (not isinstance(record, dict) or not FIELDS <= set(record)
                or not set(record) <= FIELDS | OPTIONAL_FIELDS):
            raise InvalidRequest()
        if "intensity" in record and (
                type(record["intensity"]) is not int or not 1 <= record["intensity"] <= 3):
            raise InvalidRequest()
        if "associated_symptoms" in record and (
                not isinstance(record["associated_symptoms"], str)
                or len(record["associated_symptoms"]) > 1000):
            raise InvalidRequest()
        identifier = record["id"]
        try:
            if not isinstance(identifier, str) or str(uuid.UUID(identifier)) != identifier:
                raise InvalidRequest()
        except ValueError:
            raise InvalidRequest() from None
        if identifier in seen:
            raise InvalidRequest()
        seen.add(identifier)
        timestamp = record["occurred_at"]
        if not isinstance(timestamp, str) or not UTC_TIMESTAMP.fullmatch(timestamp):
            raise InvalidRequest()
        try:
            datetime.fromisoformat(timestamp[:-1] + "+00:00")
        except ValueError:
            raise InvalidRequest() from None
        if type(record["aura"]) is not bool:
            raise InvalidRequest()
        revision = record["revision"]
        if type(revision) is not int or not 1 <= revision <= MAX_REVISION:
            raise InvalidRequest()
        medication_id, medication_name = record["medication_id"], record["medication_name"]
        if medication_id is None and medication_name is None:
            if record["effect"] != "not_applicable":
                raise InvalidRequest()
        else:
            if not all(isinstance(s, str) and 1 <= len(s) <= 200 and s == s.strip()
                       and all(not unicodedata.category(c).startswith("C") for c in s)
                       for s in (medication_id, medication_name)):
                raise InvalidRequest()
            if record["effect"] not in ("yes", "no", "pending"):
                raise InvalidRequest()
    return records


def initialize_db(path):
    with sqlite3.connect(path) as db:
        db.execute("""CREATE TABLE IF NOT EXISTS records (
            id TEXT PRIMARY KEY, revision INTEGER NOT NULL, content TEXT NOT NULL
        )""")


def sync(path, records):
    with sqlite3.connect(path, timeout=10) as db:
        db.execute("BEGIN IMMEDIATE")
        for record in records:
            content = json.dumps(record, sort_keys=True, separators=(",", ":"), ensure_ascii=True)
            row = db.execute("SELECT revision, content FROM records WHERE id = ?", (record["id"],)).fetchone()
            if row:
                if record["revision"] < row[0]:
                    raise Conflict("stale_revision")
                if record["revision"] == row[0]:
                    if content != row[1]:
                        raise Conflict("revision_content_mismatch")
                    continue
            db.execute("""INSERT INTO records (id, revision, content) VALUES (?, ?, ?)
                ON CONFLICT(id) DO UPDATE SET revision = excluded.revision, content = excluded.content""",
                       (record["id"], record["revision"], content))
    return [{"id": record["id"], "revision": record["revision"]} for record in records]


class Server(ThreadingHTTPServer):
    daemon_threads = True

    def __init__(self, address, token, db_path):
        super().__init__(address, Handler)
        self.token = token.encode("ascii")
        self.db_path = db_path

    def handle_error(self, request, client_address):
        # Never log request data or tracebacks containing it.
        pass


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def setup(self):
        super().setup()
        self.connection.settimeout(10)

    def log_message(self, format, *args):
        pass

    def reply(self, status, body):
        data = json.dumps(body, separators=(",", ":")).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Connection", "close")
        if status == 401:
            self.send_header("WWW-Authenticate", "Bearer")
        self.end_headers()
        self.wfile.write(data)
        self.close_connection = True

    def do_POST(self):
        if self.path != "/api/v1/sync":
            self.reply(404, {"error": "not_found"})
            return
        headers = self.headers.get_all("Authorization", [])
        try:
            supplied = headers[0].removeprefix("Bearer ").encode("ascii") if len(headers) == 1 and headers[0].startswith("Bearer ") else b""
        except UnicodeEncodeError:
            supplied = b""
        if not hmac.compare_digest(supplied, self.server.token):
            self.reply(401, {"error": "unauthorized"})
            return
        lengths = self.headers.get_all("Content-Length", [])
        if (self.headers.get_all("Transfer-Encoding") or len(lengths) != 1
                or not re.fullmatch(r"[0-9]{1,10}", lengths[0])):
            self.reply(400, {"error": "invalid_request"})
            return
        length = int(lengths[0])
        if length > MAX_BODY:
            self.reply(413, {"error": "body_too_large"})
            return
        if self.headers.get_content_type() != "application/json":
            self.reply(415, {"error": "unsupported_media_type"})
            return
        try:
            body = self.rfile.read(length)
            if len(body) != length:
                raise InvalidRequest()
            payload = json.loads(body.decode("utf-8"), object_pairs_hook=unique_object,
                                 parse_constant=lambda _: (_ for _ in ()).throw(InvalidRequest()))
            accepted = sync(self.server.db_path, validate(payload))
        except (InvalidRequest, UnicodeDecodeError, ValueError, RecursionError):
            self.reply(400, {"error": "invalid_request"})
            return
        except Conflict as exc:
            self.reply(409, {"error": exc.reason})
            return
        except (sqlite3.Error, OSError):
            self.reply(500, {"error": "server_error"})
            return
        self.reply(200, {"accepted": accepted})

    def send_error(self, code, message=None, explain=None):
        self.reply(code, {"error": "http_error"})


def main():
    token = os.environ.get("API_TOKEN", "")
    if len(token) < 32 or any(ord(c) < 33 or ord(c) > 126 for c in token):
        raise SystemExit("API_TOKEN must be at least 32 printable ASCII characters without spaces")
    db_path = os.environ.get("DB_PATH", "/data/sync.sqlite3")
    cert_path = os.environ.get("TLS_CERT", "/certs/server.crt")
    key_path = os.environ.get("TLS_KEY", "/certs/server.key")
    os.umask(0o077)
    initialize_db(db_path)
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.minimum_version = ssl.TLSVersion.TLSv1_2
    context.load_cert_chain(cert_path, key_path)
    server = Server(("0.0.0.0", 8443), token, db_path)
    server.socket = context.wrap_socket(server.socket, server_side=True)
    try:
        server.serve_forever()
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
