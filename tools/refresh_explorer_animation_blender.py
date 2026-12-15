import bpy
import importlib.util
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def main():
    rig = bpy.data.objects['ExplorerSkeleton']
    mesh = bpy.data.objects['ExplorerSkinnedMesh']
    rig.animation_data.action = None
    actions = [track.strips[0].action for track in rig.animation_data.nla_tracks]
    for track in list(rig.animation_data.nla_tracks):
        rig.animation_data.nla_tracks.remove(track)
    for action in actions:
        if action.users == 0:
            bpy.data.actions.remove(action)
    # A GLB re-import leaves pose bones in QUATERNION rotation mode; animate() keys
    # rotation_euler. Mixed modes make the glTF exporter collapse every channel to
    # STEP interpolation with two keys, so pin every bone to XYZ euler first.
    for bone in rig.pose.bones:
        bone.rotation_mode = 'XYZ'
    spec = importlib.util.spec_from_file_location('explorer_authoring', ROOT / 'tools/rig_explorer_blender.py')
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    module.assign_skin_weights(mesh, rig)
    module.animate(rig)
    bpy.context.scene.render.fps = 30
    bpy.context.scene.frame_set(1)
    bpy.ops.object.select_all(action='DESELECT')
    mesh.hide_set(False)
    rig.hide_set(False)
    mesh.select_set(True)
    rig.select_set(True)
    bpy.context.view_layer.objects.active = rig
    bpy.ops.export_scene.gltf(filepath=str(ROOT / 'app/src/main/assets/models/player/third_person_explorer_skinned.glb'),
                              export_format='GLB', use_selection=True, export_animations=True,
                              export_animation_mode='ACTIONS', export_skins=True,
                              export_all_influences=False, export_def_bones=True, export_force_sampling=True)
    bpy.ops.wm.save_as_mainfile(filepath=str(ROOT / 'artifacts/explorer-skinned-animation.blend'), copy=True)
    print('Refreshed eight clips on the existing 17-bone skin')


if __name__ == '__main__':
    main()
