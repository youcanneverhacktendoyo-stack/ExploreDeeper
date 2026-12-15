import bpy
import json
import math
from pathlib import Path
from mathutils import Vector

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'app/src/main/assets'
OUTPUT = ASSETS / 'models/pickups'
TEXTURES = ROOT / 'artifacts/pickup-textures'


def texture_image(path):
    TEXTURES.mkdir(parents=True, exist_ok=True)
    destination = TEXTURES / (path.stem + '_512.jpg')
    if not destination.exists():
        source = bpy.data.images.load(str(path), check_existing=True).copy()
        source.scale(512, 512)
        source.file_format = 'JPEG'
        source.save(filepath=str(destination), quality=85, save_copy=True)
        bpy.data.images.remove(source)
    return bpy.data.images.load(str(destination), check_existing=True)


def material(name, color, metallic=0, texture=None, emission=0):
    result = bpy.data.materials.new(name)
    result.use_nodes = True
    nodes, links = result.node_tree.nodes, result.node_tree.links
    shader = nodes.get('Principled BSDF')
    shader.inputs['Base Color'].default_value = (*color, 1)
    shader.inputs['Metallic'].default_value = metallic
    shader.inputs['Roughness'].default_value = .38 if metallic else .7
    if emission:
        shader.inputs['Emission Color'].default_value = (*color, 1)
        shader.inputs['Emission Strength'].default_value = emission
    if texture:
        for suffix, socket in [('Color', 'Base Color'), ('Roughness', 'Roughness')]:
            image = nodes.new('ShaderNodeTexImage')
            image.image = texture_image(ASSETS / f'textures/{texture}_{suffix}.jpg')
            if suffix != 'Color':
                image.image.colorspace_settings.name = 'Non-Color'
            links.new(image.outputs['Color'], shader.inputs[socket])
        normal_image = nodes.new('ShaderNodeTexImage')
        normal_image.image = texture_image(ASSETS / f'textures/{texture}_NormalGL.jpg')
        normal_image.image.colorspace_settings.name = 'Non-Color'
        normal = nodes.new('ShaderNodeNormalMap')
        links.new(normal_image.outputs['Color'], normal.inputs['Color'])
        links.new(normal.outputs['Normal'], shader.inputs['Normal'])
    return result


def finish(obj, owner, surface, name):
    for collection in list(obj.users_collection):
        collection.objects.unlink(obj)
    owner.objects.link(obj)
    obj.name = name
    obj.data.materials.append(surface)
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    for polygon in obj.data.polygons:
        polygon.use_smooth = True
    return obj


def box(owner, surface, location, size, name, bevel=.025):
    bpy.ops.mesh.primitive_cube_add(size=1, location=location)
    obj = bpy.context.object
    obj.scale = size
    finish(obj, owner, surface, name)
    if bevel:
        modifier = obj.modifiers.new('SoftManufacturedEdges', 'BEVEL')
        modifier.width, modifier.segments = bevel, 3
        bpy.ops.object.modifier_apply(modifier=modifier.name)
    return obj


def cylinder(owner, surface, location, radius, depth, name, vertices=24):
    bpy.ops.mesh.primitive_cylinder_add(vertices=vertices, radius=radius, depth=depth, location=location)
    return finish(bpy.context.object, owner, surface, name)


def torus(owner, surface, location, radius, tube, name, rotation=(0, 0, 0)):
    bpy.ops.mesh.primitive_torus_add(major_segments=32, minor_segments=8, major_radius=radius,
                                   minor_radius=tube, location=location, rotation=rotation)
    return finish(bpy.context.object, owner, surface, name)


def crystal(owner, surface, location, radius, depth, name):
    bpy.ops.mesh.primitive_cone_add(vertices=6, radius1=radius, radius2=radius * .12,
                                  depth=depth, location=location)
    obj = finish(bpy.context.object, owner, surface, name)
    for polygon in obj.data.polygons:
        polygon.use_smooth = False
    return obj


