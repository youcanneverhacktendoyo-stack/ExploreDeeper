"""Blender 5.x: author the expedition landmarks and an editable, lit review file.

Runtime local coordinates: metres, glTF +Y up / +Z into the shaft.
Blender modelling convention below: +Z up / -Y into the shaft.
Run: Blender -b -t 8 -P tools/build_geological_expedition.py -- --render all
"""
import argparse
import json
import math
import random
import subprocess
import sys
from pathlib import Path

import bpy
from mathutils import Vector
from mathutils.noise import noise_vector

ROOT = Path(__file__).resolve().parents[1]
ASSET = ROOT / 'app/src/main/assets'
OUT = ASSET / 'models/expedition'
ART = ROOT / 'artifacts'
REVIEW = ART / 'geological-review'
TEX = ART / 'environment-textures'
OPT = ART / 'expedition-textures'
ROCK = ASSET / 'textures/rock/Rock064_1K-JPG'
PARTS = [
    ('lantern_ledge', 'sedimentary_caverns', 12, 153, (.98, .70, .40)),
    ('calcite_gallery', 'sedimentary_caverns', 40, 207, (.92, .78, .54)),
    ('icefall', 'frozen_permafrost', 83, 160, (.43, .72, 1)),
    ('mine_hoist', 'abandoned_mine', 172, 207, (1, .64, .32)),
    ('magma_seam', 'lava_rift', 264, 219, (1, .29, .07)),
    ('quartz_fault', 'granite_mantle', 374, 147, (.65, .83, 1)),
    ('buried_archive', 'ancient_ruins', 474, 202, (.72, .87, .68)),
    ('core_conduit', 'core_anomaly', 576, 152, (.58, .77, 1)),
    ('black_chamber', 'infinite_abyss', 668, 222, (.55, .63, .82)),
    ('core', 'lava_rift', 719, 169, (1, .52, .18)),
]

def texture(path, kind='data'):
    """Bound GPU decode sizes and keep roughness/normal maps linear."""
    path = Path(path)
    target = OPT/f'{path.stem}-{kind}.jpg'
    if not target.exists():
        args = ['magick', str(path), '-resize', '768x768>', '-strip']
        if kind == 'wood':
            args += ['-modulate', '57,62,100', '-gamma', '.87']
        elif kind == 'metal':
            args += ['-modulate', '61,75,100']
        elif kind == 'shell':
            args += ['-modulate', '66,76,100', '-gamma', '.88']
        elif kind == 'ice':
            args += ['-modulate', '112,62,100', '-colorize', '0']
        args += ['-sampling-factor', '4:4:4', '-quality', '82', str(target)]
        subprocess.run(args, check=True)
    return target


def surface(name, color, roughness, metal=0, emission=0, maps=None, normal_scale=.72):
    mat = bpy.data.materials.new(name)
    mat.use_nodes = True
    nodes, links = mat.node_tree.nodes, mat.node_tree.links
    bs = nodes.get('Principled BSDF')
    bs.inputs['Base Color'].default_value = (*color, 1)
    bs.inputs['Roughness'].default_value = roughness
    bs.inputs['Metallic'].default_value = metal
    if emission:
        bs.inputs['Emission Color'].default_value = (*color, 1)
        bs.inputs['Emission Strength'].default_value = emission
    if maps:
        def image(path, linear=False):
            node = nodes.new('ShaderNodeTexImage')
            # Dedicated suffix prevents rock albedo and data textures sharing a color space.
            node.image = bpy.data.images.load(str(texture(path) if not Path(path).is_relative_to(OPT) else path),
                                               check_existing=True)
            if linear:
                node.image.colorspace_settings.name = 'Non-Color'
            return node
        albedo, stem = maps
        links.new(image(albedo).outputs['Color'], bs.inputs['Base Color'])
        normal = nodes.new('ShaderNodeNormalMap')
        normal.inputs['Strength'].default_value = normal_scale
        links.new(image(f'{stem}_NormalGL.jpg', True).outputs['Color'], normal.inputs['Color'])
        links.new(normal.outputs['Normal'], bs.inputs['Normal'])
        if roughness >= .5:
            links.new(image(f'{stem}_Roughness.jpg', True).outputs['Color'], bs.inputs['Roughness'])
    return mat


