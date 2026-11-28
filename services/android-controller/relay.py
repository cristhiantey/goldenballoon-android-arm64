#!/usr/bin/env python3
"""Private experimental controller relay v1. No ROM, video, audio or lockstep.
Production entry requires TLS. Standard library only: Python >= 3.10.
"""
import argparse
import asyncio
import hashlib
import hmac
import json
import re
import ssl
import time

MAX_CLIENTS = 128
MAX_ROOMS = 32
MAX_PACKET = 1024
rooms = {}
connections = set()


def validate_input(message, previous):
    """Reject bools, stale sequences and out-of-range input before routing."""
    fields = ("seq", "buttons", "x", "y")
    if any(type(message.get(k)) is not int for k in fields):
        raise ValueError("Entrada no válida")
    seq, buttons, x, y = (message[k] for k in fields)
    if not previous < seq < 2**53 or not 0 <= buttons <= 65535 or not -80 <= x <= 80 or not -80 <= y <= 80:
        raise ValueError("Entrada fuera de rango o atrasada")
    return seq


class Peer:
    def __init__(self, writer):
        self.writer = writer
        self.lock = asyncio.Lock()

    async def send(self, message):
        async with self.lock:
            self.writer.write((json.dumps(message, separators=(",", ":")) + "\n").encode())
            await asyncio.wait_for(self.writer.drain(), 1)

    def close(self):
        self.writer.close()


async def read(reader):
    line = await asyncio.wait_for(reader.readline(), 5)
    if not line or len(line) > MAX_PACKET or not line.endswith(b"\n"):
        raise ValueError("Paquete inválido")
    obj = json.loads(line)
    if type(obj) is not dict:
        raise ValueError("Mensaje inválido")
    return obj


async def handle(reader, writer):
    peer = Peer(writer)
    if len(connections) >= MAX_CLIENTS:
        peer.close()
        return
    connections.add(peer)
    room = None
    name = None
    role = None
    slot = None
    try:
        hello = await read(reader)
        name, role, token = (hello.get(k) for k in ("room", "role", "token"))
        if (type(hello.get("v")) is not int or hello.get("v") != 1 or hello.get("type") != "hello" or
                type(name) is not str or not re.fullmatch(r"[A-Za-z0-9_-]{1,48}", name) or
                type(token) is not str or not 24 <= len(token) <= 128 or role not in ("host", "pad")):
            raise ValueError("Credenciales inválidas")
        digest = hashlib.sha256(token.encode()).digest()
        if role == "host":
            if name in rooms or len(rooms) >= MAX_ROOMS:
                raise ValueError("Sala ocupada o límite de salas alcanzado")
            room = {"host": peer, "digest": digest, "pads": {}}
            rooms[name] = room
            await peer.send({"type": "ready", "slot": 0, "v": 1})
        else:
            candidate = rooms.get(name)
            if candidate is None or not hmac.compare_digest(candidate["digest"], digest):
                raise ValueError("Sala o clave incorrecta")
            room = candidate
            slot = next((n for n in range(1, 4) if n not in room["pads"]), None)
            if slot is None:
                raise ValueError("Sala completa")
            room["pads"][slot] = peer
            await peer.send({"type": "ready", "slot": slot, "v": 1})
            await room["host"].send({"type": "state", "slot": slot, "present": True, "buttons": 0, "x": 0, "y": 0})
        previous, count, window = -1, 0, time.monotonic()
        while True:
            m = await read(reader)
            now = time.monotonic()
            if now - window >= 1:
                count, window = 0, now
            count += 1
            if count > 100:
                raise ValueError("Demasiados mensajes")
            if role == "host":
                if m.get("type") != "ping":
                    raise ValueError("Mensaje de anfitrión inválido")
                await peer.send({"type": "pong"})
            else:
                if m.get("type") != "input":
                    raise ValueError("Mensaje de mando inválido")
                previous = validate_input(m, previous)
                await room["host"].send({"type": "state", "slot": slot, "present": True,
                                         "buttons": m["buttons"], "x": m["x"], "y": m["y"]})
                await peer.send({"type": "ack", "seq": previous})
    except (ValueError, UnicodeError) as ex:
        try:
            await peer.send({"type": "error", "message": str(ex)[:160]})
        except (OSError, asyncio.TimeoutError):
            pass
    except (OSError, asyncio.TimeoutError):
        pass
    finally:
        if room is not None:
            if role == "host" and room["host"] is peer:
                if rooms.get(name) is room:
                    del rooms[name]
                for pad in list(room["pads"].values()):
                    pad.close()
            elif role == "pad" and slot is not None and room["pads"].get(slot) is peer:
                del room["pads"][slot]
                try:
                    await room["host"].send({"type": "state", "slot": slot, "present": False, "buttons": 0, "x": 0, "y": 0})
                except (OSError, asyncio.TimeoutError):
                    pass
        connections.discard(peer)
        peer.close()
        try:
            await writer.wait_closed()
        except (OSError, asyncio.TimeoutError):
            pass


async def serve(args):
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.minimum_version = ssl.TLSVersion.TLSv1_2
    context.load_cert_chain(args.cert, args.key)
    server = await asyncio.start_server(handle, args.bind, args.port, ssl=context,
                                        ssl_handshake_timeout=5, limit=MAX_PACKET)
    print(f"Relay TLS activo en {args.bind}:{args.port}; máximo {MAX_ROOMS} salas. No transmite imagen ni audio.", flush=True)
    async with server:
        await server.serve_forever()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--bind", default="127.0.0.1", help="Usa 0.0.0.0 solo en un servidor protegido")
    parser.add_argument("--port", type=int, default=8443)
    parser.add_argument("--cert", required=True, help="Cadena de certificado público válida para el dominio")
    parser.add_argument("--key", required=True, help="Clave privada TLS; nunca distribuir en el ZIP")
    asyncio.run(serve(parser.parse_args()))
