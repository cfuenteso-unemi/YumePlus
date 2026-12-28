"""Small, dependency-free reader for Android .dex files inside an APK, .cs3 or .jar (all are zip files).

It answers two questions for the compatibility scan (see README.md):
  * which classes a host app defines, with their superclass, interfaces, methods and fields;
  * which classes, methods and fields a plugin refers to.
Only the dex header, string/type/proto/field/method id tables and class_data are read (dex format spec,
https://source.android.com/docs/core/runtime/dex-format). Bytecode is not decoded.
"""
import struct
import zipfile

NO_INDEX = 0xFFFFFFFF


def _uleb128(buf, pos):
    value = shift = 0
    while True:
        byte = buf[pos]
        pos += 1
        value |= (byte & 0x7F) << shift
        shift += 7
        if byte < 0x80:
            return value, pos


class Dex:
    """One classes*.dex. Type names are dex descriptors, e.g. `Lkotlin/Unit;`; members are `name(args)ret` / `name:type`."""

    def __init__(self, data):
        self.data = data
        (self.string_count, self.string_off, self.type_count, self.type_off, self.proto_count, self.proto_off,
         self.field_count, self.field_off, self.method_count, self.method_off,
         self.class_count, self.class_off) = struct.unpack_from('<12I', data, 0x38)
        self._strings = {}

    def _u32(self, off):
        return struct.unpack_from('<I', self.data, off)[0]

    def string(self, i):
        if i not in self._strings:
            _, start = _uleb128(self.data, self._u32(self.string_off + 4 * i))
            end = self.data.index(b'\0', start)
            self._strings[i] = self.data[start:end].decode('utf-8', 'replace')
        return self._strings[i]

    def type_name(self, i):
        return self.string(self._u32(self.type_off + 4 * i))

    def _type_list(self, off):
        if not off:
            return []
        n = self._u32(off)
        return [self.type_name(struct.unpack_from('<H', self.data, off + 4 + 2 * k)[0]) for k in range(n)]

    def proto(self, i):
        _, ret, params = struct.unpack_from('<3I', self.data, self.proto_off + 12 * i)
        return '(' + ''.join(self._type_list(params)) + ')' + self.type_name(ret)

    def method(self, i):
        cls, proto, name = struct.unpack_from('<HHI', self.data, self.method_off + 8 * i)
        return self.type_name(cls), self.string(name), self.proto(proto)

    def field(self, i):
        cls, typ, name = struct.unpack_from('<HHI', self.data, self.field_off + 8 * i)
        return self.type_name(cls), self.string(name), self.type_name(typ)

    def classes(self):
        """{descriptor: {'super', 'ifs', 'm': {name+proto}, 'f': {name:type}}} for every class defined here."""
        out = {}
        for k in range(self.class_count):
            cls, _, sup, ifs, _, _, data, _ = struct.unpack_from('<8I', self.data, self.class_off + 32 * k)
            methods, fields = set(), set()
            if data:
                pos = data
                counts = []
                for _ in range(4):
                    n, pos = _uleb128(self.data, pos)
                    counts.append(n)
                for n in counts[:2]:  # static, instance fields
                    idx = 0
                    for _ in range(n):
                        diff, pos = _uleb128(self.data, pos)
                        _, pos = _uleb128(self.data, pos)
                        idx += diff
                        _, name, typ = self.field(idx)
                        fields.add(name + ':' + typ)
                for n in counts[2:]:  # direct, virtual methods
                    idx = 0
                    for _ in range(n):
                        diff, pos = _uleb128(self.data, pos)
                        _, pos = _uleb128(self.data, pos)
                        _, pos = _uleb128(self.data, pos)
                        idx += diff
                        _, name, proto = self.method(idx)
                        methods.add(name + proto)
            out[self.type_name(cls)] = {
                'super': self.type_name(sup) if sup != NO_INDEX else None,
                'ifs': self._type_list(ifs), 'm': methods, 'f': fields,
            }
        return out

    def references(self):
        """(types, methods, fields) this dex refers to, defined here or not."""
        return ({self.type_name(i) for i in range(self.type_count)},
                {self.method(i) for i in range(self.method_count)},
                {self.field(i) for i in range(self.field_count)})


def dex_files(path):
    """Every classes*.dex in the zip at [path] (an APK, .cs3 or .jar)."""
    with zipfile.ZipFile(path) as z:
        for name in z.namelist():
            if name.endswith('.dex'):
                yield Dex(z.read(name))
