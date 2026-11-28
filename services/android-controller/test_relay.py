import asyncio
import json
import unittest
import ssl
import tempfile
import subprocess
from pathlib import Path
import relay

TOKEN = "a-private-room-key-for-tests-1234"

class PolicyTests(unittest.TestCase):
    def test_invalid_and_reordered_input(self):
        valid = {"seq": 0, "buttons": 32768, "x": -80, "y": 80}
        self.assertEqual(relay.validate_input(valid, -1), 0)
        for field, value in [("seq", 0), ("buttons", 65536), ("buttons", True), ("x", -81), ("y", 81)]:
            invalid = dict(valid)
            invalid[field] = value
            with self.assertRaises(ValueError):
                relay.validate_input(invalid, 0 if field == "seq" else -1)


class RelayTests(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self):
        # Loopback protocol tests only. Production serve() ALWAYS requires TLS.
        self.server = await asyncio.start_server(relay.handle, "127.0.0.1", 0, limit=1024)
        self.port = self.server.sockets[0].getsockname()[1]
        self.clients = []

    async def asyncTearDown(self):
        for reader, writer in self.clients:
            writer.close()
        await asyncio.sleep(.05)
        self.server.close()
        await self.server.wait_closed()
        for p in list(relay.connections):
            p.close()

    async def packet(self, client, obj):
        client[1].write((json.dumps(obj)+"\n").encode())
        await client[1].drain()

    async def read(self, client):
        return json.loads(await asyncio.wait_for(client[0].readline(), 2))

    async def join(self, role, token=TOKEN, room="test"):
        client = await asyncio.open_connection("127.0.0.1", self.port)
        self.clients.append(client)
        await self.packet(client, {"v":1, "type":"hello", "role":role, "room":room, "token":token})
        return client, await self.read(client)

    async def test_auth_route_disconnect_and_slot_reuse(self):
        host, ack = await self.join("host")
        self.assertEqual(ack["slot"], 0)
        bad, ack = await self.join("pad", "wrong-token-that-is-long-enough")
        self.assertEqual(ack["type"], "error")
        pad, ack = await self.join("pad")
        self.assertEqual(ack["slot"], 1)
        self.assertTrue((await self.read(host))["present"])
        await self.packet(pad, {"type":"input", "seq":0, "buttons":32768, "x":-80, "y":40})
        state = await self.read(host)
        self.assertEqual((state["slot"],state["buttons"],state["x"]), (1,32768,-80))
        self.assertEqual((await self.read(pad))["type"], "ack")
        pad[1].close()
        self.assertFalse((await self.read(host))["present"])
        again, ack = await self.join("pad")
        self.assertEqual(ack["slot"], 1)

    async def test_room_capacity_and_host_exclusivity(self):
        host, _ = await self.join("host")
        second, ack = await self.join("host")
        self.assertEqual(ack["type"],"error")
        for expected in (1,2,3):
            pad, ack = await self.join("pad")
            self.assertEqual(ack["slot"], expected)
            await self.read(host)
        full, ack = await self.join("pad")
        self.assertEqual(ack["type"],"error")

    async def test_replay_rejected_and_neutralized(self):
        host, _ = await self.join("host")
        pad, _ = await self.join("pad")
        await self.read(host)
        packet = {"type":"input", "seq":9, "buttons":65535, "x":0, "y":0}
        await self.packet(pad,packet)
        await self.read(host)
        await self.read(pad)
        await self.packet(pad,packet)
        self.assertEqual((await self.read(pad))["type"],"error")
        self.assertFalse((await self.read(host))["present"])

    async def test_host_disconnect_closes_pads(self):
        host, _ = await self.join("host")
        pad, _ = await self.join("pad")
        await self.read(host)
        host[1].close()
        self.assertEqual(await asyncio.wait_for(pad[0].readline(),2),b"")

    async def test_oversize_rejected(self):
        client = await asyncio.open_connection("127.0.0.1",self.port)
        self.clients.append(client)
        client[1].write(b"x"*1100+b"\n");await client[1].drain()
        self.assertEqual((await self.read(client))["type"],"error")


class TlsTests(unittest.IsolatedAsyncioTestCase):
    @classmethod
    def setUpClass(cls):
        cls.directory = tempfile.TemporaryDirectory(prefix="goldenballoon-tls-test-")
        cls.cert = Path(cls.directory.name)/"cert.pem"
        cls.key = Path(cls.directory.name)/"key.pem"
        subprocess.run(["openssl","req","-x509","-newkey","rsa:2048","-nodes","-days","1",
                        "-subj","/CN=localhost","-addext","subjectAltName=DNS:localhost",
                        "-keyout",str(cls.key),"-out",str(cls.cert)],check=True,capture_output=True)

    @classmethod
    def tearDownClass(cls):
        cls.directory.cleanup()

    async def test_tls_authentication_and_hostname(self):
        context=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        context.minimum_version=ssl.TLSVersion.TLSv1_2
        context.load_cert_chain(self.cert,self.key)
        server=await asyncio.start_server(relay.handle,"127.0.0.1",0,ssl=context,limit=1024)
        port=server.sockets[0].getsockname()[1]
        client=ssl.create_default_context(cafile=str(self.cert))
        try:
            reader,writer=await asyncio.open_connection("127.0.0.1",port,ssl=client,server_hostname="localhost")
            writer.write((json.dumps({"v":1,"type":"hello","role":"host","room":"tls-test","token":TOKEN})+"\n").encode())
            await writer.drain()
            self.assertEqual(json.loads(await reader.readline())["type"],"ready")
            writer.close();await writer.wait_closed()
            # Disable expected server-side debug noise from the rejected TLS peer.
            loop=asyncio.get_running_loop();debug=loop.get_debug();loop.set_debug(False)
            try:
                with self.assertRaises(ssl.SSLCertVerificationError):
                    await asyncio.open_connection("127.0.0.1",port,ssl=client,server_hostname="wrong.example")
                with self.assertRaises(ssl.SSLCertVerificationError):
                    await asyncio.open_connection("127.0.0.1",port,ssl=ssl.create_default_context(),server_hostname="localhost")
                await asyncio.sleep(.05)
            finally:
                loop.set_debug(debug)
        finally:
            server.close();await server.wait_closed()


if __name__ == "__main__":
    unittest.main()
