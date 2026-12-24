#!/usr/bin/env python3
"""Build the wild_waystones pack: the structures that put a waystone out in the wild.

Everything under src/main/resources/resourcepacks/wild_waystones is written by this script: the
structure templates (.nbt) and the worldgen JSON that places them. Edit the designs here and run
it again; do not edit the output by hand. Standard library only.

  python3 scripts/build_structures.py                  write the pack
  python3 scripts/build_structures.py --check          fail if the committed pack is out of date
  python3 scripts/build_structures.py --blocks R.json  also check every block state against a
                                                       Minecraft block report (data generator:
                                                       --reports, reports/blocks.json)
  python3 scripts/build_structures.py --preview DIR    also draw each template as a PNG

How the templates are laid out: y=0 is the layer that replaces the surface block, y=1 the first
layer above ground (the jigsaw convention, the same as the village shrines). A cell that is never
set is left as the world had it; air() clears it.

Every waystone carries landmark:"<kind>" on its block entity. The mod registers such a waystone
as a server-owned landmark when a player first uses it (worldgen/Landmarks.java).
"""
import argparse
import gzip
import json
import math
import os
import random
import struct
import sys
import zlib

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "src", "main", "resources")
PACK = os.path.join(RES, "resourcepacks", "wild_waystones")
VILLAGE = os.path.join(RES, "data", "sswaystones", "structure", "village")
NS = "sswaystones"

# ------------------------------------------------------------------ NBT

END, INT, STRING, LIST, COMPOUND = 0, 3, 8, 9, 10


def _read(buf, pos, tag):
    if tag == 1:
        return buf[pos], pos + 1
    if tag == 2:
        return struct.unpack(">h", buf[pos:pos + 2])[0], pos + 2
    if tag == INT:
        return struct.unpack(">i", buf[pos:pos + 4])[0], pos + 4
    if tag == 4:
        return struct.unpack(">q", buf[pos:pos + 8])[0], pos + 8
    if tag == STRING:
        n = struct.unpack(">H", buf[pos:pos + 2])[0]
        return buf[pos + 2:pos + 2 + n].decode("utf-8"), pos + 2 + n
    if tag == LIST:
        inner, n = buf[pos], struct.unpack(">i", buf[pos + 1:pos + 5])[0]
        pos += 5
        out = []
        for _ in range(n):
            value, pos = _read(buf, pos, inner)
            out.append(value)
        return out, pos
    if tag == COMPOUND:
        out = {}
        while True:
            inner = buf[pos]
            pos += 1
            if inner == END:
                return out, pos
            n = struct.unpack(">H", buf[pos:pos + 2])[0]
            name = buf[pos + 2:pos + 2 + n].decode("utf-8")
            out[name], pos = _read(buf, pos + 2 + n, inner)
    raise ValueError(f"NBT tag {tag} is not used by structure templates")


def read_nbt(path):
    buf = gzip.open(path).read()
    n = struct.unpack(">H", buf[1:3])[0]
    return _read(buf, 3 + n, COMPOUND)[0]


def _tag(value):
    if isinstance(value, bool):
        raise ValueError("no booleans in NBT: write the string \"true\"")
    if isinstance(value, int):
        return INT
    if isinstance(value, str):
        return STRING
    if isinstance(value, list):
        return LIST
    if isinstance(value, dict):
        return COMPOUND
    raise ValueError(f"cannot write {value!r}")


def _write(value):
    tag = _tag(value)
    if tag == INT:
        return struct.pack(">i", value)
    if tag == STRING:
        raw = value.encode("utf-8")
        return struct.pack(">H", len(raw)) + raw
    if tag == LIST:
        inner = _tag(value[0]) if value else END
        return bytes([inner]) + struct.pack(">i", len(value)) + b"".join(_write(v) for v in value)
    out = b""
    for name, inner in value.items():
        raw = name.encode("utf-8")
        out += bytes([_tag(inner)]) + struct.pack(">H", len(raw)) + raw + _write(inner)
    return out + bytes([END])


def nbt_bytes(root):
    return bytes([COMPOUND]) + struct.pack(">H", 0) + _write(root)


# ------------------------------------------------------------------ templates

def full(name):
    return name if ":" in name else "minecraft:" + name


def parse(spec):
    """'stone_brick_stairs[facing=north,half=top]' -> (name, {property: value})."""
    if "[" not in spec:
        return full(spec), {}
    name, rest = spec.split("[", 1)
    props = dict(p.split("=") for p in rest.rstrip("]").split(","))
    return full(name), props


AIR = "minecraft:air"


class Template:
    def __init__(self, sx, sy, sz):
        self.size = (sx, sy, sz)
        self.blocks = {}   # (x, y, z) -> (name, props, block entity nbt or None)

    def set(self, x, y, z, spec, nbt=None):
        sx, sy, sz = self.size
        if not (0 <= x < sx and 0 <= y < sy and 0 <= z < sz):
            raise ValueError(f"{spec} at {(x, y, z)} is outside {self.size}")
        name, props = parse(spec)
        self.blocks[(x, y, z)] = (name, props, nbt)

    def get(self, x, y, z):
        entry = self.blocks.get((x, y, z))
        return entry[0] if entry else None

    def unset(self, x, y, z):
        self.blocks.pop((x, y, z), None)

    def fill(self, x0, y0, z0, x1, y1, z1, spec):
        for x in range(x0, x1 + 1):
            for y in range(y0, y1 + 1):
                for z in range(z0, z1 + 1):
                    self.set(x, y, z, spec)

    def air(self, x0, y0, z0, x1, y1, z1):
        self.fill(x0, y0, z0, x1, y1, z1, "air")

    def stamp(self, other, ox, oy, oz, skip_y0=False):
        """Copy another template in at an offset."""
        for (x, y, z), entry in other.blocks.items():
            if skip_y0 and y == 0:
                continue
            self.blocks[(x + ox, y + oy, z + oz)] = entry

    def waystone(self, x, y, z, block, landmark):
        self.set(x, y, z, block, {"id": f"{NS}:waystone_block_entity", "landmark": landmark})

    def jigsaw(self, x, y, z, orientation, name="minecraft:empty", target="minecraft:empty",
               pool="minecraft:empty", final_state="minecraft:air"):
        self.set(x, y, z, f"jigsaw[orientation={orientation}]", {
            "id": "minecraft:jigsaw", "joint": "aligned", "name": name, "target": target, "pool": pool,
            "final_state": final_state, "placement_priority": 0, "selection_priority": 0})

    def to_nbt(self, data_version):
        palette, index, blocks = [], {}, []
        for pos in sorted(self.blocks, key=lambda p: (p[1], p[2], p[0])):
            name, props, nbt = self.blocks[pos]
            key = (name, tuple(sorted(props.items())))
            if key not in index:
                index[key] = len(palette)
                entry = {"Name": name}
                if props:
                    entry["Properties"] = dict(sorted(props.items()))
                palette.append(entry)
            block = {"pos": list(pos), "state": index[key]}
            if nbt:
                block["nbt"] = nbt
            blocks.append(block)
        return {"size": list(self.size), "entities": [], "blocks": blocks, "palette": palette,
                "DataVersion": data_version}


def load_template(path):
    root = read_nbt(path)
    t = Template(*root["size"])
    for block in root["blocks"]:
        state = root["palette"][block["state"]]
        nbt = block.get("nbt")
        if nbt:
            nbt = {k: v for k, v in nbt.items() if k != "components"}
        t.blocks[tuple(block["pos"])] = (state["Name"], dict(state.get("Properties", {})), nbt)
    return t, root["DataVersion"]


