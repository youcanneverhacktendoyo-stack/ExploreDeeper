import bpy
import json
import math
import random
import numpy as np
from pathlib import Path
from mathutils import Vector

PROJECT_ROOT = Path(__file__).resolve().parents[1]
ASSETS = PROJECT_ROOT / 'app/src/main/assets'
OUTPUT = ASSETS / 'models/environment'
TEXTURES = PROJECT_ROOT / 'artifacts/environment-textures'
THEMES = [
    ('sedimentary_caverns', (.63, .55, .43), .9),
    ('frozen_permafrost', (.60, .65, .67), .74),
    ('abandoned_mine', (.42, .37, .29), .86),
    ('lava_rift', (.24, .22, .21), .91),
    ('granite_mantle', (.55, .58, .57), .72),
    ('ancient_ruins', (.50, .47, .35), .87),
    ('core_anomaly', (.28, .34, .37), .57),
    ('infinite_abyss', (.19, .23, .28), .82),
]


def image_node(nodes, path, color_space='sRGB'):
    node = nodes.new('ShaderNodeTexImage')
    source = bpy.data.images.load(str(path), check_existing=True)
    optimized = TEXTURES / (Path(path).stem + '_runtime.jpg')
    source.file_format = 'JPEG'
    source.save(filepath=str(optimized), quality=85, save_copy=True)
    node.image = bpy.data.images.load(str(optimized), check_existing=True)
    node.image.colorspace_settings.name = color_space
    return node


def pbr(name, color_path, texture_stem, roughness, metallic=0, emission=None):
    material = bpy.data.materials.new(name)
    material.use_nodes = True
    nodes, links = material.node_tree.nodes, material.node_tree.links
    shader = nodes.get('Principled BSDF')
    shader.inputs['Roughness'].default_value = roughness
    shader.inputs['Metallic'].default_value = metallic
    color = image_node(nodes, color_path)
    links.new(color.outputs['Color'], shader.inputs['Base Color'])
    normal_image = image_node(nodes, str(texture_stem) + '_NormalGL.jpg', 'Non-Color')
    normal = nodes.new('ShaderNodeNormalMap')
    normal.inputs['Strength'].default_value = .85
    links.new(normal_image.outputs['Color'], normal.inputs['Color'])
    links.new(normal.outputs['Normal'], shader.inputs['Normal'])
    rough = image_node(nodes, str(texture_stem) + '_Roughness.jpg', 'Non-Color')
    links.new(rough.outputs['Color'], shader.inputs['Roughness'])
    if emission:
        shader.inputs['Emission Color'].default_value = (*emission, 1)
        shader.inputs['Emission Strength'].default_value = 1.4
    return material


def solid(name, color, roughness=.5, metallic=0, emission=0):
    material = bpy.data.materials.new(name)
    material.use_nodes = True
    shader = material.node_tree.nodes.get('Principled BSDF')
    shader.inputs['Base Color'].default_value = (*color, 1)
    shader.inputs['Roughness'].default_value = roughness
    shader.inputs['Metallic'].default_value = metallic
    shader.inputs['Emission Color'].default_value = (*color, 1)
    shader.inputs['Emission Strength'].default_value = emission
    return material


def move_object(obj, collection, material, name):
    for previous in list(obj.users_collection):
        previous.objects.unlink(obj)
    collection.objects.link(obj)
    obj.name = name
    obj.data.materials.append(material)
    return obj


def beam(collection, name, location, size, material, rotation=(0, 0, 0), bevel=.035):
    bpy.ops.mesh.primitive_cube_add(size=1, location=location)
    obj = move_object(bpy.context.object, collection, material, name)
    obj.scale = size
    obj.rotation_euler = rotation
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    if bevel:
        modifier = obj.modifiers.new('WornEdges', 'BEVEL')
        modifier.width, modifier.segments = bevel, 2
        bpy.ops.object.modifier_apply(modifier=modifier.name)
    return obj