def make_mesh(group, name, vertices, faces, mat, smooth=False, uv=None):
    data = bpy.data.meshes.new(name)
    data.from_pydata(vertices, [], faces)
    data.update()
    if uv:
        layer = data.uv_layers.new(name='UVMap')
        for poly in data.polygons:
            for index in poly.loop_indices:
                layer.data[index].uv = uv[data.loops[index].vertex_index]
    for poly in data.polygons:
        poly.use_smooth = smooth
    data.materials.append(mat)
    obj = bpy.data.objects.new(name, data)
    group.objects.link(obj)
    return obj


def move_to(group, obj, name, mat):
    for link in list(obj.users_collection):
        link.objects.unlink(obj)
    group.objects.link(obj)
    obj.name = name
    obj.data.materials.append(mat)
    return obj


def box(group, name, at, size, mat, bevel=.025):
    bpy.ops.mesh.primitive_cube_add(size=1, location=at)
    obj = move_to(group, bpy.context.object, name, mat)
    obj.scale = size
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    if bevel:
        mod = obj.modifiers.new('Weathered corners', 'BEVEL')
        mod.width, mod.segments = bevel, 1 if bevel > .04 else 2
        bpy.ops.object.modifier_apply(modifier=mod.name)
    return obj


def bar(group, name, a, b, w, d, mat):
    vec = Vector(b) - Vector(a)
    obj = box(group, name, (Vector(a) + Vector(b)) * .5, (w, d, vec.length), mat,
              min(.045, w * .13, d * .13))
    obj.rotation_mode = 'QUATERNION'
    obj.rotation_quaternion = vec.to_track_quat('Z', 'Y')
    return obj


def cylinder(group, name, a, b, radius, mat, sides=12):
    axis = Vector(b) - Vector(a)
    bpy.ops.mesh.primitive_cylinder_add(vertices=sides, radius=radius, depth=axis.length,
                                       location=(Vector(a) + Vector(b)) * .5)
    obj = move_to(group, bpy.context.object, name, mat)
    obj.rotation_mode = 'QUATERNION'
    obj.rotation_quaternion = axis.to_track_quat('Z', 'Y')
    return obj


def lan(group, at, iron, glass):
    x, y, z = at
    bar(group, 'Forged wall bracket', (x, y + .34, z + .20), (x, y - .10, z + .12), .085, .085, iron)
    box(group, 'Cast lantern foot', (x, y, z - .19), (.29, .25, .082), iron)
    box(group, 'Warm lamp behind guard', (x, y, z), (.18, .155, .33), glass)
    box(group, 'Hood', (x, y, z + .21), (.32, .31, .085), iron)
    for i in (-1, 1):
        for j in (-1, 1):
            x0, y0 = x + i * .113, y + j * .097
            cylinder(group, 'Lantern guard', (x0, y0, z - .17), (x0, y0, z + .19), .016, iron, 8)


def rounded_stone(group, name, at, size, material, seed, frequency=2.6):
    bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=2, radius=1, location=at)
    obj = move_to(group, bpy.context.object, name, material)
    rnd = random.Random(seed)
    for v in obj.data.vertices:
        k = v.co
        off = noise_vector(Vector((k.x * frequency + seed * .17, k.y * 3.1, k.z * 5.8)))[0]
        r = 1 + .18 * off + rnd.uniform(-.06, .06)
        k.x *= r * size[0]
        k.y *= r * size[1]
        k.z = max(-.85, min(.87, k.z * 1.18)) * r * size[2]
    obj.rotation_euler[1] = rnd.uniform(-.23, .23)
    for poly in obj.data.polygons:
        poly.use_smooth = True
    return obj


def tube(group, name, points, mat, sides=10):
    """Tapered, irregular Z-oriented section with continuous texture coordinates."""
    vertices, uv, faces = [], [], []
    for row, (x, y, z, rx, ry) in enumerate(points):
        for side in range(sides):
            t = math.tau * side / sides
            perturb = 1 + .075 * math.cos(t * 3 + row * .37) + .048 * math.sin(t * 5 - row)
            vertices.append((x + math.cos(t) * rx * perturb, y + math.sin(t) * ry * perturb, z))
            uv.append((side / sides, z * .49))
    for row in range(len(points) - 1):
        for i in range(sides):
            a, b = row * sides + i, row * sides + (i + 1) % sides
            faces.append((a, b, b + sides, a + sides))
    faces.extend((tuple(reversed(range(sides))), tuple(range(len(vertices) - sides, len(vertices)))))
    if points[-1][2] < points[0][2]:
        faces = [tuple(reversed(face)) for face in faces]
    return make_mesh(group, name, vertices, faces, mat, sides > 7, uv)