def disc(cx, cz, r):
    """Cells of a blocky disc: a square of side 2r+1 with the corners cut, the way a circle is
    built by hand. r may end in .5 for a slightly fuller shape."""
    cells = []
    reach = int(math.floor(r))
    for dx in range(-reach, reach + 1):
        for dz in range(-reach, reach + 1):
            if dx * dx + dz * dz <= r * r + r * 0.8:
                cells.append((cx + dx, cz + dz))
    return cells


def ring(cx, cz, r):
    inside = set(disc(cx, cz, r - 1))
    return [c for c in disc(cx, cz, r) if c not in inside]


# Walls do not connect themselves when a structure is placed by worldgen, so the template has
# to carry the sides. Close enough to the game's own rule for what these designs use.
NOT_SOLID = ("air", "_slab", "_stairs", "ladder", "lantern", "torch", "carpet", "candle", "end_rod",
             "lightning_rod", "chain", "campfire", "poppy", "grass", "eyeblossom", "cobweb", "snow",
             "waystone", "jigsaw", "bush", "cluster", "pot", "lectern", "brewing_stand", "chest",
             "banner", "fire", "amethyst_bud")
POST_OVERRIDE = ("torch", "lantern", "end_rod", "candle", "lightning_rod")


def _solid(name):
    return name is not None and not name.endswith("_wall") and not any(k in name for k in NOT_SOLID)


def connect_walls(t):
    sides = {"north": (0, -1), "south": (0, 1), "west": (-1, 0), "east": (1, 0)}
    walls = {p for p, (name, _, _) in t.blocks.items() if name.endswith("_wall")}
    joined = {}
    for (x, y, z) in walls:
        joined[(x, y, z)] = {s for s, (dx, dz) in sides.items()
                             if (x + dx, y, z + dz) in walls or _solid(t.get(x + dx, y, z + dz))}
    for (x, y, z) in walls:
        name, props, nbt = t.blocks[(x, y, z)]
        above = t.get(x, y + 1, z)
        mine = joined[(x, y, z)]
        new = {"waterlogged": "false"}
        for s in sides:
            covered = _solid(above) or ((x, y + 1, z) in walls and s in joined[(x, y + 1, z)])
            new[s] = "none" if s not in mine else ("tall" if covered else "low")
        straight = mine in ({"north", "south"}, {"east", "west"})
        post_above = above is not None and (any(k in above for k in POST_OVERRIDE) or (x, y + 1, z) in walls)
        new["up"] = "false" if straight and not post_above else "true"
        t.blocks[(x, y, z)] = (name, new, nbt)


def check_supports(t, label):
    """A ladder with nothing behind it, or a lantern with nothing to hang from, pops off at the
    first block update. Catch it here, not in the world."""
    back = {"north": (0, 1), "south": (0, -1), "west": (1, 0), "east": (-1, 0)}
    for (x, y, z), (name, props, _) in t.blocks.items():
        if name == "minecraft:ladder":
            dx, dz = back[props["facing"]]
            if not _solid(t.get(x + dx, y, z + dz)):
                raise SystemExit(f"{label}: ladder at {(x, y, z)} has no block behind it")
        if name.endswith("lantern") and "sea_" not in name:
            hanging = props.get("hanging") == "true"
            support = t.get(x, y + 1, z) if hanging else t.get(x, y - 1, z)
            # the tower pieces hang lanterns from the floor of the piece above
            if not hanging and (support is None or "air" in support):
                raise SystemExit(f"{label}: lantern at {(x, y, z)} stands on nothing")


# ------------------------------------------------------------------ designs

def rng(seed):
    return random.Random(seed)   # every design has a fixed seed: the output never changes


def wayside_shrine(biome):
    """A village shrine standing alone: the same template with its village connectors removed."""
    t, version = load_template(os.path.join(VILLAGE, biome, "waystone.nbt"))
    for pos, (name, props, nbt) in list(t.blocks.items()):
        if name == "minecraft:jigsaw":
            final = nbt["final_state"]
            if final == "minecraft:structure_void":
                t.blocks[pos] = (AIR, {}, None)
            else:
                t.blocks[pos] = (final, {}, None)
        elif "waystone" in name:
            t.blocks[pos] = (name, props, {"id": f"{NS}:waystone_block_entity", "landmark": "wayside_shrine"})
    return t, version


STONE_FAMILY = {
    "minecraft:stone_bricks": "{b}", "minecraft:stone_brick_stairs": "{stairs}",
    "minecraft:stone_brick_slab": "{slab}", "minecraft:stone_brick_wall": "{wall}",
    "minecraft:chiseled_stone_bricks": "{chiseled}", "minecraft:smooth_stone": "{smooth}",
}


def reskin(t, landmark, waystone, ground, **family):
    """The plains shrine in another material. `ground` maps the natural blocks around it."""
    out = Template(*t.size)
    for pos, (name, props, nbt) in t.blocks.items():
        if name in STONE_FAMILY:
            name = full(STONE_FAMILY[name].format(**family))
        elif name in ground:
            name = full(ground[name])
            if name != "minecraft:grass_block":
                props = {}
        elif "waystone" in name:
            name, nbt = f"{NS}:{waystone}", {"id": f"{NS}:waystone_block_entity", "landmark": landmark}
        out.blocks[pos] = (name, props, nbt)
    return out


def stone_circle():
    r = rng(1)
    t = Template(13, 6, 13)
    stones = ["stone", "cobblestone", "mossy_cobblestone", "andesite", "mossy_stone_bricks", "cracked_stone_bricks"]
    for x, z in disc(6, 6, 6):
        t.set(x, 0, z, r.choice(["grass_block", "grass_block", "coarse_dirt", "podzol", "moss_block"]))
    for x, z in disc(6, 6, 1.5):
        t.set(x, 0, z, r.choice(["stone_bricks", "mossy_stone_bricks", "cracked_stone_bricks"]))
    t.set(6, 0, 6, "chiseled_stone_bricks")
    t.waystone(6, 1, 6, f"{NS}:waystone", "stone_circle")

    def pillar(x, z, height):
        for y in range(1, height + 1):
            t.set(x, y, z, r.choice(stones))

    # four trilithons on the compass points: two uprights and a lintel
    for (ax, az), (bx, bz) in [((5, 1), (7, 1)), ((5, 11), (7, 11)), ((1, 5), (1, 7)), ((11, 5), (11, 7))]:
        pillar(ax, az, 3)
        pillar(bx, bz, 3)
        for x in range(min(ax, bx), max(ax, bx) + 1):
            for z in range(min(az, bz), max(az, bz) + 1):
                t.set(x, 4, z, r.choice(["stone_bricks", "mossy_stone_bricks", "cracked_stone_bricks"]))
    # single stones between them, one of them fallen
    pillar(2, 2, 3)
    pillar(10, 2, 2)
    pillar(2, 10, 2)
    t.set(10, 1, 10, "mossy_cobblestone")
    t.set(9, 1, 10, "cobblestone")
    t.set(9, 1, 9, "mossy_cobblestone_slab[type=bottom]")
    return t


TOWER_UP = dict(target=f"{NS}:tower_joint", final_state="minecraft:air")
TOWER_DOWN = dict(name=f"{NS}:tower_joint")


def _tower_shell(t, y0, y1, r, wall="deepslate_bricks"):
    c = t.size[0] // 2
    for y in range(y0, y1 + 1):
        for x, z in disc(c, c, r):
            t.set(x, y, z, "air")
        for x, z in ring(c, c, r):
            t.set(x, y, z, wall)


