#!/usr/bin/env python3
"""Local integration smoke: create room -> join by code -> send a code-tagged native UDP packet.

This exercises the REST signaling service and the actual C UDP envelope in one run, but it is not
an Android JNI/GameActivity/NativeRoom device test or an Internet NAT traversal test.
"""
from __future__ import annotations
import json
import os
import shutil
import socket
import subprocess
import sys
import time
from pathlib import Path
from urllib.error import URLError, HTTPError
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parents[2]
SERVER = ROOT / "server/p2p-signaling/server.js"
UDP_SOURCE = ROOT / "tests/test_v41_p2p_udp_loopback.c"

def request(base: str, path: str, payload: dict | None = None) -> tuple[int, dict]:
    data = None if payload is None else json.dumps(payload).encode("utf-8")
    headers = {"Content-Type": "application/json"}
    req = Request(base + path, data=data, headers=headers, method="GET" if data is None else "POST")
    with urlopen(req, timeout=3) as response:
        return response.status, json.loads(response.read().decode("utf-8"))

def main() -> int:
    node, gcc = shutil.which("node"), shutil.which("gcc")
    if not node or not gcc:
        print("FAIL: esta prueba necesita node y gcc disponibles en PATH", file=sys.stderr)
        return 2
    with socket.socket() as reserve:
        reserve.bind(("127.0.0.1", 0)); port = reserve.getsockname()[1]
    env = dict(os.environ, PORT=str(port))
    process = subprocess.Popen([node, str(SERVER)], cwd=ROOT, env=env,
                               stdout=subprocess.DEVNULL, stderr=subprocess.PIPE, text=True)
    try:
        base = f"http://127.0.0.1:{port}"
        deadline = time.monotonic() + 10
        while time.monotonic() < deadline:
            if process.poll() is not None:
                detail = process.stderr.read() if process.stderr else ""
                raise RuntimeError("el servidor terminó al iniciar: " + detail[-2000:])
            try:
                status, health = request(base, "/health")
                if status == 200 and health.get("ok"):
                    break
            except (URLError, HTTPError, TimeoutError, OSError):
                time.sleep(.1)
        else:
            raise RuntimeError("el servicio local no llegó a /health")
        fingerprint = "us.v80:" + "a" * 64
        status, created = request(base, "/v1/rooms", {
            "build": "4.7", "mode": "race", "maxPlayers": 2,
            "region": "AUTO", "romFingerprint": fingerprint, "playerName": "Host-test"})
        if status != 201 or len(created.get("code", "")) != 4 or not created.get("token"):
            raise RuntimeError(f"create room inesperado: HTTP {status} {created}")
        status, joined = request(base, "/v1/rooms/join", {
            "code": created["code"], "build": "4.7", "romFingerprint": fingerprint,
            "playerName": "Guest-test", "region": "BR"})
        if status != 200 or joined.get("code") != created["code"] or joined.get("role") != "guest" or joined.get("token") == created["token"]:
            raise RuntimeError(f"join code inesperado: HTTP {status} {joined}")
        with __import__('tempfile').TemporaryDirectory(prefix="gb-signaling-udp-") as td:
            binary = Path(td) / "test_udp_loopback"
            subprocess.run([gcc, "-std=c11", "-O2", "-Wall", "-Wextra", "-Wno-unused-function",
                            str(UDP_SOURCE), "-o", str(binary)], cwd=ROOT, check=True)
            packet = subprocess.run([str(binary), created["code"]], cwd=ROOT,
                                    stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                    text=True, timeout=5, check=True)
        print(f"PASS create-room -> join-code ({created['code']}) -> native UDP peer/token/route packet exchange")
        print(packet.stdout.strip())
        print("LIMIT: loopback only; Android JNI, NAT traversal and external relay still require real-device tests.")
        return 0
    finally:
        process.terminate()
        try: process.wait(timeout=3)
        except subprocess.TimeoutExpired: process.kill(); process.wait(timeout=3)

if __name__ == "__main__":
    try: sys.exit(main())
    except Exception as exc:
        print(f"FAIL: {exc}", file=sys.stderr); sys.exit(1)