def bedrock(group, material, phase, sharpness):
    """Continuous profile, feathered at all edges so it unions visually with the main shell."""
    vertices, faces, uv = [], [], []
    nx, nz = 30, 34
    for j in range(nz + 1):
        s = j / nz
        z = (s - .5) * 11
        for i in range(nx + 1):
            t = i / nx
            x = (t - .5) * 7.7
            mask = max(0, math.sin(math.pi * s) * math.sin(math.pi * t)) ** .54
            waves = .27 * math.sin(z * 2.4 + x * .46 + phase) + .15 * math.sin(z * 5.4 + x * 1.05)
            n = noise_vector(Vector((x * 1.3 + phase, z * .93, phase)))[0]
            y = .34 - (max(.12, .66 + waves + n * sharpness)) * mask
            vertices.append((x, y, z))
            uv.append((x / 2.1, z / 2.1))
            if j and i:
                a = j * (nx + 1) + i
                faces.append((a - nx - 2, a - nx - 1, a, a - 1))
    return make_mesh(group, 'Curving load-bearing strata', vertices, faces, material, True, uv)


def continuous_review_and_game_shell(group):
    """A closed circumference with periodically matching edge positions, normals and UVs."""
    count, rings, height = 64, 44, 24.32
    rock = surface('Shaft rock • dark wet fractures', (.22,.23,.24), .83,
                   maps=(texture(f'{ROCK}_Color.jpg', 'shell'), ROCK), normal_scale=.56)

    def point(angle, t):
        warped = t + .54*math.sin(3*angle + t) + .19*math.sin(7*angle - 2*t)
        relief = (.25*math.sin(5*angle + 2*t) + .13*math.cos(9*angle - 3*t)
                  + .09*math.sin(13*angle + 4*warped) + .064*math.sin(19*angle - 9*warped))
        return Vector(((7.15+relief)*math.cos(angle), (7.85+relief)*math.sin(angle),
                       (t/math.tau-.5)*height))
    verts, normals, faces = [], [], []
    for row in range(rings+1):
        t = math.tau * row / rings
        for k in range(count):
            angle = math.tau * k / count
            verts.append(point(angle,t))
            a = point(angle+.001,t)-point(angle-.001,t)
            axis = point(angle,t+.001)-point(angle,t-.001)
            normals.append(axis.cross(a).normalized())
            if row < rings:
                n = row*count+k
                f = row*count+(k+1)%count
                faces.append((n,n+count,f+count,f))
    shell = make_mesh(group,'Fractured continuous shaft',verts,faces,rock,True)
    uv = shell.data.uv_layers.new(name='Meters')
    for poly in shell.data.polygons:
        row,k = divmod(poly.index,count)
        for index, (u,v) in zip(poly.loop_indices, ((k,row),(k,row+1),(k+1,row+1),(k+1,row))):
            # Periodic 11 × 9 textures; diagonal drift breaks the metre-long striping.
            uv.data[index].uv = (11*u/count+2*v/rings,9*v/rings)
    shell.data.normals_split_custom_set_from_vertices(normals)
    bpy.ops.object.select_all(action='DESELECT')
    shell.select_set(True)
    bpy.context.view_layer.objects.active = shell
    bpy.ops.export_scene.gltf(filepath=str(OUT/'expedition_cavern.glb'), export_format='GLB',
        use_selection=True, use_active_scene=True, export_animations=False, export_image_format='JPEG')
    return shell