def tower_base(pool):
    t = Template(7, 6, 7)
    for x, z in disc(3, 3, 3):
        t.set(x, 0, z, "polished_deepslate")
    _tower_shell(t, 1, 5, 3)
    for x, z in ring(3, 3, 3):
        t.set(x, 1, z, "cobbled_deepslate")
    for y in (1, 2):
        t.set(3, y, 6, "air")                                   # the door, facing south
    t.set(3, 3, 6, "chiseled_deepslate")
    for y in range(1, 6):
        t.set(3, y, 1, "ladder[facing=south]")
    t.set(1, 1, 2, "barrel[facing=up]", {"id": "minecraft:barrel", "LootTable": f"{NS}:chests/wizard_tower"})
    t.set(1, 1, 4, "cartography_table")
    t.set(5, 1, 2, "bookshelf")
    t.set(5, 2, 2, "lantern[hanging=false]")
    t.set(5, 1, 4, "composter")
    t.jigsaw(3, 5, 3, "up_north", pool=pool, **TOWER_UP)
    return t


def tower_shaft(kind):
    t = Template(7, 5, 7)
    _tower_shell(t, 0, 4, 3)
    for x, z in ring(3, 3, 3):
        t.set(x, 0, z, "polished_deepslate")
    for x, z in disc(3, 3, 2):
        t.set(x, 0, z, "spruce_planks")
    for y in range(0, 5):
        t.set(3, y, 1, "ladder[facing=south]")
    for y in (2, 3):                                            # windows east, west and south
        t.set(0, y, 3, "purple_stained_glass")
        t.set(6, y, 3, "purple_stained_glass")
        t.set(3, y, 6, "purple_stained_glass")
    t.set(2, 4, 3, "lantern[hanging=true]")
    if kind == "library":
        for x in (1, 5):
            for z in (2, 4):
                for y in (1, 2, 3):
                    t.set(x, y, z, "bookshelf")
        t.set(3, 1, 5, "lectern[facing=north]")
        t.set(4, 1, 5, "bookshelf")
        t.set(4, 2, 5, "candle[candles=3,lit=true]")
    else:
        t.set(2, 1, 5, "chest[facing=north]", {"id": "minecraft:chest", "LootTable": f"{NS}:chests/wizard_tower"})
        t.set(4, 1, 5, "brewing_stand")
        t.set(5, 1, 4, "cauldron")
        t.set(5, 1, 2, "amethyst_block")
        t.set(5, 2, 2, "amethyst_cluster[facing=up]")
        t.set(1, 1, 2, "bookshelf")
        t.set(1, 2, 2, "candle[candles=2,lit=true]")
        t.set(1, 1, 4, "spruce_planks")
        t.set(1, 2, 4, "flower_pot")
    t.jigsaw(3, 0, 3, "down_north", final_state="minecraft:spruce_planks", **TOWER_DOWN)
    t.jigsaw(3, 4, 3, "up_north", pool=f"{NS}:wizard_tower/upper", **TOWER_UP)
    return t


def tower_top():
    t = Template(9, 11, 9)
    for x, z in disc(4, 4, 4):
        t.set(x, 0, z, "deepslate_tiles")
        for y in range(1, 5):
            t.set(x, y, z, "air")
    t.set(4, 0, 2, "ladder[facing=south]")
    # battlements: a low wall with a merlon on each compass point and each diagonal
    for x, z in ring(4, 4, 4):
        t.set(x, 1, z, "deepslate_brick_wall")
    for x, z in [(4, 0), (4, 8), (0, 4), (8, 4), (1, 1), (7, 1), (1, 7), (7, 7)]:
        if (x, z) in ring(4, 4, 4):
            t.set(x, 1, z, "deepslate_bricks")
            t.set(x, 2, z, "deepslate_brick_slab[type=bottom]")
    t.waystone(4, 1, 4, f"{NS}:deepslate_bricks_waystone", "wizard_tower")
    for x, z in [(2, 2), (6, 2), (2, 6), (6, 6)]:              # the posts that carry the roof
        for y in range(1, 5):
            t.set(x, y, z, "polished_deepslate_wall")
    for x, z in disc(4, 4, 3.5):                                # the hat: a tiled brim, a purple cone
        t.set(x, 5, z, "deepslate_tiles")
    for x, z in disc(4, 4, 2.5):
        t.set(x, 6, z, "purple_terracotta")
    for x, z in disc(4, 4, 1.5):
        t.set(x, 7, z, "purple_terracotta")
    for x, z in disc(4, 4, 1):
        t.set(x, 8, z, "purple_terracotta")
    t.set(4, 9, 4, "amethyst_block")
    t.set(4, 10, 4, "lightning_rod[facing=up]")
    for x, z in [(3, 3), (5, 3), (3, 5), (5, 5)]:
        t.set(x, 4, z, "soul_lantern[hanging=true]")
    t.jigsaw(4, 0, 4, "down_north", final_state="minecraft:chiseled_deepslate", **TOWER_DOWN)
    return t


def ruin(t, seed, keep_height=None):
    """Age a tower piece: crack and crumble the masonry, drop the glass and the furniture, and
    with keep_height break the walls off at a ragged line. The ladder and the wall behind it
    stay whole, so the ruin can still be climbed."""
    r = rng(seed)
    out = Template(*t.size)
    c = t.size[0] // 2
    ragged = {}
    for pos, (name, props, nbt) in t.blocks.items():
        x, y, z = pos
        spine = (x == c and z in (0, 1))                         # the ladder and its wall
        short = name.split(":")[1]
        if keep_height is not None and y > 0 and not spine and short != "jigsaw":
            limit = ragged.setdefault((x, z), keep_height + r.randint(-2, 1))
            if y > limit:
                if short != "air":
                    name, props, nbt = AIR, {}, None
                out.blocks[pos] = (name, props, nbt)
                continue
        if short in ("purple_stained_glass", "lantern", "candle", "brewing_stand", "cartography_table",
                     "flower_pot", "amethyst_cluster", "lectern", "composter"):
            name, props, nbt = AIR, {}, None
        elif short == "bookshelf" and r.random() < 0.6:
            name, props = ("minecraft:cobweb", {}) if r.random() < 0.4 else (AIR, {})
        elif short == "spruce_planks" and r.random() < 0.3:
            name = AIR
        elif short in ("deepslate_bricks", "polished_deepslate") and not spine:
            roll = r.random()
            if roll < 0.30:
                name = "minecraft:cracked_deepslate_bricks"
            elif roll < 0.50:
                name = "minecraft:cobbled_deepslate"
            elif roll < 0.56 and y > 1:
                name = AIR
        out.blocks[pos] = (name, props, nbt)
    return out


def ruined_top():
    """What is left of the top floor: a broken ring of wall, half a floor, the waystone."""
    r = rng(7)
    t = Template(7, 5, 7)
    for x, z in disc(3, 3, 3):
        for y in range(1, 5):
            t.set(x, y, z, "air")
    for x, z in ring(3, 3, 3):
        t.set(x, 0, z, "polished_deepslate")
        for y in range(1, 1 + r.choice([0, 1, 1, 2, 2, 3])):
            t.set(x, y, z, r.choice(["deepslate_bricks", "cracked_deepslate_bricks", "cobbled_deepslate"]))
    for x, z in disc(3, 3, 2):
        t.set(x, 0, z, "air" if r.random() < 0.25 and (x, z) != (3, 3) and abs(x - 3) + abs(z - 3) > 1
              else "spruce_planks")
    for y in range(0, 3):
        t.set(3, y, 0, "deepslate_bricks")
    t.set(3, 0, 1, "ladder[facing=south]")
    t.waystone(3, 1, 3, f"{NS}:deepslate_bricks_waystone", "ruined_tower")
    t.set(1, 1, 3, "cobbled_deepslate")
    t.set(4, 1, 5, "cobbled_deepslate_slab[type=bottom]")
    t.set(5, 1, 2, "cobweb")
    t.jigsaw(3, 0, 3, "down_north", final_state="minecraft:spruce_planks", **TOWER_DOWN)
    return t


