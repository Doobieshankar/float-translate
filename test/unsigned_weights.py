# Laptop testing only: Intel processors without VNNI overflow on signed 8-bit weights and garble the text.
# This copies a model with each weight and its zero point moved up by 128, as unsigned numbers: the same maths.
# Usage: python3 unsigned_weights.py model.onnx copy.onnx
import sys

INT8, UINT8 = 3, 2
data = open(sys.argv[1], "rb").read()
flip = bytes(i ^ 0x80 for i in range(256))
count = 0


def varint(at):
    value = shift = 0
    while True:
        byte = data[at]
        at += 1
        value |= (byte & 0x7F) << shift
        shift += 7
        if byte < 0x80:
            return value, at


def number(value):
    out = bytearray()
    while value > 0x7F:
        out.append(value & 0x7F | 0x80)
        value >>= 7
    return bytes(out + bytes([value]))


def rebuild(at, end, change):
    """Copies one protobuf message; change(field, start, end) returns a field's new content, or None to keep it."""
    out = []
    while at < end:
        start = at
        tag, at = varint(at)
        kind = tag & 7
        if kind == 0:
            stop = varint(at)[1]
        elif kind == 2:
            size, at = varint(at)
            stop = at + size
        else:
            stop = at + (8 if kind == 1 else 4)
        new = change(tag >> 3, at, stop)
        if new is None:
            out.append(data[start:stop])
        else:
            out.append(number(tag) + (number(len(new)) if kind == 2 else b"") + new)
        at = stop
    return b"".join(out)


def tensor(start, end):
    global count
    kind = []
    rebuild(start, end, lambda field, a, b: kind.append(varint(a)[0]) if field == 2 else None)
    if kind != [INT8]:
        return None
    count += 1

    def change(field, a, b):
        if field == 2:
            return number(UINT8)
        if field == 9:  # raw bytes
            return data[a:b].translate(flip)
        if field == 5:  # a packed list of numbers
            values = []
            while a < b:
                value, a = varint(a)
                values.append(number((value + 128) & 0xFF))
            return b"".join(values)

    return rebuild(start, end, change)


def attribute(field, a, b):
    return tensor(a, b) if field == 5 else rebuild(a, b, graph) if field == 6 else None


def node(field, a, b):
    return rebuild(a, b, attribute) if field == 5 else None


def graph(field, a, b):
    return tensor(a, b) if field == 5 else rebuild(a, b, node) if field == 1 else None


copy = rebuild(0, len(data), lambda field, a, b: rebuild(a, b, graph) if field == 7 else None)
open(sys.argv[2], "wb").write(copy)
print("changed", count, "tensors")
