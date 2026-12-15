"""Build the original low-poly Christmas grotto assets used by ExploreDeeper.

The project's other environment art is authored in Blender, but the Christmas
seasonal scene must stay a small, self-contained seasonal overlay.  Generating
it with the Python standard library keeps the two GLBs reproducible on hosts
without Blender and avoids touching the eight core geological biomes.

Outputs:
  app/src/main/assets/models/christmas/wall_module.glb
  app/src/main/assets/models/christmas/hero_tree.glb
"""

import json
import math
import struct
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / 'app/src/main/assets/models/christmas'

SNOW = 'ChristmasSnow'
STONE = 'ChristmasStone'
PINE = 'ChristmasPine'
BARK = 'ChristmasBark'
GIFT_RED = 'ChristmasGiftRed'
GOLD = 'ChristmasGold'
WARM = 'ChristmasWarmGlow'

MATERIALS = {
    SNOW: dict(base=(0.94, 0.97, 1.0, 1.0), metallic=0.0, roughness=0.62),
    STONE: dict(base=(0.12, 0.145, 0.145, 1.0), metallic=0.0, roughness=0.9),
    PINE: dict(base=(0.065, 0.255, 0.16, 1.0), metallic=0.0, roughness=0.86),
    BARK: dict(base=(0.16, 0.10, 0.06, 1.0), metallic=0.0, roughness=0.9),
    GIFT_RED: dict(base=(0.62, 0.045, 0.06, 1.0), metallic=0.02, roughness=0.52,
                   emissive=(0.10, 0.008, 0.012)),
    GOLD: dict(base=(1.0, 0.72, 0.26, 1.0), metallic=0.72, roughness=0.28,
               emissive=(0.10, 0.055, 0.01)),
    WARM: dict(base=(1.0, 0.88, 0.58, 1.0), metallic=0.0, roughness=0.42,
               emissive=(0.96, 0.58, 0.18)),
}


def normal(a, b, c):
    ux, uy, uz = b[0] - a[0], b[1] - a[1], b[2] - a[2]
    vx, vy, vz = c[0] - a[0], c[1] - a[1], c[2] - a[2]
    nx, ny, nz = uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx
    length = math.sqrt(nx * nx + ny * ny + nz * nz)
    if length < 1e-8:
        return None
    return nx / length, ny / length, nz / length


