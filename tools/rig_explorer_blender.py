import bpy
import math
from pathlib import Path
from mathutils import Vector

PROJECT_ROOT = Path(__file__).resolve().parents[1]


def smoothstep(value):
    value = max(0.0, min(1.0, value))
    return value * value * (3.0 - 2.0 * value)


def blend_chain(height, names, boundaries, width=0.04):
    for index, boundary in enumerate(boundaries):
        if height < boundary - width:
            return {names[index]: 1.0}
        if height < boundary + width:
            upper = smoothstep((height - boundary + width) / (2.0 * width))
            return {names[index]: 1.0 - upper, names[index + 1]: upper}
    return {names[-1]: 1.0}


def create_rig():
    mesh = bpy.data.objects['ExplorerSkinnedMesh']
    bpy.ops.object.select_all(action='DESELECT')
    armature = bpy.data.armatures.new('ExplorerSkeleton')
    rig = bpy.data.objects.new('ExplorerSkeleton', armature)
    mesh.users_collection[0].objects.link(rig)
    rig.show_in_front = True
    rig.select_set(True)
    bpy.context.view_layer.objects.active = rig
    bpy.ops.object.mode_set(mode='EDIT')
    definitions = [
        ('Hips', (0, 0, .50), (0, 0, .62), None),
        ('Spine', (0, 0, .62), (0, 0, .75), 'Hips'),
        ('Chest', (0, 0, .75), (0, 0, .89), 'Spine'),
        ('Neck', (0, 0, .89), (0, 0, .97), 'Chest'),
        ('Head', (0, 0, .97), (0, 0, 1.12), 'Neck'),
    ]
    for side, sign in [('Left', 1), ('Right', -1)]:
        definitions += [
            (side + 'UpperArm', (.145 * sign, 0, .87), (.19 * sign, 0, .70), 'Chest'),
            (side + 'Forearm', (.19 * sign, 0, .70), (.21 * sign, -.01, .55), side + 'UpperArm'),
            (side + 'Hand', (.21 * sign, -.01, .55), (.215 * sign, -.01, .49), side + 'Forearm'),
            (side + 'Thigh', (.075 * sign, 0, .50), (.085 * sign, 0, .29), 'Hips'),
            (side + 'Shin', (.085 * sign, 0, .29), (.09 * sign, 0, .09), side + 'Thigh'),
            (side + 'Foot', (.09 * sign, 0, .09), (.09 * sign, -.075, .045), side + 'Shin'),
        ]
    for name, head, tail, parent in definitions:
        bone = armature.edit_bones.new(name)
        bone.head, bone.tail = head, tail
        bone.align_roll(Vector((0, 1, 0)))
        if parent:
            bone.parent = armature.edit_bones[parent]
    bpy.ops.object.mode_set(mode='OBJECT')
    assign_skin_weights(mesh, rig)
    mesh.parent = rig
    modifier = next(modifier for modifier in mesh.modifiers if modifier.type == 'ARMATURE' and modifier.object == rig)
    modifier.name = 'ExplorerSkin'
    for bone in rig.pose.bones:
        bone.rotation_mode = 'XYZ'
    return mesh, rig