def design(group, name, m, seed):
    rng = random.Random(seed)
    rock, wet, metal, wood, ice, calc, glow, ember = (m[k] for k in
        ('rock', 'wet', 'metal', 'wood', 'ice', 'calc', 'glow', 'ember'))
    bedrock(group, rock, seed * .24, .52 if name in ('magma_seam', 'black_chamber', 'core') else .34)
    if name in ('lantern_ledge', 'buried_archive'):
        for row in range(6 if name == 'lantern_ledge' else 9):
            z = (-2.1 if name == 'lantern_ledge' else -3.45) + row * .57
            for col in range(7):
                x = (col - 3) * .73 + (.32 if row % 2 else 0)
                if name == 'buried_archive' and abs(x) < 1.32 and -2.3 < z < 1.25:
                    continue
                block = box(group, 'Weathered ashlar', (x, -.24 + rng.uniform(-.055, .055), z),
                            (.72 + rng.uniform(-.08, .04), .60 + rng.random() * .13, .55), rock, .065)
                block.rotation_euler[1] = rng.uniform(-.045, .045)
        for side in (-1, 1):
            lan(group, (side * 1.81, -.70, -.30), metal, glow)
        for i in range(4):
            rounded_stone(group, 'Rock shelf beneath masonry', ((i - 1.5)*1.1, -.21, -2.8), (1.1, .64, .61), wet, seed+i)
        if name == 'buried_archive':
            for i in range(12):
                t = math.pi * (i + .5) / 12
                wedge = box(group, 'Arch voussoir', (math.cos(t)*1.38, -.48, .43+math.sin(t)*1.39),
                            (.38, .59, .46), rock, .056)
                wedge.rotation_euler[1] = t - math.pi/2
            for side in (-1, 1):
                for k in range(5):
                    box(group, 'Door jamb', (side*1.41, -.51, -2.35+k*.59), (.51, .5, .58), rock, .049)
            box(group, 'Inset door threshold', (0, -.4, -2.67), (3.63, .89, .31), wet, .065)
            box(group, 'Sealed stone door', (.07, -.37, -.93), (2.44, .38, 3.13), rock, .10)

    elif name in ('calcite_gallery', 'icefall'):
        is_ice = name == 'icefall'
        mineral = ice if is_ice else calc
        for i in range(5):
            rounded_stone(group, 'Overhanging mineral ledge', ((i-2)*1.15, -.23, 3.1+rng.uniform(-.23,.24)),
                          (1.05, .70, .54), wet, seed+i)
        for i in range(17 if is_ice else 15):
            x = (i - 7) * .36 + rng.uniform(-.13, .12)
            y = -.51 - rng.uniform(0, .28)
            z = 2.98 + rng.uniform(-.31, .36)
            length = rng.uniform(1.8, 4.25) if is_ice else rng.uniform(.72, 3.40)
            width = rng.uniform(.13, .30)
            points = []
            for row in range(11):
                t = row / 10
                taper = (1-t)**(.54 if is_ice else .73) + .039
                radius = width * taper * (1 + .09*math.sin(row*1.9 + i))
                points.append((x+math.sin(t*2.2+i)*.12*t, y+.36*t, z-length*t, radius, radius*.64))
            tube(group, 'Ice drips' if is_ice else 'Calcite dripstone', points, mineral, 9)
        for index in range(6):
            z = -1.6 - .53 * index
            rounded_stone(group, 'Mineral-coated rock lip', (math.sin(index*.8)*1.23, -.33, z),
                          (1.35, .56, .28), mineral if index % 3 == 0 else wet, seed+60+index)

    elif name == 'mine_hoist':
        for side in (-1,1):
            x = side * 2.11
            bar(group, 'Mortised timber post', (x,-.38,-3.8), (x,-.38,3.65), .36, .65, wood)
            bar(group, 'Diagonal brace', (x,-.73,-.14), (x*.53,-.73,1.83), .16, .15, wood)
            bar(group, 'Shaft guide rail', (side*1.49,-.85,-5.0), (side*1.49,-.85,4.18), .098, .10, metal)
            lan(group, (x,-.92,.89), metal, glow)
        for z in (-2.1, 1.92, 3.62):
            bar(group, 'Mortised cross timber', (-2.45,-.36,z), (2.45,-.36,z), .35, .74, wood)
        for n in range(12):
            x = (n-5.5)*.29
            box(group, 'Split deck plank', (x,-.46,-2.38), (.282,.89,.12), wood, .014)
        for side in (-1,1):
            x = side*.77
            cylinder(group, 'Cable', (x,-.89,3.52), (x,-.89,-1.35), .032, metal)
            cylinder(group, 'Fixed-hoist drum flange', (x-.08,-.52,3.2), (x+.08,-.52,3.2), .43, metal, 20)
        cylinder(group, 'Winch drum', (-.77,-.52,3.2), (.77,-.52,3.2), .23, metal, 20)
        box(group, 'Ore skip', (0,-.47,-1.66), (1.64,.66,.77), metal, .08)

    elif name in ('magma_seam', 'black_chamber', 'core'):
        for i in range(13):
            col, level = i % 7, i // 7
            x = (col - 3)*.80 + level*.25
            start = -4.82 + level*2.8 + rng.uniform(-.37,.32)
            end = start + rng.uniform(2.6,5.1)
            width = rng.uniform(.39,.63)
            tube(group, 'Cooling-jointed basalt prism',
                 [(x,-.22,start,width*.88,width*.89),
                  (x+rng.uniform(-.16,.16),-.25,(start+end)/2,width*.96,width),
                  (x+rng.uniform(-.13,.24),-.19,end-.18,width*.93,width*.90),
                  (x+.12,-.12,end,width*.71,width*.74)], rock, 6)
        for i in range(7 if name != 'black_chamber' else 2):
            x = i*.84-2.52
            z = -3.93 + rng.uniform(-.23,.28)
            bar(group, 'Hot fracture in recessed joint', (x,-.54,z), (x+.24,-.55,z+2.4),
                .061 if name != 'black_chamber' else .039, .045, ember)
        for i in range(7):
            x = (i-3)*.72
            rounded_stone(group,'Broken basalt at ledge', (x,-.39,-3.87+rng.random()*.42),
                          (.57,.40,.54), rock, seed+i+29)
        if name == 'core':
            for side in (-1,1):
                bar(group, 'Observation gantry anchored to basalt', (side*1.6,-.12,-3), (side*1.6,-.78,.6), .23, .21, metal)
            for x in (-1.6,0,1.6):
                box(group, 'Riveted instrument box', (x,-.72,.24), (.86,.34,.56), metal)
                box(group, 'Instrument light', (x,-.900,.27), (.36,.03,.072), glow, .006)

    elif name == 'quartz_fault':
        for i in range(10):
            z = -4.4 + i*.93
            x = (i-4.5)*.43
            rounded_stone(group, 'Angular granitoid fault breccia', (x,-.30,z), (1.42,.54,.58), rock, seed+i)
            for j in range(3):
                rx = x + rng.uniform(-.25,.26)
                tip = z + rng.uniform(.13,.61)
                tube(group, 'Quartz pocket in fault', [(rx,-.73,z,.14,.12), (rx+.16,-.74,tip-.07,.12,.097),
                      (rx+.19,-.78,tip,.014,.012)], calc, 6)

    elif name == 'core_conduit':
        for i in range(5):
            x = (i-2)*.69
            cylinder(group, 'Heat exchange pipe', (x,-.49,-4.76), (x,-.49,4.1), .245, metal)
            for z in (-3.4,-.7,2.7):
                cylinder(group, 'Pipe union', (x,-.49,z-.07), (x,-.49,z+.07), .302, metal)
            box(group, 'Gasket inset', (x,-.745,.4), (.082,.039,1.38), glow, .008)
        for z in (-3.25,2.62):
            bar(group, 'Anchored retaining beam', (-2,-.28,z), (2,-.28,z), .27, .66, metal)


