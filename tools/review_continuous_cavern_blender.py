import bpy
import json
import math
import numpy as np
from pathlib import Path
from mathutils import Vector

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / '.scratch/runtime/continuous-cavern-offline'
THEMES = [('sedimentary_caverns', 80), ('frozen_permafrost', 160), ('abandoned_mine', 250),
          ('lava_rift', 360), ('granite_mantle', 460), ('ancient_ruins', 560),
          ('core_anomaly', 660), ('infinite_abyss', 1000)]


def import_at(path, position, rotation=0):
    existing = set(bpy.data.objects)
    bpy.ops.import_scene.gltf(filepath=str(path))
    additions = set(bpy.data.objects) - existing
    owner = bpy.data.objects.new('OfflinePlacement', None)
    bpy.context.scene.collection.objects.link(owner)
    owner.location = position
    owner.rotation_euler.z = rotation
    for obj in additions:
        if obj.parent not in additions:
            obj.parent = owner
    return owner


def main():
    OUTPUT.mkdir(parents=True, exist_ok=True)
    report = []
    for depth in (30, 79, 86, 120, 164, 200, 300, 400, 500, 600, 690):
        bpy.ops.object.select_all(action='SELECT')
        bpy.ops.object.delete(use_global=False)
        for slot in range(5):
            band = math.floor(depth / 24.32) + slot - 2
            if band >= 0:
                import_at(ROOT / 'app/src/main/assets/models/environment_shell/continuous_cavern.glb',
                          (-1.65, 2.25, -(band + .5) * 24.32))
        for layer in (-1, 0, 1):
            band = math.floor(depth / 7.6 + .5) + layer
            tile_depth = band * 7.6
            theme = next(name for name, limit in THEMES if tile_depth < limit)
            for wall, degrees in enumerate((270, 90, 210, 150, 330, 30)):
                variation = (band * 37 + wall * 17) % 31 / 30
                vertical_variation = (band * 19 + wall * 11) % 23 / 22
                angle = math.radians(degrees + (variation - .5) * 10)
                horizontal, longitudinal = math.sin(angle), math.cos(angle)
                yaw = -math.atan2(-horizontal / 7.15, -longitudinal / 7.85)
                owner = import_at(ROOT / f'app/src/main/assets/models/environment/{theme}.glb',
                                  (-1.65 + horizontal * 7.15, 2.25 - longitudinal * 7.85,
                                   -tile_depth + (vertical_variation - .5) * 2.2), -yaw)
                owner.scale = (.80 + variation * .24, 1, .82 + vertical_variation * .18)
        camera_data = bpy.data.cameras.new('InsideCavernReview')
        camera = bpy.data.objects.new('InsideCavernReview', camera_data)
        bpy.context.scene.collection.objects.link(camera)
        camera_data.lens = 19
        scene = bpy.context.scene
        scene.camera = camera
        scene.render.engine = 'BLENDER_WORKBENCH'
        scene.display.shading.color_type = 'TEXTURE'
        scene.display.shading.light = 'STUDIO'
        scene.display.shading.show_shadows = True
        scene.display.shading.background_type = 'WORLD'
        scene.world.color = (.035, .045, .055)
        scene.render.resolution_x, scene.render.resolution_y = 640, 640
        scene.render.resolution_percentage = 100
        center = Vector((-1.65, 2.25, -depth + 1.6))
        for heading in (0, 90, 180, 270):
            direction = Vector((math.sin(math.radians(heading)), math.cos(math.radians(heading)), -.04))
            camera.location = center
            camera.rotation_euler = direction.to_track_quat('-Z', 'Y').to_euler()
            output = OUTPUT / f'depth-{depth}-yaw-{heading}.png'
            scene.render.filepath = str(output)
            bpy.ops.render.render(write_still=True)
            report.append({'mode': 'offline Blender placement preview, not runtime gameplay',
                           'depth': depth, 'heading': heading, 'image': str(output)})
        (OUTPUT / 'evidence.json').write_text(json.dumps(report, indent=2))
    for section, offset in enumerate((0, 24)):
        records = report[offset:offset + 24]
        rows = len(records) // 4
        canvas = np.ones((rows * 320, 1280, 4), dtype=np.float32)
        for index, record in enumerate(records):
            source = bpy.data.images.load(record['image'], check_existing=False)
            pixels = np.asarray(source.pixels[:], dtype=np.float32).reshape(640, 640, 4)[::2, ::2]
            lower = (rows - index // 4 - 1) * 320
            left = index % 4 * 320
            canvas[lower:lower + 320, left:left + 320] = pixels
            bpy.data.images.remove(source)
        contact = bpy.data.images.new(f'CavernReview_{section}', width=1280, height=rows * 320)
        contact.pixels.foreach_set(canvas.ravel())
        contact.filepath_raw = str(OUTPUT / f'contact-{section}.png')
        contact.file_format = 'PNG'
        contact.save()
    print(f'Offline generated {len(report)} full-shaft views for visual inspection; {OUTPUT}')


if __name__ == '__main__':
    main()