def stone(collection, name, location, scale, material, seed, subdivisions=2):
    bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=subdivisions, radius=1, location=location)
    obj = move_object(bpy.context.object, collection, material, name)
    randomizer = random.Random(seed)
    for vertex in obj.data.vertices:
        radius = .84 + randomizer.random() * .25
        vertex.co *= radius
    obj.scale = scale
    obj.rotation_euler = (seed * .23, seed * .19, seed * .31)
    for polygon in obj.data.polygons:
        polygon.use_smooth = True
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    bpy.ops.object.mode_set(mode='EDIT')
    bpy.ops.uv.smart_project(island_margin=.025)
    bpy.ops.object.mode_set(mode='OBJECT')
    return obj


def tapered(collection, name, location, radius, length, material, seed, ice=False):
    randomizer = random.Random(seed)
    bpy.ops.mesh.primitive_cone_add(vertices=7 if ice else 12, radius1=radius, radius2=.025,
                                  depth=length, location=location)
    obj = move_object(bpy.context.object, collection, material, name)
    obj.rotation_euler = (.12 * randomizer.random(), .32 * randomizer.random(), randomizer.random())
    for vertex in obj.data.vertices:
        vertex.co.x *= .86 + randomizer.random() * .24
        vertex.co.y *= .86 + randomizer.random() * .24
    return obj


def curve(collection, name, points, radius, material):
    data = bpy.data.curves.new(name, 'CURVE')
    data.dimensions, data.bevel_depth, data.bevel_resolution = '3D', radius, 2
    spline = data.splines.new('POLY')
    spline.points.add(len(points) - 1)
    for point, position in zip(spline.points, points):
        point.co = (*position, 1)
    obj = bpy.data.objects.new(name, data)
    collection.objects.link(obj)
    obj.data.materials.append(material)
    bpy.context.view_layer.objects.active = obj
    obj.select_set(True)
    bpy.ops.object.convert(target='MESH')
    obj.select_set(False)
    return obj


def wall(collection, material, seed):
    vertices, faces = [], []
    columns, rows = 32, 36
    for row in range(rows + 1):
        height = row / rows * 8 - 4
        for column in range(columns + 1):
            horizontal = column / columns * 5.8 - 2.9
            relief = .18 * math.sin(horizontal * 1.6 + height * 1.2 + seed)
            relief += .13 * math.sin(height * 4.8 + .65 * math.sin(horizontal * 2.1))
            relief += .07 * math.sin(horizontal * 7.4 + height * 6.3)
            vertices.append((horizontal, .20 + relief, height))
    for row in range(rows):
        for column in range(columns):
            first = row * (columns + 1) + column
            faces.append((first, first + 1, first + columns + 2, first + columns + 1))
    mesh = bpy.data.meshes.new('SculptedStrata')
    mesh.from_pydata(vertices, [], faces)
    mesh.uv_layers.new(name='UVMap')
    for polygon in mesh.polygons:
        polygon.use_smooth = True
        for loop_index in polygon.loop_indices:
            position = mesh.vertices[mesh.loops[loop_index].vertex_index].co
            mesh.uv_layers.active.data[loop_index].uv = (position.x / 2.4, position.z / 2.4)
    obj = bpy.data.objects.new('SculptedStrata', mesh)
    collection.objects.link(obj)
    mesh.materials.append(material)


