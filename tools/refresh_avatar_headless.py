"""Headless entry point: rebuild the explorer avatar GLB on a machine without Blender UI.

Flow mirrors the manual `refresh_explorer_animation_blender.py` workflow but starts
from the shipped GLB instead of an open .blend:
  1. clear the startup scene and import third_person_explorer_skinned.glb
  2. run the project's refresh routine (re-weight + regenerate all 8 clips)
  3. export back to the same GLB path

Run with:
  blender --background --python tools/refresh_avatar_headless.py
"""

import importlib.util
from pathlib import Path

import bpy

ROOT = Path(__file__).resolve().parents[1]
GLB = ROOT / "app/src/main/assets/models/player/third_person_explorer_skinned.glb"
ARTIFACTS = ROOT / "artifacts"


def _load(module_name: str, path: Path):
    spec = importlib.util.spec_from_file_location(module_name, path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def main():
    bpy.ops.object.select_all(action="SELECT")
    bpy.ops.object.delete(use_global=False)
    for family in (bpy.data.meshes, bpy.data.materials, bpy.data.armatures, bpy.data.actions,
                   bpy.data.cameras, bpy.data.lights):
        for item in list(family):
            family.remove(item)

    bpy.ops.import_scene.gltf(filepath=str(GLB))
    assert "ExplorerSkeleton" in bpy.data.objects, "imported GLB is missing ExplorerSkeleton"
    assert "ExplorerSkinnedMesh" in bpy.data.objects, "imported GLB is missing ExplorerSkinnedMesh"

    ARTIFACTS.mkdir(exist_ok=True)
    refresh = _load("explorer_refresh", ROOT / "tools/refresh_explorer_animation_blender.py")
    refresh.main()
    print(f"[headless-refresh] rebuilt {GLB}")


if __name__ == "__main__":
    main()