def lighthouse():
    t = Template(9, 22, 9)
    c = 4
    r = rng(3)
    for x, z in disc(c, c, 4):
        t.set(x, 0, z, r.choice(["stone_bricks", "stone_bricks", "cobblestone", "mossy_stone_bricks"]))
    for y in range(1, 15):                                      # the tower: white with two red bands
        band = "stone_bricks" if y <= 2 else ("red_terracotta" if y in (6, 7, 11, 12) else "calcite")
        for x, z in disc(c, c, 3):
            t.set(x, y, z, "air")
        for x, z in ring(c, c, 3):
            t.set(x, y, z, band)
    for x, z in ring(c, c, 4):                                  # a stone skirt round the foot
        t.set(x, 1, z, r.choice(["stone_bricks", "cobblestone", "mossy_stone_bricks"]))
        t.set(x, 2, z, "stone_brick_slab[type=bottom]")
    for y in (1, 2):                                            # the door, facing south
        t.set(c, y, 7, "air")
        t.set(c, y, 8, "air")
    for y in (4, 9, 13):                                        # windows east and west
        t.set(1, y, c, "glass")
        t.set(7, y, c, "glass")
    for x, z in disc(c, c, 2):                                  # a floor half way up
        t.set(x, 8, z, "spruce_planks")
    for y in range(1, 16):
        t.set(c, y, 2, "ladder[facing=south]")
    t.waystone(c, 1, c, f"{NS}:waystone", "lighthouse")
    t.set(2, 7, c, "lantern[hanging=true]")
    t.set(6, 7, c, "lantern[hanging=true]")
    for x, z in disc(c, c, 4):                                  # the gallery
        t.set(x, 15, z, "stone_bricks")
    t.set(c, 15, 2, "ladder[facing=south]")
    for x, z in ring(c, c, 4):
        t.set(x, 16, z, "stone_brick_wall")
    for y in (16, 17, 18):                                      # the lamp room
        for x in (3, 4, 5):
            for z in (3, 4, 5):
                corner = x != c and z != c
                t.set(x, y, z, "stone_bricks" if corner or y == 16 else "glass")
    t.set(c, 16, c, "chiseled_stone_bricks")
    t.set(c, 17, c, "sea_lantern")
    t.set(c, 18, c, "sea_lantern")
    for x, z in disc(c, c, 2):                                  # the cap
        t.set(x, 19, z, "red_terracotta")
    for x, z in disc(c, c, 1):
        t.set(x, 20, z, "red_terracotta")
    t.set(c, 21, c, "lightning_rod[facing=up]")
    return t


NETHER_STYLES = {
    "blackstone": dict(b="polished_blackstone_bricks", slab="polished_blackstone_brick_slab",
                       wall="polished_blackstone_wall", accent="gilded_blackstone",
                       worn="cracked_polished_blackstone_bricks", waystone="polished_blackstone_bricks_waystone"),
    "nether_brick": dict(b="nether_bricks", slab="nether_brick_slab", wall="nether_brick_wall",
                         accent="chiseled_nether_bricks", worn="cracked_nether_bricks",
                         waystone="nether_bricks_waystone"),
    "red_nether_brick": dict(b="red_nether_bricks", slab="red_nether_brick_slab", wall="red_nether_brick_wall",
                             accent="chiseled_nether_bricks", worn="nether_bricks",
                             waystone="red_nether_bricks_waystone"),
}


def nether_outpost(style):
    """A walled platform at lava level with the waystone under a spire. Placed at a fixed height
    (see STRUCTURES), so four times in ten the platform is inside solid rock: the spire is what
    gets found. It reaches up through the caverns above, with a door every eight blocks and a
    ladder down to the waystone. The platform carves its own room for when it is buried."""
    s = NETHER_STYLES[style]
    r = rng(5)
    top = 64
    t = Template(11, top + 3, 11)
    t.air(0, 1, 0, 10, 7, 10)
    for x in range(11):
        for z in range(11):
            t.set(x, 0, z, s["worn"] if r.random() < 0.15 else s["b"])
    for x, z in [(5, 1), (5, 9), (1, 5), (9, 5)]:
        t.set(x, 0, z, s["accent"])
    for i in range(11):                                         # a low wall with a gap on each side
        if i not in (4, 5, 6):
            for x, z in [(i, 0), (i, 10), (0, i), (10, i)]:
                t.set(x, 1, z, s["wall"])
    for x, z in [(0, 0), (10, 0), (0, 10), (10, 10)]:           # corner piers with a light on each
        for y in (1, 2, 3):
            t.set(x, y, z, s["b"])
        t.set(x, 4, z, "soul_lantern[hanging=false]")
    t.waystone(5, 1, 5, f"{NS}:{s['waystone']}", "nether_outpost")
    for x, z in [(3, 3), (7, 3), (3, 7), (7, 7)]:               # four legs carry the spire
        for y in (1, 2, 3):
            t.set(x, y, z, s["b"])
    for y in (1, 2, 3):
        t.set(5, y, 3, s["b"])                                  # the wall the ladder comes down
    # the spire: 5x5 outside, 3x3 inside, a ladder on the north wall
    for y in range(4, top + 1):
        for x in range(3, 8):
            for z in range(3, 8):
                shell = x in (3, 7) or z in (3, 7)
                if shell:
                    t.set(x, y, z, s["worn"] if r.random() < 0.12 else s["b"])
                else:
                    t.set(x, y, z, "air")
    for y in range(1, top):
        t.set(5, y, 4, "ladder[facing=south]")
    doors = {"east": (7, 5), "south": (5, 7), "west": (3, 5)}
    for n, y in enumerate(range(12, top - 4, 8)):
        side = list(doors)[n % 3]
        dx, dz = doors[side]
        for x in (4, 5, 6):                                     # a floor to step onto, a hole for the ladder
            for z in (4, 5, 6):
                if (x, z) != (5, 4):
                    t.set(x, y - 1, z, s["slab"] + "[type=top]")
        t.set(dx, y, dz, "air")
        t.set(dx, y + 1, dz, "air")
        t.set(dx, y + 2, dz, "shroomlight")                     # a light over the door, seen from afar
        t.set(dx, y - 1, dz, s["accent"])
        for x, z in [(3, 3), (7, 3), (3, 7), (7, 7)]:
            t.set(x, y - 1, z, s["accent"])
    for x in range(3, 8):                                       # the cap and the signal fire on it
        for z in range(3, 8):
            t.set(x, top, z, s["b"])
    t.set(5, top + 1, 5, "hay_block[axis=y]")
    t.set(5, top + 2, 5, "soul_campfire[facing=north,lit=true,signal_fire=true,waterlogged=false]")
    return t


def end_obelisk():
    t = Template(7, 15, 7)
    for x, z in disc(3, 3, 3):
        t.set(x, 0, z, "end_stone_bricks")
    for x, z in [(3, 0), (3, 6), (0, 3), (6, 3)]:
        t.set(x, 0, z, "purpur_block")
    t.fill(2, 1, 1, 4, 3, 3, "end_stone_bricks")                # the foot of the obelisk
    for x, z in [(2, 1), (4, 1), (2, 3), (4, 3)]:
        t.set(x, 3, z, "end_stone_brick_slab[type=bottom]")
    for y in (4, 5, 6):
        for x, z in disc(3, 2, 1):
            t.set(x, y, z, "end_stone_bricks")
    for x, z in ring(3, 2, 1):
        t.set(x, 6, z, "end_stone_brick_slab[type=bottom]")
    for y in range(7, 13):
        t.set(3, y, 2, "purpur_pillar[axis=y]")
    t.set(3, 13, 2, "end_stone_brick_wall")
    t.set(3, 14, 2, "end_rod[facing=up]")
    t.waystone(3, 1, 5, f"{NS}:end_stone_bricks_waystone", "end_obelisk")
    for x in (1, 5):
        t.set(x, 1, 5, "end_stone_brick_wall")
        t.set(x, 2, 5, "end_rod[facing=up]")
    return t


