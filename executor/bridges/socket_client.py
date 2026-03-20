"""Socket bridge client for IDE daemon mode."""

from __future__ import annotations

import json
import socket
from typing import Any


def call_bridge_socket(host: str, port: int, payload: dict[str, Any], timeout_ms: int) -> dict[str, Any]:
    timeout_sec = max(timeout_ms, 1) / 1000.0
    body = (json.dumps(payload, ensure_ascii=True) + "\n").encode("utf-8")
    with socket.create_connection((host, port), timeout=timeout_sec) as sock:
        sock.settimeout(timeout_sec)
        sock.sendall(body)
        chunks: list[bytes] = []
        while True:
            data = sock.recv(4096)
            if not data:
                break
            chunks.append(data)
            if b"\n" in data:
                break
    raw = b"".join(chunks).decode("utf-8").strip()
    return json.loads(raw or "{}")