def theme_texture(name, tint, source):
    pixels = np.asarray(source.pixels[:], dtype=np.float32).reshape(source.size[1], source.size[0], 4)
    height, width = pixels.shape[:2]
    vertical, horizontal = np.mgrid[0:height, 0:width] / width
    luminance = pixels[:, :, :3].mean(axis=2)
    bands = .90 + .10 * np.sin(vertical * math.tau * 9 + np.sin(horizontal * math.tau * 2) * .55)
    detail = np.clip(.48 + luminance * .90, 0, 1.2)
    color = np.asarray(tint)[None, None, :] * detail[:, :, None] * bands[:, :, None]
    if name in ('granite_mantle', 'infinite_abyss'):
        veins = np.abs(np.sin(horizontal * math.tau * 3 + vertical * math.tau * 2
                              + np.sin(vertical * math.tau * 5) * .65))
        strength = np.clip((.08 - veins) / .08, 0, 1) * .22
        color += strength[:, :, None] * np.array([.65, .80, .85])
    if name == 'lava_rift':
        seams = np.abs(np.sin(horizontal * math.tau * 4 + np.sin(vertical * math.tau * 3)))
        cracks = np.clip((.025 - seams) / .025, 0, 1)
        color += cracks[:, :, None] * np.array([.33, .045, .005])
    pixels[:, :, :3] = np.clip(color, 0, 1)
    image = bpy.data.images.new('Geology_' + name, width=width, height=height)
    image.pixels.foreach_set(pixels.ravel())
    image.filepath_raw, image.file_format = str(TEXTURES / f'{name}.png'), 'PNG'
    image.save()
    return Path(image.filepath_raw)


