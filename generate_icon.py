#!/usr/bin/env python3
"""Generate Village Builder's mod menu icon: a small plains house going up,
seen three-quarter from above the way a Minecraft inventory block is drawn,
on a slab of grass in the sky. The cobblestone course and the plank walls
stand, with a spruce door in front and a window in the gable end; the dark
oak roof is on over the far two blocks and the near end is still open; a
column of scaffolding stands against the gable with the Builder villager on
top of it, in the mod's own leather apron and gold buckle, and the gable's
top plank block is coming down into its place beside him.

Everything is at one scale, one texture pixel to one icon pixel, so the
villager is his real size beside the blocks, two blocks and a bit tall. The
scene is boxes rendered isometrically with a depth buffer; each face is a
vanilla texture (or the villager's skin cut by box UV from the game's own
villager model: vanilla's villager, the plains type, then the mod's Builder
profession overlay) sheared to the view, never resampled or smoothed. Faces
are lit top, left and right like the game's block icons, and a dark rim keeps
the silhouette against the sky and sets the villager and the falling block
apart from the house behind them at 32px.

Two other candidates stay selectable:
  B  the same house rising out of its template: walls solid but for the
     last plank block coming down, the roof still a pale outline of the
     blocks to come, the Builder beside it.
  C  the Builder at his Builder's Table (the mod's own block), both at two
     icon pixels to a texel, on a dark ground, the outline of the house the
     village plans next standing over the table.

Pure stdlib PNG reader and writer (zlib + struct) so it runs without Pillow,
the same script generated art approach as the rest of the suite.
Deterministic: re-running produces identical bytes. Source pixels are read
straight out of the vanilla Minecraft jar (and the mod's own textures).

Usage: python3 generate_icon.py [--variant A|B|C] [--out path] [path/to/minecraft.jar]
"""

import glob
import os
import struct
import sys
import zipfile
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "src/main/resources/assets/village-builder/icon.png")

_JAR = None


def minecraft_version():
    """The version this mod targets, so the icon is cut from the same jar the
    mod is built against rather than whatever happens to be cached."""
    path = os.path.join(HERE, "gradle.properties")
    if not os.path.exists(path):
        return None
    for line in open(path):
        key, sep, value = line.partition("=")
        if sep and key.strip() == "minecraft_version":
            return value.strip()
    return None


def find_jar():
    """Loom caches the remapped Minecraft jars after a build; that is where the
    vanilla art comes from. Override with a jar path argument or $MINECRAFT_JAR."""
    global _JAR
    if _JAR:
        return _JAR
    if os.environ.get("MINECRAFT_JAR"):
        _JAR = os.environ["MINECRAFT_JAR"]
        return _JAR
    cache = os.path.expanduser("~/.gradle/caches/fabric-loom")
    names = ("minecraft-merged.jar", "minecraft-client.jar")
    found = []
    version = minecraft_version()
    if version:
        for name in names:
            found += glob.glob(os.path.join(cache, version, name))
    if not found:
        for name in names:
            found += glob.glob(os.path.join(cache, "*", name))
    if not found:
        sys.exit("no cached Minecraft jar found: build the mod once, "
                 "or pass a jar path as the first argument")
    _JAR = max(found, key=os.path.getmtime)
    return _JAR


def vanilla(name):
    """Read assets/minecraft/textures/<name> out of the vanilla jar."""
    with zipfile.ZipFile(find_jar()) as jar:
        return decode_png(jar.read("assets/minecraft/textures/" + name))


