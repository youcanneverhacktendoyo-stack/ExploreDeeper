import bpy
import importlib.util
import json
import math
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def main():
    spec = importlib.util.spec_from_file_location('pickup_art', ROOT / 'tools/build_pickups_blender.py')
    art = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(art)
    previous = bpy.data.collections.get('ExploreDeeperRocketEquipment')
    if previous:
        for obj in list(previous.objects):
            bpy.data.objects.remove(obj, do_unlink=True)
        bpy.data.collections.remove(previous)
    owner = bpy.data.collections.new('ExploreDeeperRocketEquipment')
    bpy.context.scene.collection.children.link(owner)
    graphite = art.material('ThrusterGraphiteCeramic', (.055, .068, .074), .48)
    steel = art.material('ThrusterWeatheredSteelPBR', (.32, .36, .38), .72, 'metal/Metal032_1K-JPG')
    bronze = art.material('ThrusterBronzeHardware', (.27, .19, .095), .75)
    rubber = art.material('ThrusterBackPadding', (.023, .027, .032))
    lens = art.material('ThrusterStatusLens', (.22, .56, .64), .15, emission=.5)
    art.box(owner, rubber, (0, .095, .68), (.24, .055, .30), 'ContouredBackPad', .022)
    art.box(owner, graphite, (0, .145, .69), (.21, .105, .26), 'CompactBackHousing', .035)
    art.box(owner, steel, (0, .205, .69), (.13, .024, .17), 'RecessedServicePlate', .016)
    for side in (-1, 1):
        horizontal = side * .115
        pod = art.cylinder(owner, graphite, (horizontal, .17, .70), .048, .25, 'ThrusterPressurePod')
        modifier = pod.modifiers.new('PodEdgeRadius', 'BEVEL')
        modifier.width, modifier.segments = .008, 3
        bpy.context.view_layer.objects.active = pod
        bpy.ops.object.modifier_apply(modifier=modifier.name)
        for height in (.60, .77):
            art.torus(owner, bronze, (horizontal, .17, height), .046, .006, 'PodRetainingCollar')
        art.cylinder(owner, steel, (horizontal, .17, .837), .053, .028, 'UpwardDiveNozzle')
        art.cylinder(owner, rubber, (horizontal, .17, .853), .039, .006, 'NozzleRecess')
        art.torus(owner, bronze, (horizontal, .17, .854), .043, .004, 'NozzleLip')
        for height in (.63, .73):
            art.box(owner, bronze, (side * .084, .22, height), (.016, .014, .014), 'HousingFastener', .003)
    for height in (.65, .675, .70, .725):
        art.box(owner, rubber, (0, .222, height), (.080, .010, .006), 'RecessedCoolingLouver', .002)
    art.box(owner, lens, (0, .225, .755), (.036, .008, .009), 'SmallReadinessLight', .003)
    bpy.ops.object.select_all(action='DESELECT')
    for obj in owner.objects:
        obj.select_set(True)
        for polygon in obj.data.polygons:
            if len(polygon.vertices) > 4:
                polygon.use_smooth = False
    output = ROOT / 'app/src/main/assets/models/player/rocket_equipment.glb'
    bpy.ops.export_scene.gltf(filepath=str(output), export_format='GLB', use_selection=True,
                              export_animations=False, export_image_format='JPEG', export_jpeg_quality=85)
    bpy.ops.wm.save_as_mainfile(filepath=str(ROOT / 'artifacts/rocket-equipment.blend'), copy=True)
    print(json.dumps({'asset': str(output), 'bytes': output.stat().st_size,
                      'mount': 'same foot-origin as the explorer; back is Blender +Y / glTF -Z',
                      'nozzles': [[-.115, .854, -.17], [.115, .854, -.17]]}))


if __name__ == '__main__':
    main()