def decorate(collection, name, rock, materials, seed):
    randomizer = random.Random(seed)
    for index in range(5):
        height = -3.2 + index * 1.5
        outcrop = stone(collection, 'EmbeddedOutcrop', (-2.0 + index % 2 * 4.0, .12, height),
                        (.95, .28, .35 + randomizer.random() * .35), rock, seed + index)
        outcrop.rotation_euler = (.05 * (index - 2), 0, .08 * (index - 2))
    if name == 'sedimentary_caverns':
        for index in range(7):
            length = 1.2 + randomizer.random()
            horizontal = -2.3 + index * .75
            fang = tapered(collection, 'CalciteStalactite', (-2.3 + index * .75, -.3, 2.4),
                           .12 + randomizer.random() * .11, length, rock, index)
            fang.rotation_euler.y += math.pi
            root_stone = stone(collection, 'StalactiteRootOverhang', (horizontal, .08, 2.4 + length * .5),
                               (.34, .50, .20), rock, seed + index + 20, 1)
            root_stone.rotation_euler = (0, 0, 0)
        for index in range(4):
            widths = (2.15, 1.55, 2.5, 1.85)
            offsets = (-.40, .60, .10, -.65)
            shelf = stone(collection, 'WeatheredShelf', (offsets[index], -.15, index * 1.8 - 2.7),
                          (widths[index], .42, .24), rock, index + 31)
            shelf.rotation_euler = (.04, .02, .025)
    elif name == 'frozen_permafrost':
        for index, height in enumerate((-2.7, -.3, 2.1)):
            width = (2.1, 2.55, 1.9)[index]
            offset = (-.45, .15, .55)[index]
            shelf = stone(collection, 'FrozenRockShelf', (offset, -.28, height), (width, .66, .27), rock, seed + index)
            shelf.rotation_euler = (0, 0, 0)
            snow = stone(collection, 'SettledSnowCap', (offset, -.30, height + .20), (width * .97, .64, .09), materials['snow'], seed + index + 8)
            snow.rotation_euler = (0, 0, 0)
            for tip in range(4):
                horizontal = offset + (-.78 + tip * .52) * width + randomizer.uniform(-.09, .09)
                length = randomizer.uniform(.45, .9)
                fang = tapered(collection, 'ShelfAttachedIcicle', (horizontal, -.69, height - length / 2 + .02),
                               .12, length, materials['ice'], index * 4 + tip, True)
                fang.rotation_euler = (0, math.pi, 0)
    elif name == 'abandoned_mine':
        for horizontal in (-1.8, 1.8):
            beam(collection, 'SplinteredTimber', (horizontal, -.34, 0), (.28, .3, 6.8), materials['wood'])
            for height in (-2.6, 0, 2.6):
                beam(collection, 'IronCollar', (horizontal, -.53, height), (.36, .065, .23), materials['metal'])
                for offset in (-.09, .09):
                    stone(collection, 'Rivet', (horizontal + offset, -.59, height), (.045, .03, .045), materials['metal'], seed + 40, 1)
        for height in (-2.8, 2.8):
            beam(collection, 'Header', (0, -.34, height), (4.2, .3, .27), materials['wood'], (0, .025, 0))
        curve(collection, 'SaggingCable', [(-2.1, -.57, 2), (-.7, -.66, 1.7), (.7, -.66, 1.7), (2.1, -.57, 2)], .025, materials['metal'])
        beam(collection, 'LanternFrame', (1.3, -.65, 1.45), (.25, .18, .40), materials['metal'])
        beam(collection, 'LanternGlass', (1.3, -.755, 1.45), (.15, .025, .22), materials['warm'], bevel=.012)
    elif name == 'lava_rift':
        for index in range(7):
            horizontal = -2.4 + index * .8
            column = beam(collection, 'FracturedBasaltColumn', (horizontal, .10, randomizer.uniform(-.65, .65)),
                          (randomizer.uniform(.40, .65), .68, randomizer.uniform(3.2, 5.8)), rock, bevel=.09)
            column.rotation_euler = (.025 * (index % 3 - 1), .04 * (index % 4 - 1.5), 0)
        for index in range(4):
            horizontal = -.9 + index * .7
            curve(collection, 'MagmaFissure', [(horizontal, -.54, -3.4), (horizontal + .12, -.56, -1.4),
                  (horizontal - .14, -.58, .1), (horizontal + .10, -.53, 1.7)], .021, materials['magma'])
    elif name == 'granite_mantle':
        for index in range(7):
            stone(collection, 'GraniteMass', (randomizer.uniform(-2.3, 2.3), -.02, randomizer.uniform(-2.7, 2.7)),
                  (1.2, .48, .9), rock, seed + index + 40)
        for index in range(12):
            tapered(collection, 'EmbeddedQuartzVein', (randomizer.uniform(-2.4, 2.4), .03, randomizer.uniform(-3, 3)),
                    .09, .45, materials['quartz'], index, True)
    elif name == 'ancient_ruins':
        for horizontal in (-1.25, 1.25):
            for index in range(5):
                beam(collection, 'ErodedAshlar', (horizontal, -.28, -2.4 + index * .65), (.65, .64, .59), rock,
                     (0, (randomizer.random() - .5) * .06, 0), .07)
        for index in range(9):
            angle = index / 8 * math.pi
            beam(collection, 'ArchVoussoir', (math.cos(angle) * 1.25, -.3, .65 + math.sin(angle) * 1.25),
                 (.46, .64, .54), rock, (0, math.pi / 2 - angle, 0), .065)
        for index in range(4):
            beam(collection, 'InsetGlyph', (-.5 + index * .33, -.35, -.75 + index % 2 * .25),
                 (.06, .025, .22), materials['rune'], (0, .35, 0), .009)
    elif name == 'core_anomaly':
        for ring_index, radius in enumerate((1.35, 2.2)):
            points = [(math.cos(angle / 36 * math.tau) * radius, -.45,
                       math.sin(angle / 36 * math.tau) * radius) for angle in range(33)]
            curve(collection, 'FracturedReactorRing', points, .10, materials['metal'])
            for index in range(5):
                angle = index / 5 * math.tau
                beam(collection, 'ReactorClamp', (math.cos(angle) * radius, -.55, math.sin(angle) * radius),
                     (.25, .12, .38), materials['metal'], (0, -angle, 0))
        stone(collection, 'SuspendedCoreLens', (0, -.48, 0), (.3, .2, .55), materials['rune'], seed + 100)
    else:
        for index in range(6):
            height = -3.2 + index * 1.25
            rib = stone(collection, 'AbyssRib', ((index % 3 - 1) * .45, -.1, height),
                        (2.05 + index % 3 * .25, .65, .3), rock, index + 60)
            rib.rotation_euler = (.04, .02, .025)
        for index in range(3):
            curve(collection, 'AnomalyHairline', [(-2, -.45, index - 1.8), (-.7, -.62, index - 1.6),
                  (.3, -.68, index - 1.8), (1.2, -.5, index - 1.3)], .012, materials['violet'])