def finish_geometry(group):
    """Curved contact with the common 360° substrate; keep all hard details in the wall strip."""
    meshes = [o for o in group.objects if o.type == 'MESH']
    for obj in meshes:
        if obj.data.uv_layers:
            # Cut a few distinct texture samples, and maintain meter-scale grain on timber/masonry.
            layer = obj.data.uv_layers.active
            sx = min(4, max(.42, max(obj.dimensions) * .78))
            seed = sum(ord(a) for a in obj.name) % 97 / 97
            if obj.name != 'Curving load-bearing strata':
                for uv in layer.data:
                    uv.uv = (uv.uv.x*sx+seed, uv.uv.y*sx+seed*.4)
        matrix = obj.matrix_world.copy()
        for v in obj.data.vertices:
            x, y, z = matrix @ v.co
            t = x / 7.47
            # Project the cross-section onto a broad arc; terrain edges enter the shaft shell.
            v.co = (math.sin(t)*(7.47+y), math.cos(t)*(7.47+y)-7.47, z)
        obj.matrix_world.identity()
    bpy.ops.object.select_all(action='DESELECT')
    for obj in meshes:
        obj.select_set(True)
    bpy.context.view_layer.objects.active = meshes[0]
    bpy.ops.object.join()
    return bpy.context.object