def mangrove_shrine(plains):
    """The shrine in mud brick on a platform over the water. The platform is at y=4, so the
    structure starts three blocks under the surface (see STRUCTURES)."""
    shrine = reskin(plains, "mangrove_shrine", "mud_bricks_waystone",
                    {"minecraft:grass_block": "mud_bricks", "minecraft:dirt": "packed_mud",
                     "minecraft:dirt_path": "mangrove_planks", "minecraft:short_grass": "air",
                     "minecraft:poppy": "air"},
                    b="mud_bricks", stairs="mud_brick_stairs", slab="mud_brick_slab", wall="mud_brick_wall",
                    chiseled="packed_mud", smooth="mangrove_planks")
    t = Template(9, 11, 10)
    t.fill(0, 4, 0, 8, 4, 8, "mud_bricks")
    for x, z in [(0, 0), (8, 0), (0, 8), (8, 8), (4, 0), (4, 8), (0, 4), (8, 4)]:
        for y in range(0, 4):
            t.set(x, y, z, "mangrove_log[axis=y]")              # the stilts
        t.set(x, 4, z, "mangrove_log[axis=y]")
    for x in (3, 4, 5):                                         # a landing one step down, south side
        t.set(x, 3, 9, "mangrove_planks")
        t.set(x, 2, 9, "mangrove_log[axis=y]")
    t.stamp(shrine, 1, 4, 1)
    return t


def pale_shrine(plains):
    return reskin(plains, "pale_shrine", "resin_bricks_waystone",
                  {"minecraft:grass_block": "pale_moss_block", "minecraft:dirt": "pale_moss_block",
                   "minecraft:dirt_path": "coarse_dirt", "minecraft:short_grass": "pale_moss_carpet",
                   "minecraft:poppy": "closed_eyeblossom"},
                  b="resin_bricks", stairs="resin_brick_stairs", slab="resin_brick_slab", wall="resin_brick_wall",
                  chiseled="chiseled_resin_bricks", smooth="pale_oak_planks")


def badlands_arch():
    t = Template(9, 8, 5)
    r = rng(11)
    for x in range(9):
        for z in range(5):
            t.set(x, 0, z, r.choice(["red_sandstone", "cut_red_sandstone", "smooth_red_sandstone", "terracotta"]))
    for x in (0, 1, 7, 8):                                      # two piers
        for z in (1, 2, 3):
            t.set(x, 1, z, "cut_red_sandstone")
            for y in (2, 3):
                t.set(x, y, z, "red_sandstone")
            t.set(x, 4, z, "chiseled_red_sandstone")
    for z in (1, 2, 3):                                         # and the span between them
        for x in range(9):
            t.set(x, 5, z, "smooth_red_sandstone")
        for x in range(1, 8):
            t.set(x, 6, z, "red_sandstone_slab[type=bottom]")
        t.set(2, 4, z, "red_sandstone_stairs[facing=west,half=top]")
        t.set(6, 4, z, "red_sandstone_stairs[facing=east,half=top]")
    t.set(4, 7, 2, "chiseled_red_sandstone")
    t.set(4, 4, 2, "lantern[hanging=true]")
    t.waystone(4, 1, 2, f"{NS}:red_sandstone_waystone", "badlands_arch")
    return t


def ocean_rock(plains):
    """A sea stack with the shrine in prismarine on its head. Placed at a fixed height, so the
    platform is always three blocks clear of the sea (see STRUCTURES)."""
    shrine = reskin(plains, "ocean_rock", "prismarine_waystone",
                    {"minecraft:grass_block": "prismarine_bricks", "minecraft:dirt": "dark_prismarine",
                     "minecraft:dirt_path": "dark_prismarine", "minecraft:short_grass": "air",
                     "minecraft:poppy": "air"},
                    b="prismarine_bricks", stairs="prismarine_brick_stairs", slab="prismarine_brick_slab",
                    wall="prismarine_wall", chiseled="dark_prismarine", smooth="dark_prismarine")
    r = rng(13)
    top = 26
    t = Template(9, top + 7, 9)
    rock = ["stone"] * 5 + ["andesite"] * 3 + ["cobblestone"] * 2 + ["mossy_cobblestone", "prismarine"]
    for y in range(0, top):
        width = 4 if y < 6 or y >= top - 4 else 3.5 if y < 12 or y >= top - 8 else 3
        for x, z in disc(4, 4, width):
            edge = (x, z) in ring(4, 4, width)
            if edge and r.random() < 0.18 and y < top - 1:
                continue                                        # a ragged face
            t.set(x, y, z, r.choice(rock))
    for y in range(top - 8, top + 1):                           # a ladder out of the water, south
        t.set(4, y, 7, "stone")
        t.set(4, y, 8, "ladder[facing=south]")
    t.stamp(shrine, 1, top, 1)
    t.set(4, top, 8, "ladder[facing=south]")
    t.set(4, top, 7, "prismarine_bricks")
    return t


def summit_cairn():
    r = rng(17)
    t = Template(7, 5, 7)
    for x, z in disc(3, 3, 3):
        t.set(x, 0, z, r.choice(["tuff", "tuff", "cobblestone", "stone"]))
    for x, z in disc(3, 3, 2):
        t.set(x, 1, z, r.choice(["tuff_bricks", "tuff", "polished_tuff"]))
    for x, z in disc(3, 3, 1):
        t.set(x, 2, z, "polished_tuff")
    t.set(3, 2, 3, "chiseled_tuff_bricks")
    t.waystone(3, 3, 3, f"{NS}:tuff_bricks_waystone", "summit_cairn")
    for x, z in [(1, 1), (5, 1), (1, 5), (5, 5)]:               # four marker posts
        t.set(x, 2, z, "tuff_brick_wall")
        t.set(x, 3, z, "tuff_brick_wall")
    t.set(1, 4, 1, "lantern[hanging=false]")
    t.set(5, 4, 5, "lantern[hanging=false]")
    return t


def build_templates():
    """{template path under structure/: Template}"""
    plains, version = load_template(os.path.join(VILLAGE, "plains", "waystone.nbt"))
    out = {}
    for biome in ("plains", "desert", "savanna", "snowy", "taiga"):
        out[f"wild/wayside_shrine/{biome}"] = wayside_shrine(biome)[0]
    out["wild/stone_circle"] = stone_circle()
    base = tower_base(f"{NS}:wizard_tower/first_floor")
    library, study, top = tower_shaft("library"), tower_shaft("study"), tower_top()
    out["wild/wizard_tower/base"] = base
    out["wild/wizard_tower/library"] = library
    out["wild/wizard_tower/study"] = study
    out["wild/wizard_tower/top"] = top
    ruined_base = ruin(tower_base(f"{NS}:wizard_tower/ruined_upper"), 21)
    out["wild/wizard_tower/ruined_base"] = ruined_base
    ruined_floor = ruin(tower_shaft("library"), 22, keep_height=None)
    for pos, (name, props, nbt) in list(ruined_floor.blocks.items()):
        if nbt and nbt.get("pool", "").endswith("/upper"):
            nbt = dict(nbt, pool=f"{NS}:wizard_tower/ruined_top")
            ruined_floor.blocks[pos] = (name, props, nbt)
    out["wild/wizard_tower/ruined_floor"] = ruined_floor
    out["wild/wizard_tower/ruined_top"] = ruined_top()
    out["wild/lighthouse"] = lighthouse()
    for style in NETHER_STYLES:
        out[f"wild/nether_outpost/{style}"] = nether_outpost(style)
    out["wild/end_obelisk"] = end_obelisk()
    out["wild/mangrove_shrine"] = mangrove_shrine(plains)
    out["wild/pale_shrine"] = pale_shrine(plains)
    out["wild/badlands_arch"] = badlands_arch()
    out["wild/ocean_rock"] = ocean_rock(plains)
    out["wild/summit_cairn"] = summit_cairn()
    for label, t in out.items():
        connect_walls(t)
        check_supports(t, label)
    return out, version


