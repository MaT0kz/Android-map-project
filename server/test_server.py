import json
import unittest
from concurrent.futures import ThreadPoolExecutor
from http.client import HTTPConnection
from pathlib import Path
from tempfile import TemporaryDirectory
from threading import Thread
from uuid import uuid4

from waybills import create_server


class ServerTest(unittest.TestCase):
    def setUp(self):
        folder = TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.directory = Path(folder.name)
        self.start()
        self.key = (self.directory / "key.txt").read_text()
        self.row = dict(id=str(uuid4()), payload={"title": "Рейс"}, created_at=1,
                        changed_at=2, last_updated_by="phone")

    def start(self):
        self.server = create_server(self.directory, 0)
        Thread(target=self.server.serve_forever, daemon=True).start()

    def tearDown(self):
        self.server.shutdown()
        self.server.server_close()

    def request(self, rows=None, revision=0, key=None):
        conn = HTTPConnection(*self.server.server_address, timeout=5)
        headers = {"Authorization": "Bearer " + (key or self.key),
                   "Content-Type": "application/json", "X-Last-Known-Revision": str(revision)}
        body = None if rows is None else json.dumps(dict(objects=rows))
        conn.request("GET" if rows is None else "PATCH", "/todo/objects", body, headers)
        response = conn.getresponse()
        data = json.loads(response.read())
        conn.close()
        return response.status, data

    def test_auth_and_atomic_validation(self):
        self.assertEqual(self.request(key="invalid")[0], 401)
        self.assertEqual(self.request([self.row, {}])[0], 400)
        self.assertEqual(self.request([self.row, self.row])[0], 400)
        self.assertEqual(self.request()[1]["revision"], 0)

    def test_concurrent_updates(self):
        with ThreadPoolExecutor(2) as pool:
            replies = list(pool.map(self.request, [[self.row], [self.row]]))
        self.assertEqual(sorted(status for status, _ in replies), [200, 400])
        self.assertIn((400, {"errors": ["unsynchronizedData"]}), replies)
        self.assertEqual(self.request()[1]["revision"], 1)

    def test_restart_and_deletion(self):
        self.assertEqual(self.request([self.row])[0], 200)
        self.tearDown()
        self.start()
        self.assertEqual(self.request()[1]["objects"], [self.row])
        stale = dict(self.row, payload={}, changed_at=1)
        self.assertEqual(self.request([stale], 1)[1]["results"][0]["object"], self.row)
        self.assertEqual(self.request([], 2)[1]["results"][0]["action"], "removed")
        self.assertIsNone(self.request([self.row], 3)[1]["results"][0]["object"])
        fresh = dict(self.row, changed_at=4102444800)
        self.assertEqual(self.request([fresh], 4)[1]["results"][0]["action"], "added")