class Builder:
    def __init__(self):
        self.geometry = {name: {'positions': [], 'normals': [], 'indices': []}
                         for name in MATERIALS}

    def triangle(self, material, a, b, c, outward=None):
        nn = normal(a, b, c)
        if nn is None:
            return
        if outward is not None:
            mx = (a[0] + b[0] + c[0]) / 3 - outward[0]
            my = (a[1] + b[1] + c[1]) / 3 - outward[1]
            mz = (a[2] + b[2] + c[2]) / 3 - outward[2]
            if nn[0] * mx + nn[1] * my + nn[2] * mz < 0:
                b, c = c, b
                nn = (-nn[0], -nn[1], -nn[2])
        data = self.geometry[material]
        base = len(data['positions'])
        data['positions'].extend((a, b, c))
        data['normals'].extend((nn, nn, nn))
        data['indices'].extend((base, base + 1, base + 2))

    def quad(self, material, a, b, c, d, outward=None):
        self.triangle(material, a, b, c, outward)
        self.triangle(material, a, c, d, outward)

    def box(self, material, center, size, yaw=0.0):
        cx, cy, cz = center
        sx, sy, sz = size
        hx, hy, hz = sx / 2, sy / 2, sz / 2
        cos_y, sin_y = math.cos(yaw), math.sin(yaw)

        def point(x, y, z):
            return (cx + x * cos_y + z * sin_y, cy + y, cz - x * sin_y + z * cos_y)

        x0, x1 = -hx, hx
        y0, y1 = -hy, hy
        z0, z1 = -hz, hz
        corners = [point(x, y, z) for x in (x0, x1) for y in (y0, y1) for z in (z0, z1)]
        center_point = (cx, cy, cz)
        # Faces are ordered CCW from outside, but triangle() also flips against
        # the geometric centre so mirrored yaw rotations cannot invert lighting.
        self.quad(material, corners[2], corners[3], corners[7], corners[6], center_point)  # -X
        self.quad(material, corners[0], corners[1], corners[5], corners[4], center_point)  # +X
        self.quad(material, corners[1], corners[3], corners[7], corners[5], center_point)  # -Y
        self.quad(material, corners[0], corners[2], corners[6], corners[4], center_point)  # +Y
        self.quad(material, corners[0], corners[1], corners[3], corners[2], center_point)  # -Z
        self.quad(material, corners[4], corners[5], corners[7], corners[6], center_point)  # +Z

    def cone(self, material, base_y, center_xz, radius, height, segments=12,
             tip=0.03, with_cap=False):
        cx, cz = center_xz
        apex = (cx, base_y + height, cz)
        ring = []
        for index in range(segments):
            angle = index / segments * math.tau
            ring.append((cx + radius * math.cos(angle), base_y, cz + radius * math.sin(angle)))
        axis_mid = (cx, base_y + height * 0.45, cz)
        for index in range(segments):
            a = ring[index]
            b = ring[(index + 1) % segments]
            self.triangle(material, a, b, apex, axis_mid)
        if with_cap:
            bottom = (cx, base_y, cz)
            for index in range(segments):
                a = ring[index]
                b = ring[(index + 1) % segments]
                self.triangle(material, a, b, bottom, bottom)
        if tip > 0:
            # A tiny upward cone softens the silhouette at the top.
            self.triangle(material, (cx, base_y + height, cz - tip),
                          (cx, base_y + height, cz + tip),
                          (cx, base_y + height + tip * 2.2, cz), axis_mid)

    def cylinder(self, material, center, radius, height, segments=8, with_caps=True):
        cx, cy, cz = center
        bottom_y = cy - height / 2
        top_y = cy + height / 2
        lower, upper = [], []
        for index in range(segments):
            angle = index / segments * math.tau
            x, z = cx + radius * math.cos(angle), cz + radius * math.sin(angle)
            lower.append((x, bottom_y, z))
            upper.append((x, top_y, z))
        center_mid = (cx, cy, cz)
        for index in range(segments):
            a, b = lower[index], lower[(index + 1) % segments]
            c, d = upper[(index + 1) % segments], upper[index]
            self.quad(material, a, b, c, d, center_mid)
        if with_caps:
            top_center = (cx, top_y, cz)
            bottom_center = (cx, bottom_y, cz)
            for index in range(segments):
                a, b = upper[index], upper[(index + 1) % segments]
                self.triangle(material, a, b, top_center, top_center)
                a, b = lower[index], lower[(index + 1) % segments]
                self.triangle(material, a, b, bottom_center, bottom_center)

    def sphere(self, material, center, radius, segments=8, rings=5, squash=1.0):
        cx, cy, cz = center
        points = []
        for ring in range(rings + 1):
            theta = ring / rings * math.pi
            y = cy + math.cos(theta) * radius * squash
            band = max(1e-5, math.sin(theta) * radius)
            row = []
            for segment in range(segments):
                angle = segment / segments * math.tau
                row.append((cx + band * math.cos(angle), y, cz + band * math.sin(angle)))
            points.append(row)
        center_point = (cx, cy, cz)
        for ring in range(rings):
            for segment in range(segments):
                a = points[ring][segment]
                b = points[ring][(segment + 1) % segments]
                c = points[ring + 1][(segment + 1) % segments]
                d = points[ring + 1][segment]
                if ring > 0:
                    self.triangle(material, a, b, c, center_point)
                if ring < rings - 1:
                    self.triangle(material, a, c, d, center_point)

    def octahedron(self, material, center, radius):
        cx, cy, cz = center
        up = (cx, cy + radius, cz)
        down = (cx, cy - radius, cz)
        left = (cx - radius, cy, cz)
        right = (cx + radius, cy, cz)
        front = (cx, cy, cz + radius)
        back = (cx, cy, cz - radius)
        for a, b in ((left, front), (front, right), (right, back), (back, left)):
            self.triangle(material, a, b, up, center)
            self.triangle(material, b, a, down, center)

    def star(self, material, center, outer, inner, thickness, points=5, yaw=0.0):
        cx, cy, cz = center
        cos_y, sin_y = math.cos(yaw), math.sin(yaw)

        def place(x, y, z):
            return (cx + x * cos_y + z * sin_y, cy + y, cz - x * sin_y + z * cos_y)

        outline = []
        for index in range(points * 2):
            angle = index / (points * 2) * math.tau + math.pi / 2
            radius = outer if index % 2 == 0 else inner
            outline.append((math.cos(angle) * radius, math.sin(angle) * radius))
        front = [place(x, y, thickness / 2) for x, y in outline]
        back = [place(x, y, -thickness / 2) for x, y in outline]
        front_center = place(0, 0, thickness / 2)
        back_center = place(0, 0, -thickness / 2)
        for index in range(len(outline)):
            a, b = front[index], front[(index + 1) % len(outline)]
            self.triangle(material, a, b, front_center, front_center)
            a, b = back[index], back[(index + 1) % len(outline)]
            self.triangle(material, a, b, back_center, back_center)
            self.quad(material, front[index], front[(index + 1) % len(outline)],
                      back[(index + 1) % len(outline)], back[index], (cx, cy, cz))

    def torus(self, material, center, major, minor, segments=10, rings=6, yaw=0.0):
        cx, cy, cz = center
        cos_y, sin_y = math.cos(yaw), math.sin(yaw)

        def place(x, y, z):
            return (cx + x * cos_y + z * sin_y, cy + y, cz - x * sin_y + z * cos_y)

        grid = []
        for segment in range(segments):
            u = segment / segments * math.tau
            row = []
            for ring in range(rings):
                v = ring / rings * math.tau
                radial = major + minor * math.cos(v)
                row.append(place(math.cos(u) * radial, math.sin(u) * radial,
                                 minor * math.sin(v)))
            grid.append(row)
        for segment in range(segments):
            for ring in range(rings):
                a = grid[segment][ring]
                b = grid[(segment + 1) % segments][ring]
                c = grid[(segment + 1) % segments][(ring + 1) % rings]
                d = grid[segment][(ring + 1) % rings]
                self.quad(material, a, b, c, d, (cx, cy, cz))

    def stats(self):
        return {name: {'triangles': len(data['indices']) // 3,
                       'vertices': len(data['positions'])}
                for name, data in self.geometry.items()
                if data['indices']}