# ------------------------------------------------------------------ worldgen JSON

def element(template, processors="minecraft:empty"):
    return {"element_type": "minecraft:single_pool_element", "location": f"{NS}:{template}",
            "processors": processors, "projection": "rigid"}


def pool(elements, fallback="minecraft:empty"):
    return {"elements": [{"element": e, "weight": w} for e, w in elements], "fallback": fallback}


AGED = f"{NS}:tower_age"

POOLS = {
    "wayside_shrine/plains": pool([(element("wild/wayside_shrine/plains"), 1)]),
    "wayside_shrine/desert": pool([(element("wild/wayside_shrine/desert"), 1)]),
    "wayside_shrine/savanna": pool([(element("wild/wayside_shrine/savanna"), 1)]),
    "wayside_shrine/snowy": pool([(element("wild/wayside_shrine/snowy"), 1)]),
    "wayside_shrine/taiga": pool([(element("wild/wayside_shrine/taiga"), 1)]),
    "stone_circle": pool([(element("wild/stone_circle"), 1)]),
    # A tower is its base, at least one floor, then floors or the top until the depth runs out;
    # the fallback pool is what closes it with a top.
    "wizard_tower/base": pool([(element("wild/wizard_tower/base", AGED), 1)]),
    "wizard_tower/first_floor": pool([(element("wild/wizard_tower/library", AGED), 1),
                                      (element("wild/wizard_tower/study", AGED), 1)],
                                     fallback=f"{NS}:wizard_tower/top"),
    "wizard_tower/upper": pool([(element("wild/wizard_tower/library", AGED), 1),
                                (element("wild/wizard_tower/study", AGED), 1),
                                (element("wild/wizard_tower/top", AGED), 1)],
                               fallback=f"{NS}:wizard_tower/top"),
    "wizard_tower/top": pool([(element("wild/wizard_tower/top", AGED), 1)]),
    "wizard_tower/ruined_base": pool([(element("wild/wizard_tower/ruined_base"), 1)]),
    "wizard_tower/ruined_upper": pool([(element("wild/wizard_tower/ruined_floor"), 1),
                                       (element("wild/wizard_tower/ruined_top"), 1)],
                                      fallback=f"{NS}:wizard_tower/ruined_top"),
    "wizard_tower/ruined_top": pool([(element("wild/wizard_tower/ruined_top"), 1)]),
    "lighthouse": pool([(element("wild/lighthouse"), 1)]),
    "nether_outpost": pool([(element("wild/nether_outpost/blackstone"), 2),
                            (element("wild/nether_outpost/nether_brick"), 1),
                            (element("wild/nether_outpost/red_nether_brick"), 1)]),
    "end_obelisk": pool([(element("wild/end_obelisk"), 1)]),
    "mangrove_shrine": pool([(element("wild/mangrove_shrine"), 1)]),
    "pale_shrine": pool([(element("wild/pale_shrine"), 1)]),
    "badlands_arch": pool([(element("wild/badlands_arch"), 1)]),
    "ocean_rock": pool([(element("wild/ocean_rock"), 1)]),
    "summit_cairn": pool([(element("wild/summit_cairn"), 1)]),
}

PROCESSORS = {
    "tower_age": {"processors": [{"processor_type": "minecraft:rule", "rules": [
        {"input_predicate": {"predicate_type": "minecraft:random_block_match",
                             "block": "minecraft:deepslate_bricks", "probability": p},
         "location_predicate": {"predicate_type": "minecraft:always_true"},
         "output_state": {"Name": f"minecraft:{block}"}}
        for block, p in (("cracked_deepslate_bricks", 0.12), ("cobbled_deepslate", 0.05))]}]},
}


def surface(biomes, start_pool, size=1, start_height=0, adapt="beard_thin", heightmap="WORLD_SURFACE_WG"):
    s = {"type": "minecraft:jigsaw", "biomes": f"#{NS}:has_structure/{biomes}", "max_distance_from_center": 80,
         "size": size, "spawn_overrides": {}, "start_height": {"absolute": start_height},
         "start_pool": f"{NS}:{start_pool}", "step": "surface_structures", "use_expansion_hack": False}
    if heightmap:
        s["project_start_to_heightmap"] = heightmap
    if adapt:
        s["terrain_adaptation"] = adapt
    return s


# structure id -> definition. A structure that stands on its own foundation in water or rock
# takes no terrain adaptation: it would carve the ground to its lowest layer.
STRUCTURES = {
    "wayside_shrine_plains": surface("wayside_shrine_plains", "wayside_shrine/plains"),
    "wayside_shrine_desert": surface("wayside_shrine_desert", "wayside_shrine/desert"),
    "wayside_shrine_savanna": surface("wayside_shrine_savanna", "wayside_shrine/savanna"),
    "wayside_shrine_snowy": surface("wayside_shrine_snowy", "wayside_shrine/snowy"),
    "wayside_shrine_taiga": surface("wayside_shrine_taiga", "wayside_shrine/taiga"),
    "stone_circle": surface("stone_circle", "stone_circle"),
    "wizard_tower": surface("wizard_tower", "wizard_tower/base", size=4),
    "ruined_tower": surface("wizard_tower", "wizard_tower/ruined_base", size=2),
    "lighthouse": surface("lighthouse", "lighthouse"),
    # the Nether has no surface to project to: lava level, like a bastion. Measured on 26.1.2,
    # 57 of 100 columns are open there and 93 are open somewhere up the spire
    "nether_outpost": surface("nether_outpost", "nether_outpost", start_height=32, adapt=None, heightmap=None),
    "end_obelisk": surface("end_obelisk", "end_obelisk"),
    # platform at template y=4, so three layers of stilts go under the water
    "mangrove_shrine": surface("mangrove_shrine", "mangrove_shrine", start_height=-3, adapt=None),
    "pale_shrine": surface("pale_shrine", "pale_shrine"),
    "badlands_arch": surface("badlands_arch", "badlands_arch"),
    # fixed height: the stack's head is at y=66 whatever the sea floor does
    "ocean_rock": surface("ocean_rock", "ocean_rock", start_height=40, adapt=None, heightmap=None),
    "summit_cairn": surface("summit_cairn", "summit_cairn"),
}

