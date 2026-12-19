#!/usr/bin/env python3
"""Compile AndroidManifest.xml to binary AXML and write a minimal resources.arsc.

Replaces aapt2 for this project: the app builds its UI in code, so the only
resource is the launcher icon (res/mipmap/ic_launcher.png -> @mipmap/ic_launcher = 0x7f010000).

usage: apkres.py AndroidManifest.xml out/AndroidManifest.xml out/resources.arsc PACKAGE
"""
import struct
import sys
import xml.etree.ElementTree as ET

ANDROID_NS = "http://schemas.android.com/apk/res/android"

# android.R.attr ids (from android.jar, API 34)
ATTR = {
    "theme": 0x01010000, "label": 0x01010001, "icon": 0x01010002, "name": 0x01010003,
    "permission": 0x01010006, "exported": 0x01010010, "launchMode": 0x0101001d,
    "screenOrientation": 0x0101001e, "configChanges": 0x0101001f, "mimeType": 0x01010026,
    "scheme": 0x01010027, "host": 0x01010028, "pathPrefix": 0x0101002b, "pathPattern": 0x0101002c,
    "minSdkVersion": 0x0101020c, "versionCode": 0x0101021b, "versionName": 0x0101021c,
    "windowSoftInputMode": 0x0101022b, "targetSdkVersion": 0x01010270, "allowBackup": 0x01010280,
    "supportsRtl": 0x010103af, "usesCleartextTraffic": 0x010104ec,
}
REFS = {
    "@android:style/Theme.Material.NoActionBar": 0x0103022E,
    "@android:style/Theme.DeviceDefault.NoActionBar": 0x01030129,
    "@mipmap/ic_launcher": 0x7F010000,
}
INT_ATTRS = {"versionCode", "minSdkVersion", "targetSdkVersion"}
BOOL_ATTRS = {"exported", "allowBackup", "supportsRtl", "usesCleartextTraffic"}
LAUNCH = {"standard": 0, "singleTop": 1, "singleTask": 2, "singleInstance": 3}
CONFIG = {"mcc": 0x1, "mnc": 0x2, "locale": 0x4, "touchscreen": 0x8, "keyboard": 0x10, "keyboardHidden": 0x20,
          "navigation": 0x40, "orientation": 0x80, "screenLayout": 0x100, "uiMode": 0x200, "screenSize": 0x400,
          "smallestScreenSize": 0x800, "density": 0x1000, "layoutDirection": 0x2000, "fontScale": 0x40000000}
SOFT = {"stateUnspecified": 0, "stateUnchanged": 1, "stateHidden": 2, "stateAlwaysHidden": 3, "stateVisible": 4,
        "stateAlwaysVisible": 5, "adjustUnspecified": 0x00, "adjustResize": 0x10, "adjustPan": 0x20, "adjustNothing": 0x30}

T_REF, T_STRING, T_INT_DEC, T_INT_HEX, T_BOOL = 0x01, 0x03, 0x10, 0x11, 0x12


def pad4(b):
    return b + b"\0" * ((4 - len(b) % 4) % 4)


def string_pool(strings, utf8=False):
    offsets, data = [], b""
    for s in strings:
        offsets.append(len(data))
        if utf8:
            enc = s.encode("utf-8")
            assert len(s) < 128 and len(enc) < 128
            data += bytes([len(s), len(enc)]) + enc + b"\0"
        else:
            enc = s.encode("utf-16-le")
            n = len(enc) // 2
            assert n < 0x8000
            data += struct.pack("<H", n) + enc + b"\0\0"
    data = pad4(data)
    header_size = 28
    strings_start = header_size + 4 * len(strings)
    size = strings_start + len(data)
    hdr = struct.pack("<HHIIIIII", 0x0001, header_size, size, len(strings), 0, 0x100 if utf8 else 0, strings_start, 0)
    return hdr + b"".join(struct.pack("<I", o) for o in offsets) + data


def typed(attr, value):
    """Return (dataType, data, raw_is_string)."""
    if value in REFS:
        return T_REF, REFS[value], False
    if attr in BOOL_ATTRS:
        return T_BOOL, 0xFFFFFFFF if value == "true" else 0, False
    if attr in INT_ATTRS:
        return T_INT_DEC, int(value), False
    if attr == "launchMode":
        return T_INT_DEC, LAUNCH[value], False
    if attr == "configChanges":
        v = 0
        for p in value.split("|"):
            v |= CONFIG[p]
        return T_INT_HEX, v, False
    if attr == "windowSoftInputMode":
        v = 0
        for p in value.split("|"):
            v |= SOFT[p]
        return T_INT_HEX, v, False
    return T_STRING, None, True


