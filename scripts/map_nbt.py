"""Small big-endian NBT codec used to write an offline Minecraft world (no game process)."""
import io
import struct


def read_nbt(data):
    stream = io.BytesIO(data)
    def number(fmt):
        size = struct.calcsize(fmt); raw = stream.read(size)
        if len(raw) != size: raise ValueError("Truncated NBT")
        return struct.unpack(fmt, raw)[0]
    def string(): return stream.read(number(">H")).decode("utf-8")
    def payload(kind):
        if kind in range(1, 7): return number({1:">b",2:">h",3:">i",4:">q",5:">f",6:">d"}[kind])
        if kind == 7: return stream.read(number(">i"))
        if kind == 8: return string()
        if kind == 9:
            child, length = number(">B"), number(">i")
            return child, [payload(child) for _ in range(length)]
        if kind == 10:
            result = {}
            while True:
                child = number(">B")
                if child == 0: return result
                name = string(); result[name] = (child, payload(child))
        if kind in (11, 12): return [number(">i" if kind == 11 else ">q") for _ in range(number(">i"))]
        raise ValueError("Unsupported NBT type: " + str(kind))
    kind = number(">B"); name = string(); result = payload(kind)
    if stream.read(): raise ValueError("Trailing NBT bytes")
    return kind, name, result


def write_nbt(root):
    stream = io.BytesIO()
    def number(fmt, value): stream.write(struct.pack(fmt, value))
    def string(value):
        raw = value.encode("utf-8"); number(">H", len(raw)); stream.write(raw)
    def payload(kind, value):
        if kind in range(1, 7): number({1:">b",2:">h",3:">i",4:">q",5:">f",6:">d"}[kind], value)
        elif kind == 7: number(">i", len(value)); stream.write(value)
        elif kind == 8: string(value)
        elif kind == 9:
            child, values = value; number(">B", child); number(">i", len(values))
            for item in values: payload(child, item)
        elif kind == 10:
            for name, (child, item) in value.items(): number(">B", child); string(name); payload(child, item)
            number(">B", 0)
        elif kind in (11, 12):
            number(">i", len(value))
            for item in value:
                if kind == 12 and item >= 1 << 63: item -= 1 << 64
                number(">i" if kind == 11 else ">q", item)
        else: raise ValueError("Unsupported NBT type: " + str(kind))
    kind, name, value = root; number(">B", kind); string(name); payload(kind, value)
    return stream.getvalue()
