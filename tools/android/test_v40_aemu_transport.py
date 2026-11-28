#!/usr/bin/env python3
"""ROM-free integration smoke test for Golden Balloon V4 AemuPostoffice interop.

A tiny local wire-compatible mock validates the exact control login/scan/connect
and PDP relay framing used by v4_online_client.c. It does not import or link the
GPL aemu_postoffice implementation.
"""
from __future__ import annotations
import os
import socket
import struct
import subprocess
import tempfile
import threading
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
LOGIN_SIZE = 1 + 6 + 128 + 9
GAME_CODE = b"GBV400004"
FAKE_MAC = b"\x02\x33\x44\x55\x66\x77"


def exact(sock: socket.socket, n: int) -> bytes:
    data = bytearray()
    while len(data) < n:
        chunk = sock.recv(n - len(data))
        if not chunk:
            raise RuntimeError("socket closed")
        data += chunk
    return bytes(data)


def consecutive_ports() -> int:
    for base in range(38012, 44000, 2):
        a = socket.socket(); b = socket.socket()
        try:
            a.bind(("127.0.0.1", base)); b.bind(("127.0.0.1", base + 1))
            return base
        except OSError:
            pass
        finally:
            a.close(); b.close()
    raise RuntimeError("no consecutive ports")


def main() -> None:
    port = consecutive_ports()
    errors: list[str] = []
    ready = threading.Event()
    relay_seen = threading.Event()
    self_mac = bytearray(6)

    def control_server() -> None:
        try:
            with socket.socket() as srv:
                srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
                srv.bind(("127.0.0.1", port)); srv.listen(1); ready.set()
                conn, _ = srv.accept()
                with conn:
                    login = exact(conn, LOGIN_SIZE)
                    if login[0] != 1 or login[-9:] != GAME_CODE:
                        raise AssertionError("bad adhocctl login/game code")
                    self_mac[:] = login[1:7]
                    conn.settimeout(5)
                    while True:
                        try:
                            op = exact(conn, 1)[0]
                        except (socket.timeout, RuntimeError):
                            break
                        if op == 0:  # ping
                            continue
                        if op == 4:  # scan
                            conn.sendall(b"\x05")
                            continue
                        if op == 2:  # connect group
                            group = exact(conn, 8)
                            if not group.startswith(b"GB"):
                                raise AssertionError("Golden Balloon group prefix missing")
                            conn.sendall(struct.pack("<B6s", 6, bytes(self_mac)))
                            nick = b"PeerTwo" + b"\0" * (128 - len("PeerTwo"))
                            conn.sendall(struct.pack("<B128s6sI", 2, nick, FAKE_MAC, 0x01020304))
                            continue
                        if op == 3:  # disconnect
                            break
                        if op == 7:
                            exact(conn, 64)
                            continue
                        raise AssertionError(f"unexpected control opcode {op}")
        except Exception as exc:
            errors.append(f"control: {exc}")
            ready.set()

    def relay_server() -> None:
        try:
            with socket.socket() as srv:
                srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
                srv.bind(("127.0.0.1", port + 1)); srv.listen(1)
                conn, _ = srv.accept()
                with conn:
                    init = exact(conn, 24)
                    init_type, = struct.unpack_from("<i", init, 0)
                    sport, = struct.unpack_from("<H", init, 12)
                    if init_type != 0 or sport != 27640:
                        raise AssertionError("bad PDP init framing")
                    conn.settimeout(6)
                    header = exact(conn, 14)
                    dest = header[:6]
                    dport, size = struct.unpack_from("<HI", header, 8)
                    payload = exact(conn, size)
                    if dest != FAKE_MAC or dport != 27640:
                        raise AssertionError("bad PDP destination")
                    if len(payload) < 12:
                        raise AssertionError("short Golden Balloon packet")
                    magic, version, msg_type, msg_size = struct.unpack_from("<IBBH", payload, 0)
                    if magic != 0x34564247 or version != 4 or msg_size != len(payload):
                        raise AssertionError("bad Golden Balloon wire header")
                    # STATE can be the first host broadcast; continue until INPUT arrives.
                    if msg_type != 6:
                        while True:
                            header = exact(conn, 14)
                            dest = header[:6]
                            dport, size = struct.unpack_from("<HI", header, 8)
                            payload = exact(conn, size)
                            _, version, msg_type, msg_size = struct.unpack_from("<IBBH", payload, 0)
                            if msg_type == 6:
                                break
                    relay_seen.set()
        except Exception as exc:
            errors.append(f"relay: {exc}")
            relay_seen.set()

    harness = r'''
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <unistd.h>
#include "v4_online_client.h"
int main(int argc, char **argv) {
    if (argc != 2) return 2;
    int port = atoi(argv[1]);
    GbV4OnlineSnapshot s;
    gb_v4_online_configure(1, "Harness", "127.0.0.1", (uint16_t)port);
    for (int i = 0; i < 100; ++i) {
        gb_v4_online_get_snapshot(&s);
        if (s.connection == GB_V4_ONLINE_CONNECTED) break;
        usleep(50000);
    }
    gb_v4_online_create_room();
    for (int i = 0; i < 120; ++i) {
        gb_v4_online_get_snapshot(&s);
        if (s.in_room && s.member_count >= 2) break;
        usleep(50000);
    }
    gb_v4_online_get_snapshot(&s);
    if (!s.in_room || s.member_count < 2 || s.self_id == 0 || s.host_id == 0) {
        fprintf(stderr, "room state missing: in=%u members=%u self=%llu host=%llu\n",
                s.in_room, s.member_count, (unsigned long long)s.self_id,
                (unsigned long long)s.host_id);
        gb_v4_online_shutdown(); return 3;
    }
    gb_v4_online_send_input(77, 0x1234, 12, -7);
    usleep(250000);
    gb_v4_online_shutdown();
    puts("HARNESS_OK");
    return 0;
}
'''

    with tempfile.TemporaryDirectory() as td:
        td = Path(td)
        (td / "harness.c").write_text(harness)
        exe = td / "v4_aemu_smoke"
        subprocess.run([
            "cc", "-std=c11", "-DGB_V4_ONLINE_HOST_TEST", "-D_DEFAULT_SOURCE",
            "-Wall", "-Wextra", "-Werror",
            "-I", str(ROOT / "platform/android"),
            str(td / "harness.c"), str(ROOT / "platform/android/v4_online_client.c"),
            "-pthread", "-o", str(exe)
        ], check=True)
        ct = threading.Thread(target=control_server, daemon=True)
        rt = threading.Thread(target=relay_server, daemon=True)
        ct.start(); rt.start(); ready.wait(2)
        proc = subprocess.run([str(exe), str(port)], text=True, capture_output=True, timeout=15)
        ct.join(2); rt.join(2)
        if proc.returncode != 0:
            raise SystemExit(f"harness failed {proc.returncode}: {proc.stderr}")
        if errors:
            raise SystemExit("; ".join(errors))
        if not relay_seen.is_set():
            raise SystemExit("relay INPUT packet not observed")
    print("PASS V4.0 AemuPostoffice control + PDP relay smoke test")


if __name__ == "__main__":
    main()