BIOMES = {
    "wayside_shrine_plains": ["minecraft:plains", "minecraft:sunflower_plains", "minecraft:meadow",
                              "minecraft:forest", "minecraft:flower_forest", "minecraft:birch_forest",
                              "minecraft:old_growth_birch_forest", "minecraft:cherry_grove"],
    "wayside_shrine_desert": ["minecraft:desert"],
    "wayside_shrine_savanna": ["#minecraft:is_savanna"],
    "wayside_shrine_snowy": ["minecraft:snowy_plains", "minecraft:snowy_taiga", "minecraft:ice_spikes",
                             "minecraft:grove"],
    "wayside_shrine_taiga": ["minecraft:taiga", "minecraft:old_growth_pine_taiga",
                             "minecraft:old_growth_spruce_taiga"],
    "stone_circle": ["minecraft:plains", "minecraft:sunflower_plains", "minecraft:meadow",
                     "#minecraft:is_savanna"],
    "wizard_tower": ["minecraft:forest", "minecraft:birch_forest", "minecraft:dark_forest",
                     "minecraft:flower_forest", "minecraft:taiga", "minecraft:old_growth_pine_taiga",
                     "minecraft:old_growth_spruce_taiga", "minecraft:windswept_forest"],
    "lighthouse": ["#minecraft:is_beach", "minecraft:stony_shore"],
    "nether_outpost": ["#minecraft:is_nether"],
    "end_obelisk": ["minecraft:end_highlands", "minecraft:end_midlands"],
    "mangrove_shrine": ["minecraft:mangrove_swamp"],
    "pale_shrine": ["minecraft:pale_garden"],
    "badlands_arch": ["#minecraft:is_badlands"],
    "ocean_rock": ["minecraft:ocean", "minecraft:cold_ocean", "minecraft:lukewarm_ocean",
                   "minecraft:warm_ocean"],
    "summit_cairn": ["minecraft:frozen_peaks", "minecraft:jagged_peaks", "minecraft:stony_peaks",
                     "minecraft:windswept_hills", "minecraft:windswept_gravelly_hills"],
}


def spread(spacing, separation, salt, structures, away_from=None):
    placement = {"type": "minecraft:random_spread", "spacing": spacing, "separation": separation, "salt": salt}
    if away_from:
        placement["exclusion_zone"] = {"other_set": away_from, "chunk_count": 6}
    return {"placement": placement,
            "structures": [{"structure": f"{NS}:{s}", "weight": w} for s, w in structures]}


# Spacing is in chunks: the average distance between two tries, most of which fail on the
# biome. Rare biomes get a tighter grid so that one of them holds a shrine at all.
SETS = {
    "wayside_shrines": spread(34, 12, 73914201, [(f"wayside_shrine_{b}", 1) for b in
                                                 ("plains", "desert", "savanna", "snowy", "taiga")],
                              away_from="minecraft:villages"),
    "stone_circles": spread(40, 14, 73914202, [("stone_circle", 1)], away_from="minecraft:villages"),
    "wizard_towers": spread(56, 20, 73914203, [("wizard_tower", 3), ("ruined_tower", 1)],
                            away_from="minecraft:villages"),
    "lighthouses": spread(24, 8, 73914204, [("lighthouse", 1)]),
    "nether_outposts": spread(28, 10, 73914205, [("nether_outpost", 1)], away_from="minecraft:nether_complexes"),
    "end_obelisks": spread(32, 12, 73914206, [("end_obelisk", 1)], away_from="minecraft:end_cities"),
    "mangrove_shrines": spread(24, 8, 73914207, [("mangrove_shrine", 1)]),
    "pale_shrines": spread(20, 8, 73914208, [("pale_shrine", 1)]),
    "badlands_arches": spread(24, 8, 73914209, [("badlands_arch", 1)]),
    "ocean_rocks": spread(40, 14, 73914210, [("ocean_rock", 1)]),
    "summit_cairns": spread(24, 8, 73914211, [("summit_cairn", 1)]),
}

LOOT = {
    "chests/wizard_tower": {"type": "minecraft:chest", "pools": [
        {"rolls": {"type": "minecraft:uniform", "min": 3, "max": 6}, "entries": [
            {"type": "minecraft:item", "name": f"minecraft:{item}", "weight": weight,
             "functions": [{"function": "minecraft:set_count",
                            "count": {"type": "minecraft:uniform", "min": low, "max": high}}]}
            for item, weight, low, high in (
                ("book", 10, 1, 3), ("paper", 10, 2, 6), ("amethyst_shard", 8, 1, 4), ("lapis_lazuli", 8, 2, 6),
                ("glass_bottle", 6, 1, 3), ("candle", 5, 1, 3), ("experience_bottle", 4, 1, 3),
                ("ender_pearl", 3, 1, 2), ("spyglass", 1, 1, 1))]},
        {"rolls": 1, "entries": [
            {"type": "minecraft:empty", "weight": 2},
            {"type": "minecraft:item", "name": "minecraft:book", "weight": 1,
             "functions": [{"function": "minecraft:enchant_randomly"}]}]}]},
}


def build_files():
    """{path under the pack: bytes}"""
    templates, version = build_templates()
    files = {}
    with open(os.path.join(RES, "resourcepacks", "remove_waystone_recipes", "pack.mcmeta")) as f:
        formats = {k: v for k, v in json.load(f)["pack"].items() if k != "description"}
    files["pack.mcmeta"] = dump({"pack": {
        "description": "Server-Side Waystones: shrines, towers and other landmarks in the wild", **formats}})
    for name, t in templates.items():
        files[f"data/{NS}/structure/{name}.nbt"] = gzip.compress(nbt_bytes(t.to_nbt(version)), mtime=0)
    for name, body in POOLS.items():
        files[f"data/{NS}/worldgen/template_pool/{name}.json"] = dump(body)
    for name, body in PROCESSORS.items():
        files[f"data/{NS}/worldgen/processor_list/{name}.json"] = dump(body)
    for name, body in STRUCTURES.items():
        files[f"data/{NS}/worldgen/structure/{name}.json"] = dump(body)
    for name, body in SETS.items():
        files[f"data/{NS}/worldgen/structure_set/{name}.json"] = dump(body)
    for name, values in BIOMES.items():
        files[f"data/{NS}/tags/worldgen/biome/has_structure/{name}.json"] = dump({"values": values})
    for name, body in LOOT.items():
        files[f"data/{NS}/loot_table/{name}.json"] = dump(body)
    return files, templates


def dump(body):
    return (json.dumps(body, indent=2) + "\n").encode("utf-8")


def content(path, data):
    """What a file says, without the gzip container: zlib builds do not compress alike."""
    return gzip.decompress(data) if path.endswith(".nbt") else data


def stale_files(files):
    """Paths where the pack on disk is not what this script writes: changed, missing or extra."""
    existing = {}
    for folder, _, names in os.walk(PACK):
        for name in names:
            path = os.path.join(folder, name)
            with open(path, "rb") as f:
                existing[os.path.relpath(path, PACK).replace(os.sep, "/")] = f.read()
    return sorted(p for p in set(files) | set(existing)
                  if p not in files or p not in existing or content(p, files[p]) != content(p, existing[p]))


# ------------------------------------------------------------------ checks

def check_references(files):
    """Every id a file names has to be a file of the pack: worldgen JSON goes stale silently."""
    have = set(files)
    problems = []

    def need(kind, ident, by):
        if not ident.startswith(NS + ":"):
            return
        ext = ".nbt" if kind == "structure" else ".json"
        path = f"data/{NS}/{kind}/{ident.split(':', 1)[1]}{ext}"
        if path not in have:
            problems.append(f"{by} names {ident}, but {path} is not in the pack")

    for name, body in POOLS.items():
        need("worldgen/template_pool", body["fallback"], f"pool {name}")
        for entry in body["elements"]:
            need("structure", entry["element"]["location"], f"pool {name}")
            need("worldgen/processor_list", entry["element"]["processors"], f"pool {name}")
    for name, body in STRUCTURES.items():
        need("worldgen/template_pool", body["start_pool"], f"structure {name}")
        need("tags/worldgen/biome", body["biomes"].lstrip("#"), f"structure {name}")
    for name, body in SETS.items():
        for entry in body["structures"]:
            need("worldgen/structure", entry["structure"], f"set {name}")
    in_sets = {e["structure"].split(":")[1] for body in SETS.values() for e in body["structures"]}
    for name in STRUCTURES:
        if name not in in_sets:
            problems.append(f"structure {name} is in no structure set, so it never generates")
    return problems


# The tower pieces a waystone does not stand in: the foot and the floors between it and the top
NO_WAYSTONE = {f"wild/wizard_tower/{piece}" for piece in ("base", "library", "study", "ruined_base", "ruined_floor")}