def continuous_shell(root, source, rock_stem):
    collection = bpy.data.collections.new('ContinuousCavernShell')
    root.children.link(collection)
    segments, rows, height = 64, 44, 24.32
    radius_horizontal, radius_depth = 7.15, 7.85
    vertices, normals, faces = [], [], []
    for row in range(rows + 1):
        vertical = (row / rows - .5) * height
        phase = row / rows * math.tau
        for segment in range(segments):
            angle = segment / segments * math.tau
            relief = .15 * math.sin(angle * 5 + phase * 3) + .09 * math.sin(angle * 11 - phase * 5)
            relief += .045 * math.sin(angle * 23 + phase * 9)
            derivative_angle = .75 * math.cos(angle * 5 + phase * 3) + .99 * math.cos(angle * 11 - phase * 5)
            derivative_angle += 1.035 * math.cos(angle * 23 + phase * 9)
            derivative_height = (.45 * math.cos(angle * 5 + phase * 3) - .45 * math.cos(angle * 11 - phase * 5)
                                 + .405 * math.cos(angle * 23 + phase * 9)) * math.tau / height
            vertices.append(((radius_horizontal + relief) * math.cos(angle),
                             (radius_depth + relief) * math.sin(angle), vertical))
            tangent = Vector((derivative_angle * math.cos(angle) - (radius_horizontal + relief) * math.sin(angle),
                              derivative_angle * math.sin(angle) + (radius_depth + relief) * math.cos(angle), 0))
            axial = Vector((derivative_height * math.cos(angle), derivative_height * math.sin(angle), 1))
            normals.append(tuple(axial.cross(tangent).normalized()))
    for row in range(rows):
        for segment in range(segments):
            following = (segment + 1) % segments
            faces.append((row * segments + segment, (row + 1) * segments + segment,
                          (row + 1) * segments + following, row * segments + following))
    mesh = bpy.data.meshes.new('ContinuousInwardRockSurface')
    mesh.from_pydata(vertices, [], faces)
    uv = mesh.uv_layers.new(name='ContinuousRockUV')
    for polygon in mesh.polygons:
        polygon.use_smooth = True
        segment, row = polygon.index % segments, polygon.index // segments
        coordinates = [(segment / segments * 16, row / rows * 10), (segment / segments * 16, (row + 1) / rows * 10),
                       ((segment + 1) / segments * 16, (row + 1) / rows * 10), ((segment + 1) / segments * 16, row / rows * 10)]
        for loop_index, coordinate in zip(polygon.loop_indices, coordinates):
            uv.data[loop_index].uv = coordinate
    mesh.normals_split_custom_set_from_vertices(normals)
    rock = pbr('ContinuousCavern_StonePBR', theme_texture('continuous_cavern', (.48, .48, .43), source), rock_stem, .9)
    mesh.materials.append(rock)
    shell = bpy.data.objects.new('ContinuousCavernShell', mesh)
    collection.objects.link(shell)
    bpy.ops.object.select_all(action='DESELECT')
    shell.select_set(True)
    bpy.context.view_layer.objects.active = shell
    output = ASSETS / 'models/environment_shell/continuous_cavern.glb'
    output.parent.mkdir(parents=True, exist_ok=True)
    bpy.ops.export_scene.gltf(filepath=str(output), export_format='GLB', use_selection=True,
                              export_animations=False, export_image_format='JPEG', export_jpeg_quality=85)
    assert max((Vector(vertices[segment][:2]) - Vector(vertices[rows * segments + segment][:2])).length
               for segment in range(segments)) < .000001
    shell.hide_set(True)
    shell.hide_render = True
    print({'continuousShellBytes': output.stat().st_size, 'triangles': len(faces) * 2,
           'axialPeriodMeters': height, 'sharedCircumference': True, 'matchingAxialNormals': True})