def decode_png(data):
    """Minimal PNG reader: no interlacing, every colour type and bit depth
    vanilla actually ships. Returns rows of RGBA tuples."""
    pos = 8
    idat = b""
    width = height = depth = ctype = None
    palette = trns = None
    while pos < len(data):
        (length,) = struct.unpack(">I", data[pos:pos + 4])
        tag = data[pos + 4:pos + 8]
        body = data[pos + 8:pos + 8 + length]
        pos += 12 + length
        if tag == b"IHDR":
            width, height, depth, ctype, _, _, interlace = struct.unpack(">IIBBBBB", body)
            assert interlace == 0, "interlaced PNG not supported"
        elif tag == b"PLTE":
            palette = body
        elif tag == b"tRNS":
            trns = body
        elif tag == b"IDAT":
            idat += body
        elif tag == b"IEND":
            break

    channels = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[ctype]
    stride = (width * channels * depth + 7) // 8
    step = max(1, (channels * depth) // 8)
    raw = zlib.decompress(idat)
    out = bytearray(stride * height)
    prev = bytearray(stride)
    p = 0
    for y in range(height):
        filt = raw[p]
        p += 1
        line = bytearray(raw[p:p + stride])
        p += stride
        if filt == 1:
            for i in range(step, stride):
                line[i] = (line[i] + line[i - step]) & 0xFF
        elif filt == 2:
            for i in range(stride):
                line[i] = (line[i] + prev[i]) & 0xFF
        elif filt == 3:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                line[i] = (line[i] + ((a + prev[i]) >> 1)) & 0xFF
        elif filt == 4:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                b = prev[i]
                c = prev[i - step] if i >= step else 0
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                pr = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                line[i] = (line[i] + pr) & 0xFF
        out[y * stride:(y + 1) * stride] = line
        prev = line

    pixels = []
    if depth < 8:
        per = 8 // depth
        mask = (1 << depth) - 1
        for y in range(height):
            base = y * stride
            row = []
            for x in range(width):
                i = x * channels
                value = (out[base + i // per] >> (8 - depth * (i % per + 1))) & mask
                if ctype == 3:
                    r, g, b = palette[value * 3:value * 3 + 3]
                    a = trns[value] if trns and value < len(trns) else 255
                    row.append((r, g, b, a))
                else:
                    v = value * 255 // mask
                    row.append((v, v, v, 255))
            pixels.append(row)
        return pixels

    for y in range(height):
        base = y * stride
        row = []
        for x in range(width):
            i = base + x * channels
            if ctype == 6:
                row.append(tuple(out[i:i + 4]))
            elif ctype == 2:
                row.append((out[i], out[i + 1], out[i + 2], 255))
            elif ctype == 4:
                row.append((out[i], out[i], out[i], out[i + 1]))
            elif ctype == 0:
                row.append((out[i], out[i], out[i], 255))
            else:
                r, g, b = palette[out[i] * 3:out[i] * 3 + 3]
                a = trns[out[i]] if trns and out[i] < len(trns) else 255
                row.append((r, g, b, a))
        pixels.append(row)
    return pixels


def write_png(path, pixels):
    """pixels: rows of RGBA tuples."""
    height = len(pixels)
    width = len(pixels[0])
    raw = b"".join(b"\x00" + b"".join(bytes(px) for px in row) for row in pixels)

    def chunk(tag, body):
        c = tag + body
        return struct.pack(">I", len(body)) + c + struct.pack(">I", zlib.crc32(c))

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    png = (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr)
           + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(png)
    print("wrote %s (%dx%d)" % (path, width, height))




def paste(canvas, sprite, left, top):
    """Lay a sprite on the canvas, its transparent pixels left out."""
    for y, row in enumerate(sprite):
        for x, px in enumerate(row):
            if px[3] > 0 and 0 <= top + y < len(canvas) and 0 <= left + x < len(canvas[0]):
                canvas[top + y][left + x] = px


def crop(pixels, left, top, width, height):
    return [row[left:left + width] for row in pixels[top:top + height]]


def mod_texture(name):
    """Read one of the mod's own textures, under its assets/<id>/textures/."""
    with open(os.path.join(HERE, "src/main/resources/assets/village-builder/textures/" + name), "rb") as f:
        return decode_png(f.read())


def shade(px, factor):
    return (min(255, int(px[0] * factor)), min(255, int(px[1] * factor)),
            min(255, int(px[2] * factor)), px[3])


def tint(px, colour):
    return (px[0] * colour[0] // 255, px[1] * colour[1] // 255,
            px[2] * colour[2] // 255, px[3])


def mix(a, b, t):
    """a, t of the way toward b."""
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3)) + (255,)


SIZE = 128
WORK = 200  # the scene is drawn on a bigger sheet, then framed to SIZE
SKY = (0x8E, 0xB4, 0xEC, 0xFF)
NIGHT = (0x1E, 0x22, 0x30, 0xFF)
RIM = (0x16, 0x12, 0x0C, 0xFF)
GHOST = (0xFF, 0xFF, 0xFF, 0xFF)
PLAN = (0x9C, 0xE4, 0xFF, 0xFF)
GRASS_TINT = (0x91, 0xBD, 0x59)
TOP, LEFT, RIGHT = 1.0, 0.82, 0.6
ROOF = "dark_oak_planks"
RIMMED = ("villager", "falling")   # things rimmed apart from what is behind them


def rimmed(thing):
    return thing is not None and thing.startswith(RIMMED)


B = 16      # a block is sixteen texels, and a texel is one icon pixel


class Canvas:
    """The isometric view of a Minecraft inventory block: x runs down to the
    right, z down to the left, y up, one texel to a unit, so blocks and the
    villager share one scale. Faces are textures laid texel for texel, sheared
    to the view and never resampled; a depth buffer sorts what hides what, and
    every pixel remembers which thing drew it so the villager can be rimmed
    apart from the house behind him.

    In ghost mode boxes go to a second buffer instead: the blocks a template
    still asks for, drawn as a pale wash with a bright line round every block
    face, the way a structure outline shows where blocks will go."""

    def __init__(self, ox, oy, sky=SKY):
        self.ox, self.oy = ox, oy
        self.sky = sky
        self.px = [[sky] * WORK for _ in range(WORK)]
        self.depth = [[None] * WORK for _ in range(WORK)]
        self.who = [[None] * WORK for _ in range(WORK)]
        self.ghost = [[None] * WORK for _ in range(WORK)]
        self.thing = "scene"
        self.ghosting = False
        self.k = 1              # icon pixels to a texel
        self.at = (0, 0, 0)     # where the model's origin is, in icon pixels

    def put(self, sx, sy, d, colour, edge=False, plane=None):
        if not (0 <= sx < WORK and 0 <= sy < WORK and colour[3]):
            return
        if self.ghosting:
            g = self.ghost[sy][sx]
            if g is None or d >= g[0]:
                self.ghost[sy][sx] = (d, edge, plane)
            return
        if self.depth[sy][sx] is None or d >= self.depth[sy][sx]:
            self.depth[sy][sx] = d
            self.px[sy][sx] = colour
            self.who[sy][sx] = self.thing

    def box(self, x0, y0, z0, w, h, d, left, right=None, top=None, hollow=False):
        """A box from (x0, y0, z0), w along x, h up, d along z. left is the
        texture of the face toward +z, right of the face toward +x, top of
        the face toward +y. A hollow box (the open frame of scaffolding) also
        draws its far faces, seen through the near ones' gaps."""
        right = right or left
        top = top or left
        k, (ax, ay, az) = self.k, self.at
        x0, y0, z0, w, h, d = x0 * k + ax, y0 * k + ay, z0 * k + az, w * k, h * k, d * k
        x1, y1, z1 = x0 + w, y0 + h, z0 + d
        xs = [x - z for x in (x0, x1) for z in (z0, z1)]
        ys = [(x + z) / 2 - y for x in (x0, x1) for z in (z0, z1) for y in (y0, y1)]
        planes = [("top", y1), ("right", x1), ("left", z1)]
        if hollow:
            planes += [("top", y0), ("right", x0), ("left", z0)]
        for sy in range(int(min(ys)) + self.oy - 1, int(max(ys)) + self.oy + 2):
            for sx in range(int(min(xs)) + self.ox - 1, int(max(xs)) + self.ox + 1):
                X = sx - self.ox + 0.5
                Y = sy - self.oy + 0.5
                for name, p in planes:
                    if name == "top":
                        s = 2 * (Y + p)
                        x, z = (s + X) / 2, (s - X) / 2
                        if x0 <= x < x1 and z0 <= z < z1:
                            self.face(sx, sy, x + p + z, top, x - x0, z - z0, w, d, TOP, (name, p))
                    elif name == "right":
                        z = p - X
                        y = (p + z) / 2 - Y
                        if z0 <= z < z1 and y0 <= y < y1:
                            self.face(sx, sy, p + y + z, right, z1 - z, y1 - y, d, h, RIGHT, (name, p))
                    else:
                        x = X + p
                        y = (x + p) / 2 - Y
                        if x0 <= x < x1 and y0 <= y < y1:
                            self.face(sx, sy, x + y + p, left, x - x0, y1 - y, w, h, LEFT, (name, p))

    def face(self, sx, sy, d, tex, u, v, uw, vh, light, plane=None):
        edge = u < 1 or v < 1 or u >= uw - 1 or v >= vh - 1
        u, v = int(u / self.k), int(v / self.k)
        self.put(sx, sy, d, shade(tex[v % len(tex)][u % len(tex[0])], light), edge, plane)

    def picture(self, ghost_fill=0.25, nudge=(0, 0), merged=False, ghost=GHOST):
        """The scene rimmed: a dark line round the whole of it against the
        sky, and round the villagers wherever they stand; then any template
        blocks washed over what they stand in front of; then framed, the
        middle of what was drawn in the middle of the icon (nudged by nudge).
        A merged outline lines only the creases of the template's shape, not
        every block in it."""
        px, who, size = self.px, self.who, WORK
        out = [row[:] for row in px]
        for y in range(size):
            for x in range(size):
                me = who[y][x]
                if rimmed(me):
                    continue
                for dy, dx in ((-1, 0), (1, 0), (0, -1), (0, 1)):
                    if 0 <= y + dy < size and 0 <= x + dx < size:
                        them = who[y + dy][x + dx]
                        if (me is None and them is not None) or (rimmed(them) and them != me):
                            out[y][x] = RIM
                            break
        for y in range(size):
            for x in range(size):
                g = self.ghost[y][x]
                if g is None:
                    continue
                solid = self.depth[y][x]
                if solid is not None and (solid > g[0] or rimmed(who[y][x])):
                    continue
                edge = g[1]
                if merged:
                    edge = any(not (0 <= y + dy < size and 0 <= x + dx < size)
                               or self.ghost[y + dy][x + dx] is None
                               or self.ghost[y + dy][x + dx][2] != g[2]
                               for dy, dx in ((-1, 0), (1, 0), (0, -1), (0, 1)))
                out[y][x] = ghost if edge else mix(out[y][x], ghost, ghost_fill)
        drawn = [(x, y) for y in range(size) for x in range(size)
                 if who[y][x] is not None or self.ghost[y][x] is not None]
        xs = [p[0] for p in drawn]
        ys = [p[1] for p in drawn]
        left = (min(xs) + max(xs) + 1 - SIZE) // 2 - nudge[0]
        top = (min(ys) + max(ys) + 1 - SIZE) // 2 - nudge[1]
        return [row[left:left + SIZE] for row in out[top:top + SIZE]]


# The villager, cut from the game's own model by box UV.

def faces(skin, u, v, w, h, d, mirror=False):
    """The front, left side and top of a model box, cut from the skin by box
    UV: front at (u + d, v + d), the entity's left side beside it at
    (u + d + w, v + d), top at (u + d, v). A mirrored box (the game's left
    leg) shows its right side flipped instead."""
    front = crop(skin, u + d, v + d, w, h)
    side = crop(skin, u + d + w, v + d, d, h)
    top = crop(skin, u + d, v, w, d)
    if mirror:
        front = [r[::-1] for r in front]
        side = [r[::-1] for r in crop(skin, u, v + d, d, h)]
        top = [r[::-1] for r in top]
    return front, side, top


def villager_skin(profession=None):
    """The villager's skin as the game layers it: base, then the plains biome
    type, then a profession's clothes on top. The Builder's are the mod's own
    overlay, its leather apron and gold buckle."""
    skin = [row[:] for row in vanilla("entity/villager/villager.png")]
    layers = [vanilla("entity/villager/type/plains.png")]
    if profession == "builder":
        layers.append(mod_texture("entity/villager/profession/builder.png"))
    elif profession:
        layers.append(vanilla("entity/villager/profession/%s.png" % profession))
    for layer in layers:
        paste(skin, layer, 0, 0)
    return skin


def villager(c, x, y, z, profession="builder"):
    """A villager at his real size, 34 texels tall (two blocks and a bit),
    facing +z toward the viewer's left, his feet at (x, y, z) on his back
    left corner. His boxes are the game's own villager model's, the folded
    arms set square in front of his chest."""
    skin = villager_skin(profession)
    c.thing = "villager"
    c.box(x, y, z + 1, 4, 12, 4, *faces(skin, 0, 22, 4, 12, 4))              # right leg
    c.box(x + 4, y, z + 1, 4, 12, 4, *faces(skin, 0, 22, 4, 12, 4, True))    # left leg
    c.box(x, y + 12, z, 8, 12, 6, *faces(skin, 16, 20, 8, 12, 6))            # body
    c.box(x, y + 4, z, 8, 20, 6, *faces(skin, 0, 38, 8, 20, 6))              # robe, the apron on it
    c.box(x, y + 24, z - 1, 8, 10, 8, *faces(skin, 0, 0, 8, 10, 8))          # head
    c.box(x + 3, y + 25, z + 7, 2, 4, 2, *faces(skin, 24, 0, 2, 4, 2))       # nose
    c.box(x - 4, y + 15, z + 4, 4, 7, 4, *faces(skin, 44, 22, 4, 8, 4))      # right arm
    c.box(x + 8, y + 15, z + 4, 4, 7, 4, *faces(skin, 44, 22, 4, 8, 4, True))  # left arm
    c.box(x, y + 15, z + 6, 8, 4, 3, *faces(skin, 40, 38, 8, 4, 4))          # folded forearms
    c.thing = "scene"


# The blocks: a small plains house, a cobblestone course, oak planks walls
# between oak log posts, a door and windows, a spruce stair roof.

def textures():
    t = {n: vanilla("block/%s.png" % n) for n in (
        "oak_planks", "cobblestone",
        "glass", "spruce_door_top", "spruce_door_bottom", "scaffolding_side",
        "scaffolding_top", "grass_block_side", "grass_block_top")}
    t["grass_top"] = [[tint(p, GRASS_TINT) for p in row] for row in t["grass_block_top"]]
    t["roof"] = vanilla("block/%s.png" % ROOF)
    t["table_side"] = mod_texture("block/builders_table_side.png")
    t["table_top"] = mod_texture("block/builders_table_top.png")
    return t


def cube(c, t, kind, bx, by, bz, lift=0):
    """One block at block coordinates (bx, by, bz), lift texels above its
    place if it is still coming down."""
    x, y, z = bx * B, by * B + lift, bz * B
    if kind == "planks":
        c.box(x, y, z, B, B, B, t["oak_planks"])
    elif kind == "cobble":
        c.box(x, y, z, B, B, B, t["cobblestone"])
    elif kind == "roof":
        c.box(x, y, z, B, B, B, t["roof"])
    elif kind == "glass_x":
        c.box(x + B - 1, y, z, 1, B, B, [[(0x2A, 0x24, 0x1E, 0xFF)]])
        c.box(x + B - 1, y, z, 1, B, B, t["glass"])
    elif kind == "door":
        # Set back into the wall, so the doorway reads as a way in; the room
        # behind dark through its windows.
        c.box(x, y, z + 9, B, 2 * B, 1, [[(0x2A, 0x24, 0x1E, 0xFF)]])
        c.box(x, y, z + 10, B, B, 3, t["spruce_door_bottom"], t["oak_planks"], t["oak_planks"])
        c.box(x, y + B, z + 10, B, B, 3, t["spruce_door_top"], t["oak_planks"], t["oak_planks"])
    elif kind == "stair+z":
        # A roof stair climbing toward -z: full bottom half, top half at its back.
        p = t["roof"]
        c.box(x, y, z, B, 8, B, p)
        c.box(x, y + 8, z, B, 8, 8, p)
    elif kind == "stair-z":
        # The far slope's stair, climbing toward +z.
        p = t["roof"]
        c.box(x, y, z, B, 8, B, p)
        c.box(x, y + 8, z + 8, B, 8, 8, p)
    elif kind == "slab":
        c.box(x, y, z, B, 8, B, t["roof"])
    elif kind == "scaffold":
        c.box(x, y, z, B, B, B, t["scaffolding_side"], t["scaffolding_side"],
              t["scaffolding_top"], hollow=True)
    elif kind == "table":
        c.box(x, y, z, B, B, B, t["table_side"], t["table_side"], t["table_top"])


def house_blocks(W=3, D=3):
    """A small plains house W blocks along x and D along z, listed in the
    order a builder lays it: the cobblestone course, the plank walls with
    the door in the front and a window in the gable end, then the roof, the
    near slope first. Each entry is (kind, bx, by, bz)."""
    out = []
    ring = [(bx, bz) for bz in range(D) for bx in range(W)
            if bx in (0, W - 1) or bz in (0, D - 1)]
    door, window = (W // 2, D - 1), (W - 1, D // 2)
    for bx, bz in ring:
        out.append(("door" if (bx, bz) == door else "cobble", bx, 0, bz))
    for bx, bz in ring:
        if (bx, bz) == door:
            continue                                    # the door's top half
        out.append(("glass_x" if (bx, bz) == window else "planks", bx, 1, bz))
    for bx in range(W):
        out.append(("stair+z", bx, 2, D - 1))
    for bx in range(W):
        out.append(("stair-z", bx, 2, 0))
    for bz in range(1, D - 1):
        for bx in range(W):
            out.append(("planks" if bx == W - 1 else "roof", bx, 2, bz))
    for bz in range(1, D - 1):
        for bx in range(W):
            out.append(("slab", bx, 3, bz))
    return out


def falling(c, t, block, lift):
    """A block coming down into its place, lift texels above it, rimmed so it
    stands apart from the blocks it is about to join and from the others
    still coming down."""
    c.thing = "falling%d.%d.%d" % block[1:]
    cube(c, t, *block, lift=lift)
    c.thing = "scene"


def outline_blocks(c, blocks):
    """Blocks a template still asks for, each drawn in its own shape (a
    stair as a stair, a slab as a slab) as a pale template outline."""
    c.ghosting = True
    for kind, bx, by, bz in blocks:
        x, y, z = bx * B, by * B, bz * B
        if kind == "stair+z":
            c.box(x, y, z, B, 8, B, [[GHOST]])
            c.box(x, y + 8, z, B, 8, 8, [[GHOST]])
        elif kind == "stair-z":
            c.box(x, y, z, B, 8, B, [[GHOST]])
            c.box(x, y + 8, z + 8, B, 8, 8, [[GHOST]])
        elif kind == "slab":
            c.box(x, y, z, B, 8, B, [[GHOST]])
        elif kind == "door":
            c.box(x, y, z, B, 2 * B, B, [[GHOST]])
        else:
            c.box(x, y, z, B, B, B, [[GHOST]])
    c.ghosting = False


def lay(c, t, blocks, ghost=()):
    """Draw solid blocks, then the ones in ghost as template outlines."""
    for block in blocks:
        cube(c, t, *block)
    if ghost:
        outline_blocks(c, ghost)


def island(c, t, x0, z0, w, d, h=8):
    """A slab of grass for the scene to stand on, floating in the sky the way
    an inventory block does."""
    gs, gt = t["grass_block_side"], t["grass_top"]
    c.box(x0, -h, z0, w, h, d, gs, gs, gt)


def variant_a(t):
    """Mid-construction: the walls up and the roof on over the far two blocks,
    the near end still open to the sky, a scaffolding tower against the
    gable with the Builder standing on top of it, and the gable's top plank
    block coming down into its place."""
    c = Canvas(100, 100)
    island(c, t, -6, -6, 4 * B + 12, 3 * B + 12)
    blocks = house_blocks()
    drop = ("planks", 2, 2, 1)
    lay(c, t, [b for b in blocks if b[2] < 2 or b[1] < 2])
    for y in range(2):
        cube(c, t, "scaffold", 3, y, 0)
    villager(c, 3 * B + 4, 2 * B, 4)
    falling(c, t, drop, 12)
    return c.picture()


def variant_b(t):
    """The house rising out of its template: the walls solid but for one last
    plank block coming down into its place, the roof still a pale outline of
    the blocks to come, the Builder beside the gable."""
    c = Canvas(100, 100)
    island(c, t, -6, -6, 3 * B + 32, 3 * B + 12)
    blocks = house_blocks()
    drop = ("planks", 2, 1, 2)
    solid = [b for b in blocks if b[2] < 2 and b != drop]
    ghost = [b for b in blocks if b not in solid]
    lay(c, t, solid, ghost=ghost)
    falling(c, t, drop, 14)
    villager(c, 3 * B + 12, 0, 2 * B + 6)
    return c.picture(ghost_fill=0.2)


def variant_c(t):
    """The Builder at his Builder's Table, both at two icon pixels to a
    texel, and over the table the plan of the house the village needs next:
    a small house drawn as a template outline, the way the table shows its
    current construction plan."""
    c = Canvas(100, 100, sky=NIGHT)
    c.k = 2
    island(c, t, -13, -3, 31, 31, h=4)
    cube(c, t, "table", 0, 0, 0)
    villager(c, -10, 0, 20)
    c.k = 0.625
    c.at = (1, 36, 1)
    outline_blocks(c, house_blocks())
    return c.picture(ghost_fill=0.35, merged=True, ghost=PLAN)


VARIANTS = {"A": variant_a, "B": variant_b, "C": variant_c}
DEFAULT = "C"


def main():
    global _JAR
    args = sys.argv[1:]
    variant, out = DEFAULT, OUT
    while args:
        a = args.pop(0)
        if a == "--variant":
            variant = args.pop(0).upper()
        elif a == "--out":
            out = args.pop(0)
        else:
            _JAR = a
    if variant not in VARIANTS:
        sys.exit("--variant is one of " + ", ".join(sorted(VARIANTS)))
    icon = VARIANTS[variant](textures())
    assert len(icon) == 128 and len(icon[0]) == 128, "mod menu icons are 128x128"
    write_png(out, icon)


if __name__ == "__main__":
    main()