def camera_at(group, name, location, at, lens):
    data = bpy.data.cameras.new(name)
    obj = bpy.data.objects.new(name, data)
    group.objects.link(obj)
    obj.location = location
    obj.rotation_euler = (Vector(at)-obj.location).to_track_quat('-Z','Y').to_euler()
    data.lens, data.clip_start, data.clip_end = lens, .10, 85
    return obj


def area(group, name, pos, at, watts, color, size):
    data = bpy.data.lights.new(name, 'AREA')
    obj = bpy.data.objects.new(name, data)
    group.objects.link(obj)
    data.energy, data.color, data.shape, data.size = watts, color, 'DISK', size
    obj.location = pos
    obj.rotation_euler = (Vector(at)-obj.location).to_track_quat('-Z','Y').to_euler()


def review_collection(scene, key, color, shared_shell):
    group = bpy.data.collections.new('Review • ' + key)
    scene.collection.children.link(group)
    for z in (-24.32, 0, 24.32):
        shell = shared_shell.copy()
        shell.name = 'Game shaft at correct radius'
        shell.location = (0, -7.85, z)
        group.objects.link(shell)
    # A real small rock water shelf. Offline-only transmission and absorption model.
    if key in ('calcite_gallery', 'icefall', 'quartz_fault'):
        wet = bpy.data.materials.get('Wet rock • ' + key)
        rounded_stone(group, 'Review sump basin', (1.4,-.73,-4.65), (1.1,.48,.27), wet, 3)
        water = surface('Review-only water • ' + key, (.31,.45,.43), .075)
        bs = water.node_tree.nodes.get('Principled BSDF')
        bs.inputs['Transmission Weight'].default_value = 1
        bs.inputs['IOR'].default_value = 1.333
        rounded_stone(group, 'Review water surface', (1.4,-.73,-4.45), (.84,.34,.022), water, 3)
    # Low density atmosphere for off-line shots only. No headset volume shader or billboard fog.
    mist = bpy.data.materials.new('Review air • ' + key)
    mist.use_nodes = True
    nodes, links = mist.node_tree.nodes, mist.node_tree.links
    nodes.clear()
    volume = nodes.new('ShaderNodeVolumePrincipled')
    volume.inputs['Density'].default_value = .004 if key not in ('magma_seam','core') else .009
    volume.inputs['Anisotropy'].default_value = .43
    links.new(volume.outputs['Volume'], nodes.new('ShaderNodeOutputMaterial').inputs['Volume'])
    box(group, 'Review participating medium', (0,-5.2,0), (16,14,19), mist, 0)
    area(group, 'Raking key from upstream', (-2.8,-2.9,4.9), (0,0,-1.0), 625, color, 1.15)
    hot = key in ('magma_seam','core')
    area(group, 'Lamp / ground bounce', (2.4,-1.6,-3.3), (0,0,-.7), 265 if hot else 91, color, 1.0)
    area(group, 'Soft explorer fill', (1.1,-6.2,1.1), (0,0,0), 82, (.72,.80,.92), 2.5)
    return [
        camera_at(group, '01 descent', (1.40,-10.3,4.1), (0,-.08,-.42), 24),
        camera_at(group, '02 oblique', (-5.28,-7.85,1.15), (.55,-.38,-.38), 27),
        camera_at(group, '03 upward', (4.50,-7.10,-4.8), (-.45,-.18,.65), 25),
    ]


def select_scene(scene):
    bpy.context.window.scene = scene


