import bpy
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'app/src/main/assets/models'


def main():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.gltf(filepath=str(ASSETS / 'player/rocket_equipment.glb'))
    steel = bpy.data.materials['ThrusterWeatheredSteelPBR']
    bronze = bpy.data.materials['ThrusterBronzeHardware']
    graphite = bpy.data.materials['ThrusterGraphiteCeramic']
    for obj in list(bpy.context.scene.objects):
        bpy.data.objects.remove(obj, do_unlink=True)

    def finish(obj, name, material):
        obj.name = name
        obj.data.materials.append(material)
        return obj

    bpy.ops.mesh.primitive_cube_add(size=1, location=(0, 0, -.73))
    bed = finish(bpy.context.object, 'RecessedSteelSpikeCassette', steel)
    bed.scale = (.94, .84, .14)
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    bevel = bed.modifiers.new('MachinedBedEdges', 'BEVEL')
    bevel.width, bevel.segments = .025, 2
    bpy.ops.object.modifier_apply(modifier=bevel.name)
    for index, horizontal in enumerate((-.29, 0, .29)):
        bpy.ops.mesh.primitive_cylinder_add(vertices=16, radius=.11, depth=.075, location=(horizontal, 0, -.625))
        finish(bpy.context.object, f'GuideBushing_{index}', bronze)
        bpy.ops.mesh.primitive_cone_add(vertices=8, radius1=.077, radius2=.008, depth=1.0,
                                        location=(horizontal, 0, -.0875))
        finish(bpy.context.object, f'HardenedNarrowSpike_{index}', steel)
        for offset in (-.29, .29):
            bpy.ops.mesh.primitive_cylinder_add(vertices=8, radius=.024, depth=.025,
                                                location=(horizontal, offset, -.649))
            finish(bpy.context.object, f'CassetteFastener_{index}_{offset}', graphite)
    bpy.ops.object.select_all(action='SELECT')
    bpy.context.view_layer.objects.active = bed
    bpy.ops.object.join()
    bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
    destination = ASSETS / 'hazards/spike_trap.glb'
    destination.parent.mkdir(parents=True, exist_ok=True)
    bpy.ops.export_scene.gltf(filepath=str(destination), export_format='GLB', use_selection=True,
                              export_animations=False, export_image_format='JPEG', export_jpeg_quality=85)
    print({'spikeTrapBytes': destination.stat().st_size, 'design': 'three narrow steel spikes on a grounded recessed cassette'})


if __name__ == '__main__':
    main()
