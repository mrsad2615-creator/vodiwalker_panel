import asyncio
import unittest
import uuid

import tcp_relay


class _FakeTransport:
    def get_write_buffer_size(self):
        return 0


class _FakeWriter:
    def __init__(self, on_eof=None):
        self.transport = _FakeTransport()
        self.data = bytearray()
        self.eof = False
        self.on_eof = on_eof

    def write(self, data):
        self.data.extend(data)

    def can_write_eof(self):
        return True

    def write_eof(self):
        self.eof = True
        if self.on_eof:
            self.on_eof()

    async def drain(self):
        return None


async def _allowed(_uid, _size):
    return True


async def _not_allowed(_uid, _size):
    return False


async def _no_throttle(_uid, _size):
    return None


class TcpRelayTests(unittest.IsolatedAsyncioTestCase):
    async def test_vless_header_survives_fragmentation_and_leaves_payload_for_relay(self):
        reader = asyncio.StreamReader()
        client_id = uuid.uuid4()
        host = b"example.org"
        header = (
            b"\x00"
            + client_id.bytes
            + b"\x00"  # no addons
            + b"\x01"  # TCP CONNECT
            + (443).to_bytes(2, "big")
            + b"\x02"  # domain address
            + bytes([len(host)])
            + host
        )

        async def fragment_input():
            for offset in range(0, len(header), 3):
                reader.feed_data(header[offset : offset + 3])
                await asyncio.sleep(0)
            reader.feed_data(b"first application payload")
            reader.feed_eof()

        feeder = asyncio.create_task(fragment_input())
        parsed_uuid, command, address, port, consumed_header = await tcp_relay._read_vless_tcp_header(reader)
        await feeder

        self.assertEqual(str(client_id), parsed_uuid)
        self.assertEqual(1, command)
        self.assertEqual("example.org", address)
        self.assertEqual(443, port)
        self.assertEqual(header, consumed_header)
        self.assertEqual(b"first application payload", await reader.read(1024))

    async def test_client_half_close_still_receives_target_final_response(self):
        client_reader = asyncio.StreamReader()
        target_reader = asyncio.StreamReader()
        client_reader.feed_data(b"request body")
        client_reader.feed_eof()

        def target_saw_eof():
            target_reader.feed_data(b"final response")
            target_reader.feed_eof()

        target_writer = _FakeWriter(on_eof=target_saw_eof)
        client_writer = _FakeWriter()

        completed = await tcp_relay._relay_bidirectional(
            tcp_relay._pipe_client_to_target(
                client_reader, target_writer, "test", "uid", _allowed, _no_throttle
            ),
            tcp_relay._pipe_target_to_client(
                target_reader, client_writer, "test", "uid", _allowed, _no_throttle
            ),
        )

        self.assertTrue(completed)
        self.assertEqual(b"request body", target_writer.data)
        self.assertEqual(b"\x00\x00final response", client_writer.data)
        self.assertTrue(target_writer.eof)
        self.assertTrue(client_writer.eof)

    async def test_quota_denial_aborts_the_opposite_pump(self):
        client_reader = asyncio.StreamReader()
        client_reader.feed_data(b"over-quota")
        client_reader.feed_eof()
        target_reader = asyncio.StreamReader()
        target_writer = _FakeWriter()
        client_writer = _FakeWriter()

        completed = await tcp_relay._relay_bidirectional(
            tcp_relay._pipe_client_to_target(
                client_reader, target_writer, "test", "uid", _not_allowed, _no_throttle
            ),
            tcp_relay._pipe_target_to_client(
                target_reader, client_writer, "test", "uid", _allowed, _no_throttle
            ),
        )

        self.assertFalse(completed)
        self.assertEqual(b"", target_writer.data)
        self.assertFalse(target_writer.eof)


if __name__ == "__main__":
    unittest.main()
