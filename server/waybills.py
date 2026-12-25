import json
import secrets
import sqlite3
import time
from contextlib import closing
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from uuid import UUID

PORT = 18707
DATA = Path(__file__).resolve().parents[1] / ".local" / "waybill-server"


def validate(rows):
    if not isinstance(rows, list):
        raise ValueError()
    items = {}
    for row in rows:
        if not isinstance(row, dict):
            raise ValueError()
        uid = row["id"]
        if not isinstance(uid, str) or str(UUID(uid)) != uid or uid in items:
            raise ValueError()
        for field in ("created_at", "changed_at"):
            if type(row[field]) is not int or not 0 <= row[field] < 2**63:
                raise ValueError()
        if not isinstance(row["last_updated_by"], str) or "payload" not in row:
            raise ValueError()
        items[uid] = row
    return items


def merge(state, incoming):
    current = state["items"]
    deleted = state["deleted"]
    results = []
    for uid, item in incoming.items():
        previous = current.get(uid)
        action = "kept"
        if previous is None:
            if item["changed_at"] > deleted.get(uid, -1):
                deleted.pop(uid, None)
                current[uid] = item
                action = "added"
        elif (item["payload"] != previous["payload"]
              and item["changed_at"] > previous["changed_at"]):
            current[uid] = item
            action = "updated"
        results.append(dict(id=uid, action=action, object=current.get(uid)))
    for uid in current.keys() - incoming.keys():
        removed = current.pop(uid)
        deleted[uid] = max(int(time.time()), removed["changed_at"])
        results.append(dict(id=uid, action="removed", object=removed))
    return results


def synchronize(path, incoming=None, revision=None):
    with closing(sqlite3.connect(path)) as db, db:
        db.execute("BEGIN IMMEDIATE" if incoming is not None else "BEGIN")
        number, raw = db.execute("SELECT revision, snapshot FROM storage").fetchone()
        state = json.loads(raw)
        if incoming is None:
            return 200, dict(status="ok", revision=number, objects=list(state["items"].values()))
        if number != revision:
            return 400, dict(errors=["unsynchronizedData"])
        results = merge(state, incoming)
        db.execute("UPDATE storage SET revision=?, snapshot=?", (number + 1, json.dumps(state)))
        return 200, dict(status="ok", revision=number + 1, results=results)


class Handler(BaseHTTPRequestHandler):
    def reply(self, status, body):
        data = json.dumps(body).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def handle_objects(self):
        if self.path != "/todo/objects":
            return self.reply(404, dict(errors=["No matching route was found."]))
        auth = self.headers.get("Authorization", "").encode()
        if not secrets.compare_digest(auth, self.server.auth):
            return self.reply(401, dict(errors=["Unauthorized"]))
        if self.command == "GET":
            return self.reply(*synchronize(self.server.database))
        if "X-Last-Known-Revision" not in self.headers:
            return self.reply(400, dict(errors=["Missing X-Last-Known-Revision header"]))
        try:
            revision = int(self.headers["X-Last-Known-Revision"])
            size = int(self.headers.get("Content-Length", "0"))
            if not 0 < size <= 8_388_608 or self.headers.get_content_type() != "application/json":
                raise ValueError()
            rows = validate(json.loads(self.rfile.read(size))["objects"])
        except (ValueError, KeyError, TypeError, RecursionError):
            return self.reply(400, dict(errors=["Invalid object list or revision"]))
        self.reply(*synchronize(self.server.database, rows, revision))

    do_GET = do_PATCH = handle_objects


def create_server(directory, port=PORT):
    directory.mkdir(parents=True, exist_ok=True)
    key = directory / "key.txt"
    if not key.exists():
        with key.open("x") as file:
            file.write(secrets.token_hex(16))
    token = key.read_text().strip()
    if not token:
        raise ValueError("Empty server key")
    database = directory / "routes.sqlite"
    with closing(sqlite3.connect(database)) as db, db:
        db.execute("CREATE TABLE IF NOT EXISTS storage (revision INTEGER, snapshot TEXT)")
        db.execute("BEGIN IMMEDIATE")
        if not db.execute("SELECT 1 FROM storage").fetchone():
            db.execute("INSERT INTO storage VALUES (0, ?)", (json.dumps(dict(items={}, deleted={})),))
    server = ThreadingHTTPServer(("127.0.0.1", port), Handler)
    server.database = database
    server.auth = ("Bearer " + token).encode()
    return server


if __name__ == "__main__":
    with create_server(DATA) as server:
        print(f"USB server on port {PORT}. Key file: {DATA / 'key.txt'}", flush=True)
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            pass
