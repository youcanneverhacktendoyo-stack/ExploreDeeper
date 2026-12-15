import bpy
import json
import math
import numpy as np
from pathlib import Path
from mathutils import Vector

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / '.scratch/runtime/animation-oct30'


def main():
    OUTPUT.mkdir(parents=True, exist_ok=True)
    rig = bpy.data.objects['ExplorerSkeleton']
    mesh = bpy.data.objects['ExplorerSkinnedMesh']
    for obj in bpy.context.scene.objects:
        obj.hide_render = obj not in (rig, mesh)
    camera_data = bpy.data.cameras.new('AnimationReviewCamera')
    camera = bpy.data.objects.new('AnimationReviewCamera', camera_data)
    bpy.context.scene.collection.objects.link(camera)
    camera.location = (1.6, -3.3, 1.45)
    camera.rotation_euler = (Vector((0, 0, .57)) - camera.location).to_track_quat('-Z', 'Y').to_euler()
    camera_data.type = 'ORTHO'
    camera_data.ortho_scale = 1.7
    scene = bpy.context.scene
    scene.camera = camera
    scene.render.engine = 'BLENDER_WORKBENCH'
    scene.display.shading.light = 'STUDIO'
    scene.display.shading.color_type = 'TEXTURE'
    scene.display.shading.show_shadows = True
    scene.display.shading.background_type = 'WORLD'
    scene.world.color = (.035, .045, .055)
    scene.render.resolution_x, scene.render.resolution_y = 420, 480
    scene.render.resolution_percentage = 100
    scene.render.image_settings.file_format = 'PNG'
    report = {'mode': 'offline Blender animation inspection, not runtime gameplay', 'clips': {}}
    for track in rig.animation_data.nla_tracks:
        action = track.strips[0].action
        rig.animation_data.action = action
        duration = int(action.frame_range[1] - 1)
        samples = []
        for phase in (.15, .5, .85):
            frame = 1 + round(duration * phase)
            scene.frame_set(frame)
            bpy.context.view_layer.update()
            evaluated = mesh.evaluated_get(bpy.context.evaluated_depsgraph_get())
            bounds = [evaluated.matrix_world @ Vector(corner) for corner in evaluated.bound_box]
            dimensions = [max(point[axis] for point in bounds) - min(point[axis] for point in bounds) for axis in range(3)]
            assert max(dimensions) < 1.6, f'Exploding geometry in {action.name} at {frame}: {dimensions}'
            destination = OUTPUT / f'{action.name.lower()}-{frame:03d}.png'
            scene.render.filepath = str(destination)
            bpy.ops.render.render(write_still=True)
            samples.append({'frame': frame, 'image': str(destination), 'dimensions': dimensions,
                            'hands': {side: list(rig.pose.bones[side + 'Hand'].head) for side in ('Left', 'Right')}})
        report['clips'][action.name] = samples
    (OUTPUT / 'review-evidence.json').write_text(json.dumps(report, indent=2))
    canvas = np.zeros((len(report['clips']) * 480, 1260, 4), dtype=np.float32)
    canvas[:, :, 3] = 1
    for row, samples in enumerate(report['clips'].values()):
        for column, sample in enumerate(samples):
            source = bpy.data.images.load(sample['image'], check_existing=False)
            pixels = np.asarray(source.pixels[:], dtype=np.float32).reshape(480, 420, 4)
            lower = (len(report['clips']) - row - 1) * 480
            canvas[lower:lower + 480, column * 420:(column + 1) * 420] = pixels
            bpy.data.images.remove(source)
    image = bpy.data.images.new('LocomotionReviewContact', width=1260, height=len(report['clips']) * 480)
    image.pixels.foreach_set(canvas.ravel())
    image.filepath_raw, image.file_format = str(OUTPUT / 'animation-contact.png'), 'PNG'
    image.save()
    print(f'PASS: inspected {sum(len(samples) for samples in report["clips"].values())} poses; {OUTPUT}')


if __name__ == '__main__':
    main()
