import bpy
import bmesh
import json
import math
from pathlib import Path
from mathutils import Vector

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'app/src/main/assets'


def main():
    previous = bpy.data.collections.get('ExploreDeeperVerticalEntrance')
    if previous:
        for obj in list(previous.objects):
            bpy.data.objects.remove(obj, do_unlink=True)
        bpy.data.collections.remove(previous)
    collection = bpy.data.collections.new('ExploreDeeperVerticalEntrance')
    bpy.context.scene.collection.children.link(collection)
    before = set(bpy.data.objects)
    bpy.ops.import_scene.gltf(filepath=str(ASSETS / 'models/entrance/ruin_abyss_entrance.glb'))
    imported = set(bpy.data.objects) - before
    model = next(obj for obj in imported if obj.type == 'MESH')
    for owner in list(model.users_collection):
        owner.objects.unlink(model)
    collection.objects.link(model)
    model.name = 'VerticalRuinWell'
    model.rotation_euler = (-math.pi / 2, 0, 0)
    bpy.ops.object.select_all(action='DESELECT')
    model.select_set(True)
    bpy.context.view_layer.objects.active = model
    bpy.ops.object.transform_apply(location=False, rotation=True, scale=True)
    lip = max(vertex.co.z for vertex in model.data.vertices)
    for vertex in model.data.vertices:
        vertex.co.z -= lip
    mesh = bmesh.new()
    mesh.from_mesh(model.data)
    cutoff = min(vertex.co.z for vertex in mesh.verts) + .05
    bottom_faces = [face for face in mesh.faces if all(vertex.co.z < cutoff for vertex in face.verts)]
    bmesh.ops.delete(mesh, geom=bottom_faces, context='FACES')
    mesh.to_mesh(model.data)
    mesh.free()
    output = ASSETS / 'models/entrance/vertical_ruin_well.glb'
    bpy.ops.export_scene.gltf(filepath=str(output), export_format='GLB', use_selection=True,
                              export_animations=False, export_image_format='JPEG', export_jpeg_quality=85)
    texture = bpy.data.materials.new('FracturedStoneCoverPBR')
    texture.use_nodes = True
    nodes, links = texture.node_tree.nodes, texture.node_tree.links
    shader = nodes.get('Principled BSDF')
    for suffix, socket in [('_Color', 'Base Color'), ('_Roughness', 'Roughness')]:
        image = nodes.new('ShaderNodeTexImage')
        image.image = bpy.data.images.load(str(ASSETS / 'textures/rock/Rock064_1K-JPG') + suffix + '.jpg', check_existing=True)
        if suffix == '_Roughness':
            image.image.colorspace_settings.name = 'Non-Color'
        links.new(image.outputs['Color'], shader.inputs[socket])
    shader.inputs['Roughness'].default_value = .9
    fragments = []
    for index in range(8):
        angle_start, angle_end = index * math.tau / 8, (index + 1) * math.tau / 8
        outline = [(0, 0)] + [(math.cos(angle_start + (angle_end - angle_start) * step / 5) * 1.16,
                               math.sin(angle_start + (angle_end - angle_start) * step / 5) * 1.16) for step in range(6)]
        vertices = [(horizontal, depth, height) for height in (-.09, .015) for horizontal, depth in outline]
        count = len(outline)
        faces = [tuple(reversed(range(count))), tuple(range(count, count * 2))]
        faces += [(offset, (offset + 1) % count, (offset + 1) % count + count, offset + count) for offset in range(count)]
        data = bpy.data.meshes.new('CoverSector')
        data.from_pydata(vertices, [], faces)
        fragment = bpy.data.objects.new(f'CoverFragment_{index}', data)
        collection.objects.link(fragment)
        data.materials.append(texture)
        data.uv_layers.new()
        for polygon in data.polygons:
            for loop_index in polygon.loop_indices:
                position = data.vertices[data.loops[loop_index].vertex_index].co
                data.uv_layers.active.data[loop_index].uv = (position.x / 2.4 + .5, position.y / 2.4 + .5)
        fragments.append(fragment)
    bpy.ops.object.select_all(action='DESELECT')
    for fragment in fragments:
        fragment.select_set(True)
    bpy.context.view_layer.objects.active = fragments[0]
    cover_output = ASSETS / 'models/entrance/fractured_well_cover.glb'
    bpy.ops.export_scene.gltf(filepath=str(cover_output), export_format='GLB', use_selection=True,
                              export_animations=False, export_image_format='JPEG', export_jpeg_quality=85)
    for fragment in fragments:
        fragment.hide_set(True)
    bounds = [[min(vertex.co[axis] for vertex in model.data.vertices) for axis in range(3)],
              [max(vertex.co[axis] for vertex in model.data.vertices) for axis in range(3)]]
    manifest = {'well': str(output), 'blenderBounds': bounds, 'coverFragments': 8,
                'openingDirection': 'Blender +Z / glTF +Y', 'lipHeight': 0,
                'removedBottomFaces': len(bottom_faces)}
    (ASSETS / 'models/entrance/vertical-well-manifest.json').write_text(json.dumps(manifest, indent=2))
    bpy.ops.wm.save_as_mainfile(filepath=str(ROOT / 'artifacts/vertical-well.blend'), copy=True)
    print(json.dumps(manifest, indent=2))


if __name__ == '__main__':
    main()
