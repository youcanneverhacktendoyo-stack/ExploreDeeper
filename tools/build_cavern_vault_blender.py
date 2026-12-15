import bpy
import math
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'app/src/main/assets/models/environment_shell'


def main():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.gltf(filepath=str(ASSETS / 'continuous_cavern.glb'))
    material = next(obj.data.materials[0] for obj in bpy.context.scene.objects if obj.type == 'MESH')
    for obj in list(bpy.context.scene.objects):
        bpy.data.objects.remove(obj, do_unlink=True)
    segments, rings = 64, 18
    vertices, faces = [(0, 0, 9.2)], []
    for ring in range(1, rings + 1):
        fraction = ring / rings
        for segment in range(segments):
            angle = segment / segments * math.tau
            relief = fraction * (.13 * math.sin(angle * 5 + fraction * 3) + .07 * math.sin(angle * 11))
            height = 4.8 + 4.4 * math.sqrt(max(0, 1 - fraction * fraction))
            height += .13 * math.sin(angle * 7 + fraction * 9) * fraction
            vertices.append(((8.25 * fraction + relief) * math.cos(angle),
                             (8.95 * fraction + relief) * math.sin(angle), height))
    for segment in range(segments):
        faces.append((0, 1 + (segment + 1) % segments, 1 + segment))
    for ring in range(rings - 1):
        for segment in range(segments):
            following = (segment + 1) % segments
            inner = 1 + ring * segments
            outer = inner + segments
            faces.append((inner + segment, inner + following, outer + following, outer + segment))
    mesh = bpy.data.meshes.new('InwardContinuousVault')
    mesh.from_pydata(vertices, [], faces)
    mesh.materials.append(material)
    uv = mesh.uv_layers.new(name='VaultRockUV')
    for polygon in mesh.polygons:
        polygon.use_smooth = True
        for loop_index in polygon.loop_indices:
            point = mesh.vertices[mesh.loops[loop_index].vertex_index].co
            uv.data[loop_index].uv = (point.x / 2.6, point.y / 2.6)
    vault = bpy.data.objects.new('CavernVault', mesh)
    bpy.context.scene.collection.objects.link(vault)
    vault.select_set(True)
    bpy.context.view_layer.objects.active = vault
    destination = ASSETS / 'cavern_vault.glb'
    bpy.ops.export_scene.gltf(filepath=str(destination), export_format='GLB', use_selection=True,
                              export_animations=False, export_image_format='JPEG', export_jpeg_quality=85)
    print({'vaultBytes': destination.stat().st_size, 'faces': len(faces), 'surface': 'continuous inward PBR dome'})


if __name__ == '__main__':
    main()
