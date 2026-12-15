import bpy
import json
from pathlib import Path
from mathutils import Vector


ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / '.scratch/runtime/exported-avatar-review'


def main():
    OUTPUT.mkdir(parents=True, exist_ok=True)
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.gltf(filepath=str(ROOT / 'app/src/main/assets/models/player/third_person_explorer_skinned.glb'))
    rig = next(obj for obj in bpy.context.scene.objects if obj.type == 'ARMATURE')
    mesh = next(obj for obj in bpy.context.scene.objects if obj.type == 'MESH')
    actions = [(track.strips[0].action.name, track.strips[0].action) for track in rig.animation_data.nla_tracks]
    for track in rig.animation_data.nla_tracks:
        track.mute = True
    scene = bpy.context.scene
    camera_data = bpy.data.cameras.new('ExportedAvatarReview')
    camera = bpy.data.objects.new('ExportedAvatarReview', camera_data)
    scene.collection.objects.link(camera)
    scene.camera = camera
    camera_data.type = 'ORTHO'
    camera_data.ortho_scale = 1.6
    scene.render.engine = 'BLENDER_WORKBENCH'
    scene.display.shading.light = 'STUDIO'
    scene.display.shading.color_type = 'TEXTURE'
    scene.display.shading.background_type = 'WORLD'
    scene.world = bpy.data.worlds.new('ReviewWorld')
    scene.world.color = (.035, .045, .055)
    scene.render.resolution_x, scene.render.resolution_y = 480, 640
    scene.render.resolution_percentage = 100
    records = []
    for name, action in actions:
        rig.animation_data.action = action
        scene.frame_set(round(action.frame_range[1] - 1))
        bpy.context.view_layer.update()
        evaluated = mesh.evaluated_get(bpy.context.evaluated_depsgraph_get())
        bounds = [evaluated.matrix_world @ Vector(corner) for corner in evaluated.bound_box]
        minimum = Vector([min(point[axis] for point in bounds) for axis in range(3)])
        maximum = Vector([max(point[axis] for point in bounds) for axis in range(3)])
        center = (minimum + maximum) / 2
        for heading, offset in [('back', (0, 3, .5)), ('side', (3, 0, .5))]:
            camera.location = center + Vector(offset)
            camera.rotation_euler = (center - camera.location).to_track_quat('-Z', 'Y').to_euler()
            path = OUTPUT / f'{name}-{heading}.png'
            scene.render.filepath = str(path)
            bpy.ops.render.render(write_still=True)
            records.append({'clip': name, 'view': heading, 'image': str(path),
                            'bounds': [list(minimum), list(maximum)]})
    (OUTPUT / 'evidence.json').write_text(json.dumps(records, indent=2))
    print(f'Exported GLB reviewed in {len(records)} poses/views')


if __name__ == '__main__':
    main()