def write_glb(path, builder, name):
    binary = bytearray()
    views = []

    def view(data, target):
        while len(binary) % 4:
            binary.append(0)
        offset = len(binary)
        binary.extend(data)
        while len(binary) % 4:
            binary.append(0)
        views.append({'buffer': 0, 'byteOffset': offset, 'byteLength': len(data),
                      'target': target})
        return len(views) - 1

    accessors, primitives = [], []
    for material_name in MATERIALS:
        data = builder.geometry[material_name]
        if not data['indices']:
            continue
        positions = b''.join(struct.pack('<3f', *point) for point in data['positions'])
        normals = b''.join(struct.pack('<3f', *vector) for vector in data['normals'])
        max_index = max(data['indices'])
        index_format = '<H' if max_index < 65536 else '<I'
        indices = b''.join(struct.pack(index_format, index) for index in data['indices'])
        xyz = list(zip(*data['positions']))
        accessors.append({
            'bufferView': view(positions, 34962), 'componentType': 5126,
            'count': len(data['positions']), 'type': 'VEC3',
            'min': [min(axis) for axis in xyz], 'max': [max(axis) for axis in xyz],
        })
        position_accessor = len(accessors) - 1
        accessors.append({
            'bufferView': view(normals, 34962), 'componentType': 5126,
            'count': len(data['normals']), 'type': 'VEC3',
        })
        normal_accessor = len(accessors) - 1
        accessors.append({
            'bufferView': view(indices, 34963),
            'componentType': 5123 if max_index < 65536 else 5125,
            'count': len(data['indices']), 'type': 'SCALAR',
            'min': [0], 'max': [max_index],
        })
        primitives.append({
            'attributes': {'POSITION': position_accessor, 'NORMAL': normal_accessor},
            'indices': len(accessors) - 1,
            'material': list(MATERIALS).index(material_name),
        })

    document = {
        'asset': {'version': '2.0', 'generator': 'ExploreDeeper procedural Christmas assets'},
        'scene': 0,
        'scenes': [{'nodes': [0]}],
        'nodes': [{'name': name, 'mesh': 0}],
        'meshes': [{'name': name, 'primitives': primitives}],
        'materials': [
            {
                'name': material_name,
                'doubleSided': True,
                'pbrMetallicRoughness': {
                    'baseColorFactor': list(spec['base']),
                    'metallicFactor': spec['metallic'],
                    'roughnessFactor': spec['roughness'],
                },
                **({'emissiveFactor': list(spec['emissive'])} if 'emissive' in spec else {}),
            }
            for material_name, spec in MATERIALS.items()
        ],
        'accessors': accessors,
        'bufferViews': views,
        'buffers': [{'byteLength': len(binary)}],
    }
    json_chunk = json.dumps(document, separators=(',', ':')).encode('utf-8')
    while len(json_chunk) % 4:
        json_chunk += b' '
    total = 12 + 8 + len(json_chunk) + 8 + len(binary)
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open('wb') as output:
        output.write(struct.pack('<III', 0x46546C67, 2, total))
        output.write(struct.pack('<II', len(json_chunk), 0x4E4F534A))
        output.write(json_chunk)
        output.write(struct.pack('<II', len(binary), 0x004E4942))
        output.write(binary)
    return path


