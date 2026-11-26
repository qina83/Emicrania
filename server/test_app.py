import copy
import contextlib
import io
import http.client
import json
import os
import sqlite3
import ssl
import subprocess
import tempfile
import threading
import unittest
import uuid
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import app


def record(revision=1):
    return {
        "id": str(uuid.uuid4()),
        "occurred_at": "2026-11-25T09:00:00Z",
        "aura": True,
        "medication_id": "medicine-1",
        "medication_name": "Medicine",
        "effect": "pending",
        "revision": revision,
    }


class SyncTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.temp = tempfile.TemporaryDirectory(dir=Path(__file__).resolve().parent)
        path = Path(cls.temp.name)
        cls.cert, key = path / "test.crt", path / "test.key"
        subprocess.run(
            ["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-days", "1",
             "-keyout", str(key), "-out", str(cls.cert), "-subj", "/CN=localhost",
             "-addext", "subjectAltName=DNS:localhost"],
            check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
        )
        cls.context = ssl.create_default_context(cafile=str(cls.cert))

    @classmethod
    def tearDownClass(cls):
        cls.temp.cleanup()

    def setUp(self):
        self.db = os.path.join(self.temp.name, str(uuid.uuid4()) + ".sqlite3")
        app.initialize_db(self.db)
        self.start_server()

    def start_server(self):
        self.server = app.Server(("127.0.0.1", 0), "test-token", self.db)
        context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        context.load_cert_chain(self.cert, Path(self.temp.name) / "test.key")
        self.server.socket = context.wrap_socket(self.server.socket, server_side=True)
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)
        self.thread.start()

    def stop_server(self):
        self.server.shutdown()
        self.server.server_close()
        self.thread.join()

    def tearDown(self):
        self.stop_server()

    def request(self, data, token="test-token", path="/api/v1/sync", headers=None):
        conn = http.client.HTTPSConnection("localhost", self.server.server_port, context=self.context, timeout=5)
        body = data if isinstance(data, bytes) else json.dumps(data).encode()
        request_headers = {"Authorization": "Bearer " + token, "Content-Type": "application/json"}
        request_headers.update(headers or {})
        try:
            conn.request("POST", path, body=body, headers=request_headers)
            response = conn.getresponse()
            return response.status, json.loads(response.read())
        finally:
            conn.close()

    def test_insert_retry_update_and_persistence(self):
        item = record()
        expected = {"accepted": [{"id": item["id"], "revision": 1}]}
        self.assertEqual(self.request({"records": [item]}), (200, expected))
        self.assertEqual(self.request({"records": [item]}), (200, expected))
        item["revision"] = 2
        item["effect"] = "yes"
        self.assertEqual(self.request({"records": [item]})[0], 200)
        self.stop_server()
        self.start_server()
        self.assertEqual(self.request({"records": [item]})[0], 200)
        with sqlite3.connect(self.db) as db:
            rows = db.execute("SELECT revision, content FROM records").fetchall()
        self.assertEqual(len(rows), 1)
        self.assertEqual(rows[0][0], 2)
        self.assertEqual(json.loads(rows[0][1]), item)

    def test_conflicts_rollback_entire_batch(self):
        item, new = record(2), record()
        self.assertEqual(self.request({"records": [item]})[0], 200)
        stale = dict(item, revision=1)
        mismatch = dict(item, aura=False)
        for conflict, reason in [(stale, "stale_revision"), (mismatch, "revision_content_mismatch")]:
            self.assertEqual(self.request({"records": [new, conflict]}),
                             (409, {"error": reason}))
            with sqlite3.connect(self.db) as db:
                self.assertEqual(db.execute("SELECT COUNT(*) FROM records").fetchone()[0], 1)
                self.assertEqual(json.loads(db.execute("SELECT content FROM records").fetchone()[0]), item)

    def test_intensity_and_associated_symptoms_persist_and_validate(self):
        for intensity in (1, 2, 3):
            item = dict(record(), intensity=intensity, associated_symptoms="Nausea\nSensibilità alla luce")
            self.assertEqual(self.request({"records": [item]})[0], 200)
            self.assertEqual(self.request({"records": [item]})[0], 200)
            with sqlite3.connect(self.db) as db:
                content = db.execute("SELECT content FROM records WHERE id = ?", (item["id"],)).fetchone()[0]
            self.assertEqual(json.loads(content), item)
        item = record()
        for fields in (
            {"intensity": 0}, {"intensity": 4}, {"intensity": True},
            {"intensity": "2"}, {"intensity": None}, {"intensity": 1.5},
            {"associated_symptoms": None}, {"associated_symptoms": 1},
            {"associated_symptoms": "a" * 1001},
        ):
            with self.subTest(fields=fields):
                self.assertEqual(self.request({"records": [dict(item, **fields)]})[0], 400)
        self.assertEqual(self.request({"records": [dict(item, associated_symptoms="a" * 1000)]})[0], 200)

    def test_concurrent_same_revision_conflict(self):
        item = record()
        barrier = threading.Barrier(2)

        def send(candidate):
            barrier.wait(timeout=5)
            return self.request({"records": [candidate]})[0]

        with ThreadPoolExecutor(max_workers=2) as pool:
            results = list(pool.map(send, [item, dict(item, aura=False)]))
        self.assertEqual(sorted(results), [200, 409])
        with sqlite3.connect(self.db) as db:
            self.assertEqual(db.execute("SELECT COUNT(*) FROM records").fetchone()[0], 1)

    def test_validation_and_batch_atomicity(self):
        item = record()
        bad_records = [
            dict(item, aura=1), dict(item, revision=True), dict(item, revision=0),
            dict(item, revision=2**63), dict(item, id="not-a-uuid"),
            dict(item, occurred_at="2026-02-30T12:00:00Z"),
            dict(item, occurred_at="2026-11-25T10:00:00+01:00"),
            dict(item, effect="not_applicable"), dict(item, medication_id=None),
            dict(item, medication_name=""), dict(item, extra="field"),
        ]
        missing = copy.copy(item)
        del missing["aura"]
        bad_records.append(missing)
        for bad in bad_records:
            with self.subTest(bad=bad):
                self.assertEqual(self.request({"records": [record(), bad]})[0], 400)
        self.assertEqual(self.request({"records": []})[0], 400)
        self.assertEqual(self.request({"records": [item, item]})[0], 400)
        self.assertEqual(self.request({"records": [record() for _ in range(101)]})[0], 400)
        self.assertEqual(self.request(b'{"records":[],"records":[]}')[0], 400)
        self.assertEqual(self.request(b'{"records":NaN}')[0], 400)
        self.assertEqual(
            self.request(b"", headers={"Content-Length": str(app.MAX_BODY + 1)})[0],
            413,
        )
        self.assertEqual(self.request({"records": [item]}, headers={"Content-Type": "text/plain"})[0], 415)
        with sqlite3.connect(self.db) as db:
            self.assertEqual(db.execute("SELECT COUNT(*) FROM records").fetchone()[0], 0)
        no_medicine = dict(item, medication_id=None, medication_name=None, effect="not_applicable")
        self.assertEqual(self.request({"records": [no_medicine]})[0], 200)
        self.assertEqual(self.request({"records": [record() for _ in range(100)]})[0], 200)

    def test_auth_and_no_read_endpoint(self):
        item = record()
        self.assertEqual(self.request({"records": [item]}, token="wrong"), (401, {"error": "unauthorized"}))
        self.assertEqual(self.request({"records": [item]}, path="/other")[0], 404)
        conn = http.client.HTTPSConnection("localhost", self.server.server_port, context=self.context, timeout=5)
        try:
            conn.request("GET", "/api/v1/sync")
            response = conn.getresponse()
            self.assertEqual(response.status, 501)
            self.assertNotIn(item["id"], response.read().decode())
        finally:
            conn.close()
        with sqlite3.connect(self.db) as db:
            self.assertEqual(db.execute("SELECT COUNT(*) FROM records").fetchone()[0], 0)

    def test_tls_verifies_certificate_and_hostname(self):
        for host, context in [("localhost", ssl.create_default_context()), ("127.0.0.1", self.context)]:
            conn = http.client.HTTPSConnection(host, self.server.server_port, context=context, timeout=5)
            try:
                with self.assertRaises(ssl.SSLCertVerificationError):
                    conn.request("POST", "/api/v1/sync", body=b"{}")
            finally:
                conn.close()

    def test_requests_and_errors_are_not_logged(self):
        output = io.StringIO()
        item = record()
        item["medication_name"] = "private-health-data"
        with contextlib.redirect_stderr(output):
            self.assertEqual(self.request({"records": [item]})[0], 200)
            self.assertEqual(self.request({"records": [item]}, token="secret-wrong-token")[0], 401)
            self.assertEqual(self.request({"records": [item]}, path="/private-path")[0], 404)
        self.assertEqual(output.getvalue(), "")


if __name__ == "__main__":
    unittest.main()