def main():
    OUTPUT.mkdir(parents=True, exist_ok=True)
    previous = bpy.data.collections.get('ExploreDeeperPickupArt')
    if previous:
        for obj in list(previous.objects):
            bpy.data.objects.remove(obj, do_unlink=True)
        bpy.data.collections.remove(previous)
    owner = bpy.data.collections.new('ExploreDeeperPickupArt')
    bpy.context.scene.collection.children.link(owner)
    metal = material('PickupBrushedSteelPBR', (.4, .44, .48), .8, 'metal/Metal032_1K-JPG')
    brass = material('PickupMachinedBrass', (.56, .32, .09), .82)
    rubber = material('PickupRubber', (.035, .05, .06))
    rope = material('PickupBraidedLeatherPBR', (.4, .23, .12), texture='wood/Wood062_1K-JPG')
    stone = material('PickupStonePBR', (.16, .22, .28), texture='rock/Rock064_1K-JPG')
    glow_colors = {'energy_cell': (.13, .72, .94), 'shield': (.18, .8, .47),
                   'time_slow': (.57, .35, .92), 'air_dash': (.22, .56, .64),
                   'safety_rope': (.87, .72, .38), 'abyss_shard': (.25, .58, .86), 'gold_coin': (.88, .59, .15)}
    report = []
    for index, (kind, color) in enumerate(glow_colors.items()):
        before = set(owner.objects)
        glow = material(kind + '_Lens', color, .2, emission=.9)
        if kind == 'energy_cell':
            cylinder(owner, rubber, (0, 0, 0), .16, .50, 'PowerCellInsulation')
            cylinder(owner, glow, (0, 0, .015), .125, .42, 'PowerCellCore', 12)
            for height in (-.27, .27):
                cylinder(owner, metal, (0, 0, height), .185, .08, 'PowerCellSteelCap')
                torus(owner, brass, (0, 0, height), .16, .018, 'PowerCellBrassSeal')
            for angle_index in range(4):
                angle = angle_index * math.tau / 4
                box(owner, brass, (math.cos(angle) * .14, math.sin(angle) * .14, 0), (.045, .045, .42), 'PowerCellCage', .009)
            for height in (-.12, 0, .12):
                box(owner, glow, (0, -.172, height), (.08, .025, .055), 'PowerCellChargeTick', .005)
        elif kind == 'shield':
            shell = cylinder(owner, brass, (0, 0, 0), .29, .09, 'ShieldHexFrame', 6)
            shell.rotation_euler.x = math.pi / 2
            inset = cylinder(owner, metal, (0, -.055, 0), .245, .07, 'ShieldInsetPlate', 6)
            inset.rotation_euler.x = math.pi / 2
            for height, width in ((-.1, .1), (0, .17), (.1, .1)):
                box(owner, glow, (0, -.105, height), (width, .025, .045), 'ShieldEmblem', .01)
            for corner in range(6):
                angle = corner * math.tau / 6
                rivet = cylinder(owner, metal, (math.cos(angle) * .26, -.07, math.sin(angle) * .26), .016, .026, 'ShieldRivet', 12)
                rivet.rotation_euler.x = math.pi / 2
            torus(owner, rubber, (0, .07, 0), .13, .025, 'ShieldHandGrip', (math.pi / 2, 0, 0))
        elif kind == 'time_slow':
            for height in (-.26, .26):
                cylinder(owner, metal, (0, 0, height), .22, .05, 'ChronometerEndcap')
                torus(owner, brass, (0, 0, height), .2, .02, 'ChronometerRim')
            for corner in range(4):
                angle = corner * math.tau / 4 + math.pi / 4
                cylinder(owner, brass, (math.cos(angle) * .18, math.sin(angle) * .18, 0), .018, .5, 'ChronometerPillar', 12)
            top = crystal(owner, glow, (0, 0, .11), .135, .23, 'TimeSandUpper')
            top.rotation_euler.x = math.pi
            crystal(owner, glow, (0, 0, -.11), .135, .23, 'TimeSandLower')
            torus(owner, brass, (0, 0, 0), .055, .016, 'ChronometerHourglassNeck')
        elif kind == 'air_dash':
            box(owner, rubber, (0, .025, 0), (.28, .11, .36), 'BoosterBackPadding', .035)
            box(owner, metal, (0, -.07, 0), (.24, .12, .29), 'BoosterServiceHousing', .03)
            for side in (-1, 1):
                horizontal = side * .16
                cylinder(owner, rubber, (horizontal, 0, 0), .07, .34, 'BoosterPressurePod')
                for height in (-.12, .12):
                    torus(owner, brass, (horizontal, 0, height), .069, .010, 'BoosterRetainer')
                cylinder(owner, metal, (horizontal, 0, .19), .074, .034, 'BoosterNozzleLip')
                cylinder(owner, rubber, (horizontal, 0, .21), .050, .010, 'BoosterNozzleInset')
            for height in (-.06, -.02, .02, .06):
                box(owner, rubber, (0, -.14, height), (.13, .014, .010), 'BoosterCoolingLouver', .003)
            box(owner, glow, (0, -.142, .115), (.07, .010, .012), 'BoosterReadinessLight', .004)
        elif kind == 'safety_rope':
            spindle = cylinder(owner, metal, (0, 0, 0), .10, .30, 'RescueSpindle')
            for height in (-.18, .18):
                cylinder(owner, brass, (0, 0, height), .23, .045, 'RescueSpoolFlange')
            for wrap in range(7):
                torus(owner, rope, (0, 0, -.135 + wrap * .045), .17, .026, 'BraidedRopeWrap')
            clasp = torus(owner, metal, (.31, 0, -.12), .095, .019, 'Carabiner', (math.pi / 2, 0, 0))
            clasp.scale.z = 1.4
            box(owner, glow, (.39, -.015, -.1), (.025, .035, .11), 'CarabinerLock', .007)
        elif kind == 'gold_coin':
            disc = cylinder(owner, brass, (0, 0, 0), .27, .06, 'GoldCoinDisc', 32)
            disc.rotation_euler.x = math.pi / 2
            torus(owner, brass, (0, -.035, 0), .23, .018, 'GoldCoinRim', (math.pi / 2, 0, 0))
            for height in (-.08, .08):
                box(owner, glow, (0, -.041, height), (.16, .012, .03), 'GoldCoinRune', .005)
            box(owner, glow, (0, -.045, 0), (.032, .016, .22), 'GoldCoinSpine', .005)
            for edge in range(16):
                angle = edge * math.tau / 16
                cylinder(owner, brass, (math.cos(angle) * .264, 0, math.sin(angle) * .264), .007, .03, 'CoinEdgeKnurl', 6)
        else:
            cylinder(owner, stone, (0, 0, -.23), .2, .13, 'RelicStoneBase', 7)
            for shard in range(3):
                angle = shard * math.tau / 3
                length = (.35, .48, .29)[shard]
                center = Vector((math.cos(angle) * .09, math.sin(angle) * .09, -.18))
                vertices = []
                for ring, radius in ((0, .065), (length * .78, .070)):
                    for corner in range(6):
                        direction = corner * math.tau / 6 + angle
                        vertices.append(tuple(center + Vector((math.cos(direction) * radius, math.sin(direction) * radius, ring))))
                vertices.append(tuple(center + Vector((.012 * math.cos(angle), .012 * math.sin(angle), length))))
                faces = [(corner, (corner + 1) % 6, (corner + 1) % 6 + 6, corner + 6) for corner in range(6)]
                faces += [(corner + 6, (corner + 1) % 6 + 6, 12) for corner in range(6)]
                faces.append(tuple(reversed(range(6))))
                mesh = bpy.data.meshes.new('RootedMineralCrystal')
                mesh.from_pydata(vertices, [], faces)
                obj = bpy.data.objects.new('RootedAbyssCrystal', mesh)
                owner.objects.link(obj)
                mesh.materials.append(glow)
            torus(owner, brass, (0, 0, -.16), .145, .012, 'RelicBinding')
        additions = set(owner.objects) - before
        bpy.ops.object.select_all(action='DESELECT')
        for obj in additions:
            obj.select_set(True)
        bpy.context.view_layer.objects.active = next(iter(additions))
        bpy.ops.object.join()
        obj = bpy.context.object
        bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
        bounds = [Vector(corner) for corner in obj.bound_box]
        minimum = Vector(tuple(min(point[axis] for point in bounds) for axis in range(3)))
        maximum = Vector(tuple(max(point[axis] for point in bounds) for axis in range(3)))
        center = (minimum + maximum) / 2
        factor = 1 / max(maximum - minimum)
        for vertex in obj.data.vertices:
            vertex.co = (vertex.co - center) * factor
        obj.name = kind + '_AuthoredPickup'
        destination = OUTPUT / (kind + '.glb')
        bpy.ops.export_scene.gltf(filepath=str(destination), export_format='GLB', use_selection=True,
                                  export_animations=False, export_image_format='JPEG', export_jpeg_quality=85)
        report.append({'kind': kind, 'bytes': destination.stat().st_size, 'vertices': len(obj.data.vertices)})
        obj.location.x = index * 1.6
    (OUTPUT / 'pickup-manifest.json').write_text(json.dumps(report, indent=2))
    bpy.ops.wm.save_as_mainfile(filepath=str(ROOT / 'artifacts/pickup-artwork.blend'), copy=True)
    print(report)


if __name__ == '__main__':
    main()