def assign_skin_weights(mesh, rig):
    if rig.animation_data:
        rig.animation_data.action = None
    for bone in rig.pose.bones:
        bone.rotation_euler = (0, 0, 0)
        bone.location = (0, 0, 0)
    bpy.ops.object.select_all(action='DESELECT')
    mesh.hide_set(False)
    rig.hide_set(False)
    mesh.select_set(True)
    bpy.context.view_layer.objects.active = mesh
    bpy.ops.object.mode_set(mode='EDIT')
    bpy.ops.mesh.select_all(action='SELECT')
    bpy.ops.mesh.remove_doubles(threshold=.00003)
    bpy.ops.mesh.normals_make_consistent(inside=False)
    bpy.ops.object.mode_set(mode='OBJECT')
    for group in list(mesh.vertex_groups):
        mesh.vertex_groups.remove(group)
    rig.select_set(True)
    bpy.context.view_layer.objects.active = rig
    bpy.ops.object.parent_set(type='ARMATURE_AUTO')
    groups = {group.name: group for group in mesh.vertex_groups}
    armature_groups = {group.index: group.name for group in mesh.vertex_groups}
    for vertex in mesh.data.vertices:
        horizontal, depth, height = vertex.co
        side = 'Left' if horizontal >= 0 else 'Right'
        weights = {armature_groups[group.group]: group.weight for group in vertex.groups}
        if height > .93 or (height > .69 and abs(horizontal) < .105):
            weights = blend_chain(height, ['Spine', 'Chest', 'Neck', 'Head'], [.75, .90, .97], .035)
        elif .465 < height < .52 and abs(horizontal) > .165:
            weights = {side + 'Hand': 1.0}
        if not weights:
            raise RuntimeError(f'Automatic skin weighting failed for vertex {vertex.index}')
        active = sorted(((name, weight) for name, weight in weights.items() if weight > .0001), key=lambda item: -item[1])[:4]
        total = sum(weight for name, weight in active)
        for group in mesh.vertex_groups:
            group.remove([vertex.index])
        for name, weight in active:
            groups[name].add([vertex.index], weight / total, 'REPLACE')


# Cyclic clips (IDLE, RUN, FALL_LOOP, ROCKET_DIVE) are authored from sine waves
# whose phase is closed by construction: frame 1 and frame N+1 share one phase,
# so first/last poses and boundary derivatives already match. Do NOT crossfade
# the tail toward the head — an earlier attempt did that and introduced real
# velocity discontinuities (0.07-0.36 rad/s) on clips whose wrap was previously
# zero, plus froze head/neck tracks to constants. Verified at engine-data level
# via tools/glb_loop_compare.py: endpoint deltas are ~1e-16 on the shipped GLB.