def compile_manifest(path, package):
    tree = ET.parse(path)
    root = tree.getroot()
    if root.get("package") is None:
        root.set("package", package)

    # collect attributes and strings
    elements = list(root.iter())
    res_attr_names = []
    for el in elements:
        for k in el.attrib:
            if k.startswith("{%s}" % ANDROID_NS):
                n = k.split("}")[1]
                if n not in ATTR:
                    raise SystemExit("unknown android attribute: " + n)
                if n not in res_attr_names:
                    res_attr_names.append(n)
    res_attr_names.sort(key=lambda n: ATTR[n])
    strings = list(res_attr_names)

    def sidx(s):
        if s not in strings:
            strings.append(s)
        return strings.index(s)

    sidx("android"); sidx(ANDROID_NS)
    for el in elements:
        sidx(el.tag)
        for k, v in el.attrib.items():
            if k.startswith("{"):
                n = k.split("}")[1]
                t, _, raw = typed(n, v)
                if raw:
                    sidx(v)
            else:
                sidx(k); sidx(v)

    chunks = []
    line = [1]

    def node_header(t, ext):
        size = 16 + len(ext)
        return struct.pack("<HHIII", t, 16, size, line[0], 0xFFFFFFFF) + ext

    ns_ext = struct.pack("<II", sidx("android"), sidx(ANDROID_NS))
    chunks.append(node_header(0x0100, ns_ext))

    def emit(el):
        attrs = []
        for k, v in el.attrib.items():
            if k.startswith("{"):
                n = k.split("}")[1]
                t, d, raw = typed(n, v)
                if raw:
                    d = sidx(v)
                attrs.append((ATTR[n], sidx(ANDROID_NS), sidx(n), sidx(v) if raw else 0xFFFFFFFF, t, d))
            else:
                attrs.append((0xFFFFFFFF + 1, 0xFFFFFFFF, sidx(k), sidx(v), T_STRING, sidx(v)))
        # framework attributes sorted by resource id, plain ones after
        attrs.sort(key=lambda a: a[0])
        body = b""
        for _, ns, name, raw, t, d in attrs:
            body += struct.pack("<IIIHBBI", ns, name, raw, 8, 0, t, d & 0xFFFFFFFF)
        id_index = 0
        ext = struct.pack("<IIHHHHHH", 0xFFFFFFFF, sidx(el.tag), 0x14, 0x14, len(attrs), id_index, 0, 0) + body
        chunks.append(node_header(0x0102, ext))
        line[0] += 1
        for ch in el:
            emit(ch)
        chunks.append(node_header(0x0103, struct.pack("<II", 0xFFFFFFFF, sidx(el.tag))))
        line[0] += 1

    emit(root)
    chunks.append(node_header(0x0101, ns_ext))

    pool = string_pool(strings)
    resmap = struct.pack("<HHI", 0x0180, 8, 8 + 4 * len(res_attr_names)) + b"".join(struct.pack("<I", ATTR[n]) for n in res_attr_names)
    body = pool + resmap + b"".join(chunks)
    return struct.pack("<HHI", 0x0003, 8, 8 + len(body)) + body


def resources_arsc(package):
    values = string_pool(["res/mipmap/ic_launcher.png"], utf8=True)
    type_strings = string_pool(["mipmap"])
    key_strings = string_pool(["ic_launcher"])
    # typeSpec
    spec = struct.pack("<HHIBBHI", 0x0202, 16, 16 + 4, 1, 0, 0, 1) + struct.pack("<I", 0)
    # type (default config)
    config = struct.pack("<I", 64) + b"\0" * 60
    header_size = 20 + len(config)
    entries_start = header_size + 4
    entry = struct.pack("<HHI", 8, 0, 0) + struct.pack("<HBBI", 8, 0, T_STRING, 0)
    ttype = struct.pack("<HHIBBHII", 0x0201, header_size, entries_start + len(entry), 1, 0, 0, 1, entries_start) + config
    ttype += struct.pack("<I", 0) + entry
    name = package.encode("utf-16-le")[:254].ljust(256, b"\0")
    pkg_header_size = 288
    type_off = pkg_header_size
    key_off = type_off + len(type_strings)
    pkg_hdr = struct.pack("<HHII", 0x0200, pkg_header_size, 0, 0x7F) + name + struct.pack("<IIIII", type_off, 1, key_off, 1, 0)
    pkg_body = type_strings + key_strings + spec + ttype
    pkg = pkg_hdr + pkg_body
    pkg = pkg[:4] + struct.pack("<I", len(pkg)) + pkg[8:]
    table_body = values + pkg
    return struct.pack("<HHII", 0x0002, 12, 12 + len(table_body), 1) + table_body


if __name__ == "__main__":
    src, out_manifest, out_arsc, package = sys.argv[1:5]
    with open(out_manifest, "wb") as f:
        f.write(compile_manifest(src, package))
    with open(out_arsc, "wb") as f:
        f.write(resources_arsc(package))