def main():
    args = argparse.ArgumentParser()
    args.add_argument('--render', choices=['none', 'pilot', 'all'], default='none')
    args.add_argument('--size', type=int, default=720)
    args.add_argument('--samples', type=int, default=16)
    opt = args.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else [])
    bpy.ops.wm.read_factory_settings(use_empty=True)
    OUT.mkdir(exist_ok=True, parents=True)
    REVIEW.mkdir(exist_ok=True, parents=True)
    OPT.mkdir(exist_ok=True, parents=True)
    base_scene = bpy.context.scene
    base_scene.name = '00 foreground and material library'
    shell = continuous_review_and_game_shell(base_scene.collection)
    materials = {}
    for directory, title, stem in (('metal','Pitted iron','Metal032_1K-JPG'),('wood','Aged timbers','Wood062_1K-JPG')):
        resource = ASSET/f'textures/{directory}/{stem}'
        materials[directory] = surface(title, (.3,.25,.18), .73,
             .78 if directory == 'metal' else 0, maps=(texture(f'{resource}_Color.jpg', directory), resource))
    materials['ice'] = surface('Dense glacial ice', (.24,.42,.49), .27,
        maps=(texture(TEX/'frozen_permafrost_runtime.jpg', 'ice'), ROCK), normal_scale=.37)
    # Cool granular highlight against the textured rock. Moderate dielectric roughness in the asset.
    materials['calc'] = surface('Wet natural calcite', (.43,.36,.26), .29,
        maps=(TEX/'sedimentary_caverns_runtime.jpg', ROCK), normal_scale=.39)
    materials['glow'] = surface('Amber lantern glass', (.67,.26,.054), .32, emission=2.6)
    materials['ember'] = surface('Incandescent rock inside fracture', (.76,.071,.009), .48, emission=2.4)
    renders, stats = [], []
    for index, (key, theme, depth, azimuth, color) in enumerate(PARTS):
        scene = bpy.data.scenes.new(f'{index+1:02d} • {key} • {depth} m')
        select_scene(scene)
        authored = bpy.data.collections.new('MODEL • ' + key)
        scene.collection.children.link(authored)
        albedo = TEX/f'{theme}_runtime.jpg'
        m = materials | {
            'rock': surface(f'{theme} rock • {key}', (.2,.2,.2), .83, maps=(albedo, ROCK)),
            'wet': surface(f'Wet rock • {key}', (.2,.2,.2), .34, maps=(albedo, ROCK), normal_scale=.60),
        }
        design(authored, key, m, 701 + index*17)
        hero = finish_geometry(authored)
        hero.name = 'GroundedGeo_' + key
        hero.data.calc_loop_triangles()
        stats.append({'name': key, 'depth': depth, 'azimuth': azimuth,
                      'triangles': len(hero.data.loop_triangles),
                      'materials': len(hero.data.materials)})
        assert stats[-1]['triangles'] < 9000, stats[-1]
        bpy.ops.export_scene.gltf(filepath=str(OUT/f'{key}.glb'), export_format='GLB', use_selection=True,
            use_active_scene=True, collection=authored.name,
            export_animations=False, export_skins=False, export_image_format='JPEG', export_jpeg_quality=86)
        views = review_collection(scene, key, color, shell)
        scene.camera = views[0]
        scene.render.engine = 'CYCLES'
        scene.cycles.device = 'CPU'
        scene.cycles.samples = opt.samples
        scene.cycles.use_denoising = True
        scene.cycles.max_bounces = 5
        scene.cycles.volume_bounces = 1
        scene.world = bpy.data.worlds.new('No surface sky underground')
        scene.world.use_nodes = True
        scene.world.node_tree.nodes.get('Background').inputs['Strength'].default_value = .014
        scene.render.resolution_x, scene.render.resolution_y = opt.size, round(opt.size * 9 / 16)
        scene.render.resolution_percentage = 100
        scene.view_settings.view_transform = 'AgX'
        scene.view_settings.exposure = -.04
        scene.render.image_settings.file_format = 'PNG'
        if opt.render == 'all' or (opt.render == 'pilot' and key in ('calcite_gallery','mine_hoist','magma_seam')):
            for i, camera in enumerate(views[:2] if opt.render == 'pilot' else views):
                renders.append((scene, camera, REVIEW/f'{depth:03d}-{key}-{i+1}.png'))
    select_scene(bpy.data.scenes[1])
    bpy.ops.file.pack_all()
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str(ART/'geological-expedition.blend'), compress=True)
    (OUT/'manifest.json').write_text(json.dumps(stats, indent=2), encoding='utf-8')
    for scene, camera, destination in renders:
        select_scene(scene)
        scene.camera = camera
        scene.render.filepath = str(destination)
        bpy.ops.render.render(write_still=True)
    print(json.dumps(stats))


if __name__ == '__main__':
    main()