def animate(rig):
    durations = {'IDLE': 90, 'RUN': 28, 'JUMP_START': 18, 'FALL_LOOP': 72, 'LAND': 10, 'HIT': 16, 'DEATH': 30, 'ROCKET_DIVE': 42}
    rig.animation_data_create()
    for action_name, duration in durations.items():
        action = bpy.data.actions.new(action_name)
        rig.animation_data.action = action
        for frame in range(1, duration + 2):
            progress = (frame - 1) / duration
            wave = math.sin(progress * math.tau)
            rotations = {}
            for side, sign in [('Left', 1), ('Right', -1)]:
                if action_name == 'IDLE':
                    rotations['Chest'] = (wave * .8, 0, 0)
                    rotations[side + 'UpperArm'] = (-6 + wave * sign, 0, -sign * 8)
                    rotations[side + 'Forearm'] = (-24 + wave * 2, 0, 0)
                    rotations[side + 'Hand'] = (8, 0, 0)
                elif action_name == 'RUN':
                    rotations['Chest'] = (3, wave * 3, wave * 1.5)
                    rotations[side + 'Thigh'] = (wave * sign * 28, 0, 0)
                    # Half-wave rectified knee flexion with a seam gate. The raw
                    # rectified sine has a cusp exactly on the loop boundary: the
                    # shin reaches the contact pose at 4.4 rad/s then instantly
                    # holds (visible per-cycle hitch). Ease the boundary 15% with
                    # smoothstep and pin one boundary-adjacent key to the flat
                    # stance plateau, so the first/last LINEAR segment slopes match
                    # exactly across the wrap while peak flexion (-50 deg) and the
                    # stance hold are preserved. Mirrored 1:1 on the shipped GLB by
                    # tools/glb_patch_run_shins.py (binary-surgical, no re-export).
                    key_index = frame - 1
                    rect_flex = max(0.0, -wave * sign)
                    if progress < .15:
                        gate = smoothstep(progress / .15)
                    elif progress > .85:
                        gate = smoothstep((1.0 - progress) / .15)
                    else:
                        gate = 1.0
                    knee_flex = rect_flex * gate
                    if sign > 0 and key_index == duration - 1:
                        knee_flex = 0.0
                    if sign < 0 and key_index == 1:
                        knee_flex = 0.0
                    rotations[side + 'Shin'] = (-12 - knee_flex * 38, 0, 0)
                    rotations[side + 'UpperArm'] = (-10 - wave * sign * 28, 0, -sign * 9)
                    rotations[side + 'Forearm'] = (-65 + wave * sign * 10, 0, 0)
                    rotations[side + 'Hand'] = (12, 0, 0)
                elif action_name == 'FALL_LOOP':
                    rotations['Chest'] = (2 + wave, wave * 2, wave * 1.3)
                    rotations['Head'] = (-4, -wave * 3, 0)
                    rotations[side + 'UpperArm'] = (14 + wave * sign * 4, 0, -sign * (49 + wave * sign * 5))
                    rotations[side + 'Forearm'] = (-52 + wave * sign * 8, 0, sign * 4)
                    rotations[side + 'Hand'] = (8 + wave * sign * 3, 0, 0)
                    rotations[side + 'Thigh'] = (18 + wave * sign * 7, 0, sign * 8)
                    rotations[side + 'Shin'] = (-38 - wave * sign * 9, 0, 0)
                    rotations[side + 'Foot'] = (12, 0, 0)
                elif action_name == 'JUMP_START':
                    load = math.sin(min(progress / .28, 1) * math.pi) if progress < .28 else 0
                    launch = smoothstep((progress - .18) / .38)
                    rotations['Chest'] = (12 * load - 3 * launch, 0, 0)
                    rotations[side + 'Thigh'] = (32 * load + 12 * launch, 0, sign * 5 * launch)
                    rotations[side + 'Shin'] = (-52 * load - 28 * launch, 0, 0)
                    rotations[side + 'Foot'] = (15 * load + 8 * launch, 0, 0)
                    rotations[side + 'UpperArm'] = (18 * load - 72 * launch, 0, -sign * (10 + 36 * launch))
                    rotations[side + 'Forearm'] = (-38 - 32 * launch, 0, 0)
                    rotations[side + 'Hand'] = (12, 0, 0)
                elif action_name == 'LAND':
                    impact = math.sin(min(progress / .3, 1) * math.pi / 2) * (1 - smoothstep((progress - .3) / .7))
                    rotations['Chest'] = (14 * impact, 0, sign * 1.5 * impact)
                    rotations[side + 'Thigh'] = (34 * impact, 0, sign * 5)
                    rotations[side + 'Shin'] = (-56 * impact, 0, 0)
                    rotations[side + 'Foot'] = (18 * impact, 0, 0)
                    rotations[side + 'UpperArm'] = (-28 - 16 * impact, 0, -sign * (25 + 15 * impact))
                    rotations[side + 'Forearm'] = (-55 - 18 * impact, 0, 0)
                    rotations[side + 'Hand'] = (15, 0, 0)
                elif action_name == 'HIT':
                    intensity = (1 - progress) * math.cos(progress * math.pi * 2)
                    rotations['Chest'] = (-12 * intensity, 0, 8 * intensity)
                    rotations[side + 'UpperArm'] = (-35 * intensity, 0, -sign * 24 * intensity)
                    rotations[side + 'Forearm'] = (-65 - 18 * abs(intensity), 0, 0)
                    rotations[side + 'Hand'] = (16, 0, 0)
                elif action_name == 'DEATH':
                    intensity = smoothstep(progress)
                    rotations['Chest'] = (8 * intensity, 0, 0)
                    rotations['Head'] = (10 * intensity, 0, 0)
                    rotations[side + 'Thigh'] = ((58 if side == 'Left' else 28) * intensity, 0, sign * 6 * intensity)
                    rotations[side + 'Shin'] = ((-92 if side == 'Left' else -125) * intensity, 0, 0)
                    rotations[side + 'UpperArm'] = (-18 * intensity, 0, -sign * 12 * intensity)
                    rotations[side + 'Forearm'] = (-48 * intensity, 0, 0)
                    rotations[side + 'Hand'] = (10 * intensity, 0, 0)
                elif action_name == 'ROCKET_DIVE':
                    rotations['Chest'] = (3, 0, wave * .5)
                    rotations['Head'] = (-5, 0, 0)
                    rotations[side + 'UpperArm'] = (-8, 0, -sign * 13)
                    rotations[side + 'Forearm'] = (-75 + wave * sign * 2, 0, 0)
                    rotations[side + 'Hand'] = (6, 0, 0)
                    rotations[side + 'Thigh'] = (15, 0, sign * 3)
                    rotations[side + 'Shin'] = (-30, 0, 0)
                    rotations[side + 'Foot'] = (6, 0, 0)
            for bone in rig.pose.bones:
                bone.rotation_euler = tuple(math.radians(value) for value in rotations.get(bone.name, (0, 0, 0)))
                bone.keyframe_insert(data_path='rotation_euler', frame=frame, group=bone.name)
            bpy.context.view_layer.update()
            hips = rig.pose.bones['Hips']
            hips.location = (0, 0, 0)
            bpy.context.view_layer.update()
            if action_name in ('LAND', 'RUN', 'DEATH'):
                foot_height = min((rig.pose.bones[side + 'Foot'].matrix @ Vector((0, rig.data.bones[side + 'Foot'].length, 0))).z
                                  for side in ('Left', 'Right'))
                hips.location.y = .045 - foot_height
            hips.keyframe_insert(data_path='location', frame=frame, group='Hips')
        if action_name == 'RUN':
            # The foot-height IK above gives the Hips vertical bob sharp LINEAR
            # V-cusps at its two troughs: the segment velocity flips sign on a
            # single key (0.65 m/s wrap, twice per cycle). Replace each trough
            # neighbourhood with a constant-acceleration parabola (half-window
            # 3 keys); trough/peak values, amplitude and endpoint closure stay
            # exact. Mirrored 1:1 on the shipped GLB by
            # tools/glb_patch_run_hips_bob.py (binary-surgical, no re-export).
            fc = next(c for c in action.fcurves
                      if c.data_path == 'pose.bones["Hips"].location' and c.array_index == 1)
            pts = fc.keyframe_points
            n = len(pts)
            ys = [p.co.y for p in pts]
            assert n == duration + 1
            troughs = [k for k in range(n - 1) if ys[k] <= min(ys) + 1e-9]
            assert troughs == [0, duration // 2], troughs
            T = ys[0]
            for t in troughs:
                E = ys[t + 3]
                for s in (1, 2):
                    y_new = T + (E - T) * s * s / 9.0
                    for k in (t - s, t + s):
                        pts[k if k >= 0 else k + n - 1].co.y = y_new
            fc.update()
        track = rig.animation_data.nla_tracks.new()
        track.name = action_name
        strip = track.strips.new(action_name, 1, action)
        strip.action_frame_start, strip.action_frame_end = 1, duration + 1
        track.mute = True
    rig.animation_data.action = None
    for bone in rig.pose.bones:
        bone.rotation_euler = (0, 0, 0)
    return durations


def main():
    mesh, rig = create_rig()
    durations = animate(rig)
    bpy.context.scene.render.fps = 30
    bpy.context.scene.frame_set(1)
    bpy.ops.object.select_all(action='DESELECT')
    mesh.select_set(True)
    rig.select_set(True)
    bpy.context.view_layer.objects.active = rig
    output = PROJECT_ROOT / 'app/src/main/assets/models/player/third_person_explorer_skinned.glb'
    bpy.ops.export_scene.gltf(
        filepath=str(output), export_format='GLB', use_selection=True,
        export_animations=True, export_animation_mode='ACTIONS',
        export_skins=True, export_all_influences=False,
        export_def_bones=True, export_force_sampling=True,
    )
    bpy.ops.wm.save_as_mainfile(filepath=str(PROJECT_ROOT / 'artifacts/explorer-skinned-animation.blend'), copy=True)
    print({'export': str(output), 'bones': len(rig.data.bones), 'clips': durations, 'vertices': len(mesh.data.vertices)})


if __name__ == '__main__':
    main()
