import argparse
import bpy
import json
import math
import numpy as np
import sys
from pathlib import Path
from mathutils import Vector

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / '.scratch/runtime/art-review'


def render_asset(paths, name, views):
    bpy.ops.object.select_all(action='SELECT')
    bpy.ops.object.delete(use_global=False)
    for path in paths:
        bpy.ops.import_scene.gltf(filepath=str(path))
    meshes = [obj for obj in bpy.context.scene.objects if obj.type == 'MESH']
    skeleton = next((obj for obj in bpy.context.scene.objects if obj.type == 'ARMATURE'), None)
    if skeleton:
        skeleton.animation_data.action = next(action for action in bpy.data.actions if action.name.startswith('ROCKET_DIVE'))
        bpy.context.scene.frame_set(22)
    bpy.context.view_layer.update()
    graph = bpy.context.evaluated_depsgraph_get()
    bounds = [obj.evaluated_get(graph).matrix_world @ Vector(corner)
              for obj in meshes for corner in obj.evaluated_get(graph).bound_box]
    minimum = Vector(tuple(min(point[axis] for point in bounds) for axis in range(3)))
    maximum = Vector(tuple(max(point[axis] for point in bounds) for axis in range(3)))
    center = (minimum + maximum) / 2
    size = max(maximum - minimum)
    camera_data = bpy.data.cameras.new('ArtReviewCamera')
    camera = bpy.data.objects.new('ArtReviewCamera', camera_data)
    bpy.context.scene.collection.objects.link(camera)
    camera_data.type = 'ORTHO'
    camera_data.ortho_scale = size * 1.18
    scene = bpy.context.scene
    scene.camera = camera
    scene.render.engine = 'BLENDER_WORKBENCH'
    scene.display.shading.color_type = 'TEXTURE'
    scene.display.shading.light = 'STUDIO'
    scene.display.shading.show_shadows = True
    scene.display.shading.background_type = 'WORLD'
    scene.world.color = (.035, .045, .055)
    scene.render.resolution_x, scene.render.resolution_y = 300, 360
    scene.render.resolution_percentage = 100
    images = []
    for index, direction in enumerate(views):
        camera.location = center + Vector(direction).normalized() * size * 3
        camera.rotation_euler = (center - camera.location).to_track_quat('-Z', 'Y').to_euler()
        destination = OUTPUT / f'{name}-{index}.png'
        scene.render.filepath = str(destination)
        bpy.ops.render.render(write_still=True)
        images.append(str(destination))
    return {'name': name, 'images': images, 'bounds': [list(minimum), list(maximum)],
            'meshObjects': len(meshes), 'source': [str(path) for path in paths]}


def contact_sheet(reviews, category):
    canvas = np.zeros((len(reviews) * 360, 900, 4), dtype=np.float32)
    canvas[:, :, 3] = 1
    for row, review in enumerate(reviews):
        for column, path in enumerate(review['images']):
            source = bpy.data.images.load(path, check_existing=False)
            pixels = np.asarray(source.pixels[:], dtype=np.float32).reshape(360, 300, 4)
            lower = (len(reviews) - row - 1) * 360
            canvas[lower:lower + 360, column * 300:(column + 1) * 300] = pixels
            bpy.data.images.remove(source)
    image = bpy.data.images.new(category + 'ReviewContact', width=900, height=len(reviews) * 360)
    image.pixels.foreach_set(canvas.ravel())
    image.filepath_raw = str(OUTPUT / f'{category}-contact.png')
    image.file_format = 'PNG'
    image.save()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--category', choices=['pickups', 'environment', 'equipment', 'shell'], required=True)
    arguments = parser.parse_args(sys.argv[sys.argv.index('--') + 1:])
    OUTPUT.mkdir(parents=True, exist_ok=True)
    assets = ROOT / 'app/src/main/assets/models'
    if arguments.category == 'shell':
        targets = [([assets / 'environment_shell/continuous_cavern.glb'], 'continuous_cavern')]
        views = [(0, -1, .12), (1, -1.5, .2), (0, 1, .1)]
    elif arguments.category == 'equipment':
        targets = [([assets / 'player/rocket_equipment.glb'], 'rocket_equipment'),
                   ([assets / 'player/third_person_explorer_skinned.glb', assets / 'player/rocket_equipment.glb'], 'worn_equipment')]
        views = [(0, 1, .15), (1, 1.5, .3), (1, -.2, .15)]
    else:
        targets = [([path], path.stem) for path in sorted((assets / arguments.category).glob('*.glb'))]
        views = [(0, -1, .12), (1, -1.5, .2), (0, 1, .1)]
    reviews = [render_asset(paths, name, views) for paths, name in targets]
    contact_sheet(reviews, arguments.category)
    (OUTPUT / f'{arguments.category}-review.json').write_text(json.dumps(reviews, indent=2))
    print(f'Offline inspected {len(reviews)} assets / {len(reviews) * 3} views; {OUTPUT}')


if __name__ == '__main__':
    main()