def add_pine(builder, x, z, base_y, radius, height, tiers=3, star=False):
    builder.cylinder(STONE, (x, base_y + 0.26, z), 0.075, 0.52, 10)
    tier_height = height / (tiers * 0.72 + 0.28)
    current = base_y
    for tier in range(tiers):
        scale = 1.0 - tier * 0.24
        tier_r = radius * scale
        seg = 20 if radius > 0.9 else 16
        builder.cone(PINE, current, (x, z), tier_r, tier_height * 1.18, seg)
        # A thin snow lip on the outer branch edge (not a full white cone) so
        # the tree stays green with snow-dusted boughs.
        builder.cone(SNOW, current + tier_height * 0.02, (x, z),
                     tier_r * 1.02, tier_height * 0.10, seg)
        current += tier_height * 0.62
    top = base_y + height
    if star:
        builder.star(GOLD, (x, top + 0.12, z), 0.20, 0.085, 0.05)


def decorate_pine(builder, x, z, base_y, radius, height, ornaments=6):
    for index in range(ornaments):
        angle = index / ornaments * math.tau + 0.4
        level = base_y + height * (0.24 + (index % 3) * 0.18)
        ring = radius * (1.0 - (level - base_y) / height) * 0.72
        material = GIFT_RED if index % 2 == 0 else GOLD
        builder.sphere(material, (x + math.cos(angle) * ring, level, z + math.sin(angle) * ring),
                       0.12, 7, 4)


def build_wall_module():
    builder = Builder()
    # Snowy shelf projecting from the cavern wall.  The module has no wall
    # panel: the continuous rock shell remains the wall behind it.
    builder.box(STONE, (0, -1.64, 0.10), (5.25, 0.34, 1.95))
    builder.box(SNOW, (0, -1.39, 0.10), (5.38, 0.16, 2.06))
    builder.sphere(SNOW, (-2.25, -1.27, 0.55), 0.52, 8, 4, squash=0.38)
    builder.sphere(SNOW, (0.35, -1.28, 0.95), 0.38, 8, 4, squash=0.34)
    builder.sphere(SNOW, (2.32, -1.27, -0.28), 0.33, 7, 4, squash=0.36)

    add_pine(builder, -1.05, 0.25, -1.22, 1.18, 3.15, 3, star=True)
    decorate_pine(builder, -1.05, 0.25, -1.22, 1.18, 3.15, 7)
    add_pine(builder, 1.55, 0.42, -1.22, 0.72, 2.05, 3)

    # Gift stacks with ribbons.
    gifts = [
        (-2.10, 1.10, 0.58, 0.44, 0.56, GIFT_RED),
        (-1.34, 1.24, 0.40, 0.34, 0.42, GOLD),
        (0.28, 1.08, 0.50, 0.42, 0.46, GIFT_RED),
        (2.12, 0.72, 0.36, 0.30, 0.38, GIFT_RED),
    ]
    for index, (x, z, sx, sy, sz, material) in enumerate(gifts):
        y = -1.22 + sy / 2
        builder.box(material, (x, y, z), (sx, sy, sz), yaw=index * 0.37)
        builder.box(GOLD, (x, y - 0.01, z), (sx + 0.02, sy + 0.02, 0.075), yaw=index * 0.37)
        builder.box(GOLD, (x, y - 0.01, z), (0.075, sy + 0.02, sz + 0.02), yaw=index * 0.37)

    # Lantern with a warm glass core.
    builder.box(STONE, (2.45, -0.55, 0.28), (0.32, 0.08, 0.32))
    builder.box(STONE, (2.45, -1.15, 0.28), (0.32, 0.08, 0.32))
    for dx in (-0.13, 0.13):
        builder.box(STONE, (2.45 + dx, -0.85, 0.14), (0.05, 0.52, 0.05))
        builder.box(STONE, (2.45 + dx, -0.85, 0.42), (0.05, 0.52, 0.05))
    builder.box(WARM, (2.45, -0.85, 0.28), (0.20, 0.42, 0.20))

    # Fairy-light catenary between the two pines.
    previous = None
    for index in range(15):
        t = index / 14
        x = -1.05 + (1.55 + 1.05) * t
        y = 1.72 + math.sin(t * math.pi) * -0.46 + math.sin(t * math.tau) * 0.05
        z = 0.38 + math.sin(t * math.pi) * 0.34
        point = (x, y, z)
        if previous is not None:
            builder.cylinder(STONE, ((previous[0] + x) / 2, (previous[1] + y) / 2,
                                    (previous[2] + z) / 2), 0.008,
                             math.dist(previous, point), 4, False)
        builder.octahedron(WARM if index % 3 else GOLD, point, 0.075)
        previous = point

    return builder


