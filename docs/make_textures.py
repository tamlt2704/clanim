#!/usr/bin/env python3
"""Generate sample textures (no third-party images): python3 docs/make_textures.py"""
import math, pathlib, struct, zlib

def png(path, w, h, pixel):
    rows = b"".join(b"\x00" + bytes(c for x in range(w) for c in pixel(x, y)) for y in range(h))
    chunk = lambda t, d: struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)
    data = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) \
        + chunk(b"IDAT", zlib.compress(rows, 9)) + chunk(b"IEND", b"")
    pathlib.Path(path).write_bytes(data)

def planet(x, y, w=1024, h=512):
    lon, lat = x / w * 2 * math.pi, (0.5 - y / h) * math.pi           # equirectangular
    px, py, pz = math.cos(lat) * math.cos(lon), math.cos(lat) * math.sin(lon), math.sin(lat)
    land = (math.sin(3 * px + 1.3) * math.cos(2.5 * py - 0.4) + 0.6 * math.sin(4 * pz + 2 * px)
            + 0.35 * math.sin(7 * py + 5 * pz) + 0.2 * math.cos(11 * px - 9 * pz))
    ice = abs(lat) > 1.25
    grid = (x % 64 == 0) or (y % 64 == 0)
    if ice:       c = (235, 240, 245)
    elif land > 0.35: c = (88 + int(40 * land), 160 - int(30 * land), 72)
    elif land > 0.25: c = (210, 195, 140)
    else:         d = max(0.0, min(1.0, 0.6 + land)); c = (20, int(70 + 60 * d), int(140 + 80 * d))
    return tuple(min(255, v + 25) for v in c) if grid else c

out = pathlib.Path(__file__).resolve().parent.parent / "public/textures"
out.mkdir(parents=True, exist_ok=True)
png(out / "planet.png", 1024, 512, planet)
print("wrote", out / "planet.png")