def landmarks(t):
    """[((x, y, z), kind)] for every landmark waystone of a template."""
    return [(pos, nbt["landmark"]) for pos, (_, _, nbt) in sorted(t.blocks.items()) if nbt and "landmark" in nbt]


def check_templates(templates):
    problems = []
    for label, t in templates.items():
        want = 0 if label in NO_WAYSTONE else 1
        if len(landmarks(t)) != want:
            problems.append(f"{label}: {len(landmarks(t))} landmark waystones, wanted {want}")
        for (_, _, nbt) in t.blocks.values():
            if nbt and nbt.get("id") == "minecraft:jigsaw":
                target = nbt["pool"]
                if target.startswith(NS + ":") and target.split(":", 1)[1] not in POOLS:
                    problems.append(f"{label}: jigsaw names pool {target}, which does not exist")
    return problems


def check_blocks(templates, report_path):
    with open(report_path) as f:
        report = json.load(f)
    problems = []
    for label, t in templates.items():
        for (name, props, _) in t.blocks.values():
            if name.startswith(NS + ":"):
                continue
            known = report.get(name)
            if known is None:
                problems.append(f"{label}: no block {name}")
                continue
            allowed = known.get("properties", {})
            for key, value in props.items():
                if value not in allowed.get(key, ()):
                    problems.append(f"{label}: {name} has no {key}={value}")
    return sorted(set(problems))


# ------------------------------------------------------------------ previews

COLOURS = [
    ("waystone", (190, 80, 220)), ("sea_lantern", (200, 240, 235)), ("lantern", (250, 200, 90)),
    ("campfire", (90, 220, 230)), ("shroomlight", (245, 150, 70)),
    ("end_rod", (245, 240, 225)), ("candle", (250, 220, 150)),
    ("amethyst", (150, 100, 210)), ("purple_terracotta", (120, 70, 90)),
    ("purple_stained_glass", (170, 110, 220)), ("glass", (190, 225, 240)),
    ("ladder", (150, 110, 60)), ("lightning_rod", (200, 120, 80)), ("bookshelf", (150, 105, 60)),
    ("spruce_planks", (115, 85, 50)), ("mangrove_planks", (120, 55, 50)), ("mangrove_log", (85, 65, 45)),
    ("pale_oak", (225, 215, 210)), ("pale_moss", (190, 195, 185)), ("eyeblossom", (120, 120, 115)),
    ("resin", (225, 110, 30)), ("mud", (140, 105, 85)), ("packed_mud", (145, 110, 85)),
    ("red_sandstone", (190, 100, 35)), ("terracotta", (150, 90, 65)), ("sandstone", (220, 205, 160)),
    ("dark_prismarine", (50, 90, 75)), ("prismarine", (100, 170, 150)), ("calcite", (225, 225, 220)),
    ("gilded", (160, 125, 50)), ("blackstone", (45, 40, 50)), ("red_nether", (75, 10, 12)),
    ("nether_brick", (45, 22, 28)), ("hay", (190, 160, 40)), ("purpur", (170, 125, 170)),
    ("end_stone", (220, 225, 165)), ("tuff", (110, 110, 100)), ("cobbled_deepslate", (80, 80, 85)),
    ("deepslate_tiles", (50, 50, 55)), ("deepslate", (70, 70, 75)), ("mossy", (110, 125, 95)),
    ("moss", (95, 120, 50)), ("grass_block", (110, 160, 70)), ("podzol", (110, 80, 45)),
    ("dirt", (135, 100, 70)), ("andesite", (135, 135, 135)), ("cobblestone", (125, 125, 125)),
    ("stone", (140, 140, 140)), ("snow", (240, 245, 250)), ("cobweb", (230, 230, 235)),
    ("poppy", (220, 40, 40)), ("grass", (120, 170, 80)),
]
SMALL = ("_wall", "ladder", "lantern", "end_rod", "candle", "lightning_rod", "poppy", "short_grass", "cobweb",
         "eyeblossom", "cluster", "pot", "brewing_stand", "campfire", "carpet")


def colour(name):
    for key, rgb in COLOURS:
        if key in name:
            return rgb
    return (160, 160, 160)


def render(t, path, scale=14):
    sx, sy, sz = t.size
    half, quarter = scale, scale // 2
    width = (sx + sz) * half + 4
    height = (sx + sz) * quarter + sy * half + 4
    img = [[(24, 26, 32)] * width for _ in range(height)]

    def poly(points, rgb):
        ys = [p[1] for p in points]
        for y in range(max(0, min(ys)), min(height - 1, max(ys)) + 1):
            xs = []
            for (x0, y0), (x1, y1) in zip(points, points[1:] + points[:1]):
                if y0 == y1:
                    continue
                if min(y0, y1) <= y < max(y0, y1):
                    xs.append(x0 + (y - y0) * (x1 - x0) / (y1 - y0))
            xs.sort()
            for a, b in zip(xs[::2], xs[1::2]):
                for x in range(max(0, int(math.ceil(a))), min(width - 1, int(b)) + 1):
                    img[y][x] = rgb

    def shade(rgb, k):
        return tuple(min(255, int(c * k)) for c in rgb)

    for pos in sorted(t.blocks, key=lambda p: (p[0] + p[2], p[1])):
        name, props, _ = t.blocks[pos]
        if name == AIR or "jigsaw" in name:
            continue
        x, y, z = pos
        rgb = colour(name)
        inset = scale // 3 if any(k in name for k in SMALL) else 0
        tall = half // 2 if "_slab" in name or "carpet" in name or "snow" in name else half
        lift = half - tall if props.get("type") == "top" else 0
        cx = (x - z) * half + sz * half + 2
        base = (x + z) * quarter + (sy - y) * half + 2 - lift
        h, q = half - inset, quarter - inset // 2
        top = base - tall
        poly([(cx, top - q), (cx + h, top), (cx, top + q), (cx - h, top)], shade(rgb, 1.12))
        poly([(cx - h, top), (cx, top + q), (cx, base + q), (cx - h, base)], shade(rgb, 0.78))
        poly([(cx, top + q), (cx + h, top), (cx + h, base), (cx, base + q)], shade(rgb, 0.58))

    raw = b"".join(b"\x00" + bytes(c for px in row for c in px) for row in img)

    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    with open(path, "wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0))
                + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


# ------------------------------------------------------------------ main

def main():
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--check", action="store_true")
    ap.add_argument("--blocks")
    ap.add_argument("--preview")
    a = ap.parse_args()

    files, templates = build_files()
    problems = check_references(files) + check_templates(templates)
    if a.blocks:
        problems += check_blocks(templates, a.blocks)
    if problems:
        raise SystemExit("\n".join(problems))

    if a.preview:
        os.makedirs(a.preview, exist_ok=True)
        for name, t in templates.items():
            render(t, os.path.join(a.preview, name.replace("wild/", "").replace("/", "_") + ".png"))

    stale = stale_files(files)
    if a.check:
        if stale:
            raise SystemExit("the wild_waystones pack is out of date, run scripts/build_structures.py:\n  "
                             + "\n  ".join(stale))
        print(f"wild_waystones pack is up to date ({len(files)} files)")
        return
    for path in stale:
        target = os.path.join(PACK, path)
        if path not in files:
            os.remove(target)
            continue
        os.makedirs(os.path.dirname(target), exist_ok=True)
        with open(target, "wb") as f:
            f.write(files[path])
    print(f"wild_waystones pack: {len(files)} files, {len(stale)} written or removed, "
          f"{len(templates)} templates, {len(STRUCTURES)} structures in {len(SETS)} sets")


if __name__ == "__main__":
    main()