def build_hero_tree():
    builder = Builder()
    builder.sphere(SNOW, (0, 0.10, 0), 1.30, 16, 7, squash=0.22)
    builder.cylinder(BARK, (0, 0.62, 0), 0.20, 1.10, 14)
    tiers = [(1.45, 1.65, 0.30), (1.12, 1.45, 1.05), (0.80, 1.30, 1.85)]
    for radius, height, base in tiers:
        builder.cone(PINE, base, (0, 0), radius, height, 28)
        # Subtle snow lip along each tier's outer edge.
        builder.cone(SNOW, base + height * 0.02, (0, 0), radius * 1.02, height * 0.10, 28)
    builder.cylinder(BARK, (0, 3.70, 0), 0.075, 0.30, 10)
    builder.star(GOLD, (0, 4.00, 0), 0.34, 0.14, 0.09)

    # Spiral fairy lights: small round glowing bulbs rather than large gems.
    for index in range(34):
        t = index / 33
        angle = index * 2.05
        radius = 1.44 * (1.0 - t) + 0.18
        level = 0.55 + t * 2.95
        builder.sphere(WARM if index % 4 else GOLD,
                       (math.cos(angle) * radius, level, math.sin(angle) * radius),
                       0.062 if index % 4 else 0.055, 10, 6)
    # Baubles: many small high-segment spheres, red/gold/ice, nested on boughs.
    for index in range(26):
        angle = index / 26 * math.tau + 0.3
        level = 0.92 + (index % 6) * 0.36
        radius = 1.36 * (1.0 - (level - 0.5) / 3.1) * 0.80
        material = (GIFT_RED if index % 3 == 0 else GOLD) if index % 5 else SNOW
        builder.sphere(material,
                       (math.cos(angle) * radius, level, math.sin(angle) * radius),
                       0.105 if index % 4 == 0 else 0.082, 12, 8)

    # Presents around the base, visible from the player's standing height.
    presents = [
        (-1.35, 0.55, 0.62, 0.48, 0.60, GIFT_RED),
        (1.18, 0.85, 0.48, 0.40, 0.46, GOLD),
        (1.60, -0.35, 0.38, 0.32, 0.36, GIFT_RED),
        (-1.72, -0.55, 0.34, 0.30, 0.34, GIFT_RED),
        (0.18, 1.38, 0.52, 0.44, 0.50, GIFT_RED),
    ]
    for index, (x, z, sx, sy, sz, material) in enumerate(presents):
        y = 0.08 + sy / 2
        yaw = index * 0.53
        builder.box(material, (x, y, z), (sx, sy, sz), yaw=yaw)
        builder.box(GOLD, (x, y, z), (sx + 0.025, sy + 0.025, 0.08), yaw=yaw)
        builder.box(GOLD, (x, y, z), (0.08, sy + 0.025, sz + 0.025), yaw=yaw)

    # Two candy canes made from stacked short cylinders keep the silhouette playful.
    for side in (-1.0, 1.0):
        for index in range(6):
            height = 0.12 + index * 0.15
            builder.cylinder(GIFT_RED if index % 2 == 0 else SNOW,
                             (side * 1.98, height, 2.02), 0.055, 0.15, 7, False)
        builder.torus(GIFT_RED, (side * 1.88, 1.05, 2.02), 0.13, 0.05, 8, 4)
    return builder


def main():
    wall = build_wall_module()
    hero = build_hero_tree()
    wall_path = write_glb(OUTPUT / 'wall_module.glb', wall, 'ChristmasWallModule')
    hero_path = write_glb(OUTPUT / 'hero_tree.glb', hero, 'ChristmasHeroTree')
    report = {
        'wall_module': wall.stats(),
        'hero_tree': hero.stats(),
        'wall_bytes': wall_path.stat().st_size,
        'hero_bytes': hero_path.stat().st_size,
    }
    report_dir = ROOT / '.scratch'
    report_dir.mkdir(exist_ok=True)
    (report_dir / 'christmas-assets.json').write_text(json.dumps(report, indent=2))
    wall_triangles = sum(value['triangles'] for value in report['wall_module'].values())
    hero_triangles = sum(value['triangles'] for value in report['hero_tree'].values())
    print(f'PASS: wall module {wall_triangles} tris / {report["wall_bytes"]} bytes, '
          f'hero tree {hero_triangles} tris / {report["hero_bytes"]} bytes')


if __name__ == '__main__':
    main()