def main():
    OUTPUT.mkdir(parents=True, exist_ok=True)
    TEXTURES.mkdir(parents=True, exist_ok=True)
    existing = bpy.data.collections.get('ExploreDeeperEnvironmentAssets')
    if existing:
        for obj in list(existing.all_objects):
            bpy.data.objects.remove(obj, do_unlink=True)
        bpy.data.collections.remove(existing)
    root = bpy.data.collections.new('ExploreDeeperEnvironmentAssets')
    bpy.context.scene.collection.children.link(root)
    rock_stem = ASSETS / 'textures/rock/Rock064_1K-JPG'
    source = bpy.data.images.load(str(rock_stem) + '_Color.jpg', check_existing=True)
    continuous_shell(root, source, rock_stem)
    materials = {
        'wood': pbr('AgedTimber', ASSETS / 'textures/wood/Wood062_1K-JPG_Color.jpg', ASSETS / 'textures/wood/Wood062_1K-JPG', .84),
        'metal': pbr('OxidizedIron', ASSETS / 'textures/metal/Metal032_1K-JPG_Color.jpg', ASSETS / 'textures/metal/Metal032_1K-JPG', .67, .7),
        'ice': solid('OpaqueGlacialCrystal', (.57, .69, .73), .32, .02),
        'snow': solid('SettledSnow', (.80, .83, .82), .92),
        'quartz': solid('MineralQuartz', (.68, .72, .69), .42, .05),
        'warm': solid('LanternAmber', (.9, .38, .08), .5, 0, 1.2),
        'magma': solid('RecessedMagma', (.9, .13, .014), .65, 0, 1.6),
        'rune': solid('InsetCyan', (.08, .42, .48), .38, .22, .7),
        'violet': solid('AnomalyViolet', (.23, .14, .40), .5, 0, .7),
    }
    report = []
    for index, (name, tint, roughness) in enumerate(THEMES):
        collection = bpy.data.collections.new(name)
        root.children.link(collection)
        rock = pbr(name + '_StonePBR', theme_texture(name, tint, source), rock_stem, roughness)
        decorate(collection, name, rock, materials, 100 + index * 10)
        bpy.ops.object.select_all(action='DESELECT')
        objects = list(collection.objects)
        for obj in objects:
            obj.select_set(True)
        bpy.context.view_layer.objects.active = objects[0]
        bpy.ops.object.join()
        joined = bpy.context.object
        joined.name = name + '_DetailModule'
        bpy.context.scene.cursor.location = (0, 0, 0)
        bpy.ops.object.origin_set(type='ORIGIN_CURSOR')
        for vertex in joined.data.vertices:
            horizontal = vertex.co.x
            vertex.co.x = math.sin(horizontal / 7.5) * 7.5
            vertex.co.y -= 7.5 * (1 - math.cos(horizontal / 7.5))
        output = OUTPUT / f'{name}.glb'
        bpy.ops.export_scene.gltf(filepath=str(output), export_format='GLB', use_selection=True,
                                  export_animations=False, export_skins=False,
                                  export_image_format='JPEG', export_jpeg_quality=85)
        bounds = [joined.matrix_world @ Vector(corner) for corner in joined.bound_box]
        report.append({'theme': name, 'bytes': output.stat().st_size,
                       'vertices': len(joined.data.vertices), 'polygons': len(joined.data.polygons),
                       'blenderBounds': [[min(point[axis] for point in bounds) for axis in range(3)],
                                         [max(point[axis] for point in bounds) for axis in range(3)]]})
        joined.location.x = index * 7
    (OUTPUT / 'environment-manifest.json').write_text(json.dumps(report, indent=2))
    bpy.ops.wm.save_as_mainfile(filepath=str(PROJECT_ROOT / 'artifacts/environment-artwork.blend'), copy=True)
    print(json.dumps(report, indent=2))


if __name__ == '__main__':
    main()
