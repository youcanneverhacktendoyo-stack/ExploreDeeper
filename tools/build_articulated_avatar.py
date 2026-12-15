#!/usr/bin/env python3
"""Split the authored static explorer GLB into transform-driven body joints.

The source remains the visual authority: geometry, UVs, normals, material and
embedded textures are preserved. Only triangle index streams and a small joint
hierarchy are added. This is intentionally deterministic and dependency-free so
the generated game asset can be rebuilt without Blender.
"""

from __future__ import annotations

import argparse
import json
import struct
from pathlib import Path

JSON_CHUNK = 0x4E4F534A
BIN_CHUNK = 0x004E4942
COMPONENT_FORMATS = {5121: ("B", 1), 5123: ("H", 2), 5125: ("I", 4), 5126: ("f", 4)}


def read_glb(path: Path):
    raw = path.read_bytes()
    magic, version, total = struct.unpack_from("<4sII", raw, 0)
    if magic != b"glTF" or version != 2 or total != len(raw):
        raise ValueError(f"Unsupported GLB header: {path}")
    document = None
    binary = None
    offset = 12
    while offset < total:
        length, chunk_type = struct.unpack_from("<II", raw, offset)
        offset += 8
        chunk = raw[offset : offset + length]
        offset += length
        if chunk_type == JSON_CHUNK:
            document = json.loads(chunk.decode("utf-8").rstrip(" \0"))
        elif chunk_type == BIN_CHUNK:
            binary = bytearray(chunk)
    if document is None or binary is None:
        raise ValueError("GLB must contain JSON and BIN chunks")
    return document, binary


def accessor_values(document, binary, accessor_index):
    accessor = document["accessors"][accessor_index]
    view = document["bufferViews"][accessor["bufferView"]]
    component_type = accessor["componentType"]
    fmt, size = COMPONENT_FORMATS[component_type]
    component_count = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4}[accessor["type"]]
    stride = view.get("byteStride", size * component_count)
    start = view.get("byteOffset", 0) + accessor.get("byteOffset", 0)
    return [
        struct.unpack_from("<" + fmt * component_count, binary, start + index * stride)
        for index in range(accessor["count"])
    ]


def body_region(centroid):
    x, _depth, source_z = centroid
    height = -source_z
    absolute_x = abs(x)
    if height < 0.49:
        return "LeftLeg" if x >= 0.0 else "RightLeg"
    if height > 0.91:
        return "HeadTorso"
    # The generated explorer holds its arms close to its sides. A height-aware
    # boundary preserves shoulder/coat triangles while isolating both arms.
    arm_boundary = 0.155 if height < 0.72 else 0.175
    if absolute_x > arm_boundary:
        return "LeftArm" if x >= 0.0 else "RightArm"
    return "HeadTorso"


def append_indices(document, binary, indices, component_type):
    fmt, size = COMPONENT_FORMATS[component_type]
    while len(binary) % 4:
        binary.append(0)
    byte_offset = len(binary)
    binary.extend(struct.pack("<" + fmt * len(indices), *indices))
    view_index = len(document["bufferViews"])
    document["bufferViews"].append({
        "buffer": 0, "byteOffset": byte_offset, "byteLength": len(indices) * size, "target": 34963
    })
    accessor_index = len(document["accessors"])
    document["accessors"].append({
        "bufferView": view_index, "componentType": component_type, "count": len(indices), "type": "SCALAR",
        "min": [min(indices)], "max": [max(indices)],
    })
    return accessor_index


def build(source: Path, destination: Path):
    document, binary = read_glb(source)
    source_node = document["nodes"][document["scenes"][document.get("scene", 0)]["nodes"][0]]
    source_mesh = document["meshes"][source_node["mesh"]]
    if len(source_mesh["primitives"]) != 1:
        raise ValueError("Expected the authored explorer to contain one primitive")
    primitive = source_mesh["primitives"][0]
    positions = accessor_values(document, binary, primitive["attributes"]["POSITION"])
    indices = [value[0] for value in accessor_values(document, binary, primitive["indices"])]
    if len(indices) % 3:
        raise ValueError("Expected triangle indices")

    regions = {name: [] for name in ("HeadTorso", "LeftArm", "RightArm", "LeftLeg", "RightLeg")}
    for offset in range(0, len(indices), 3):
        triangle = indices[offset : offset + 3]
        vertices = [positions[index] for index in triangle]
        centroid = tuple(sum(vertex[axis] for vertex in vertices) / 3.0 for axis in range(3))
        regions[body_region(centroid)].extend(triangle)

    document["meshes"] = []
    mesh_indices = {}
    component_type = document["accessors"][primitive["indices"]]["componentType"]
    for name, region_indices in regions.items():
        if not region_indices:
            raise ValueError(f"Empty avatar region: {name}")
        index_accessor = append_indices(document, binary, region_indices, component_type)
        part_primitive = {key: value for key, value in primitive.items() if key != "indices"}
        part_primitive["indices"] = index_accessor
        mesh_indices[name] = len(document["meshes"])
        document["meshes"].append({"name": f"Explorer{name}Mesh", "primitives": [part_primitive]})

    # Pivots use source coordinates. The original +90 degree X conversion stays
    # on the root, so the asset keeps exactly the same size/up-axis in the app.
    pivots = {
        "HeadTorso": (0.0, 0.0, -0.50),
        "LeftArm": (0.155, 0.0, -0.77),
        "RightArm": (-0.155, 0.0, -0.77),
        "LeftLeg": (0.075, 0.0, -0.49),
        "RightLeg": (-0.075, 0.0, -0.49),
    }
    nodes = [{"name": "ExplorerRig", "children": list(range(1, 6))}]
    for name in regions:
        pivot = pivots[name]
        joint_index = len(nodes)
        mesh_index = joint_index + 1
        nodes.append({"name": f"Explorer{name}Joint", "translation": list(pivot), "children": [mesh_index]})
        nodes.append({
            "name": f"Explorer{name}Visual", "mesh": mesh_indices[name],
            "translation": [-pivot[0], -pivot[1], -pivot[2]],
        })
        nodes[0]["children"][list(regions).index(name)] = joint_index
    nodes[0]["rotation"] = source_node.get("rotation", [0.0, 0.0, 0.0, 1.0])
    document["nodes"] = nodes
    document["scenes"] = [{"name": "ExploreDeeperArticulatedExplorer", "nodes": [0]}]
    document["scene"] = 0
    document["buffers"][0]["byteLength"] = len(binary)
    document.setdefault("asset", {})["generator"] = "Explore Deeper articulated avatar builder"
    document["asset"]["extras"] = {"animationMode": "ECS joint transforms", "source": source.name}

    json_bytes = json.dumps(document, separators=(",", ":")).encode("utf-8")
    json_bytes += b" " * ((4 - len(json_bytes) % 4) % 4)
    binary += b"\0" * ((4 - len(binary) % 4) % 4)
    total = 12 + 8 + len(json_bytes) + 8 + len(binary)
    output = bytearray(struct.pack("<4sII", b"glTF", 2, total))
    output.extend(struct.pack("<II", len(json_bytes), JSON_CHUNK)); output.extend(json_bytes)
    output.extend(struct.pack("<II", len(binary), BIN_CHUNK)); output.extend(binary)
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_bytes(output)
    print(json.dumps({"output": str(destination), "bytes": len(output), "triangles": {k: len(v)//3 for k,v in regions.items()}}, indent=2))


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("source", type=Path)
    parser.add_argument("destination", type=Path)
    args = parser.parse_args()
    build(args.source, args.destination)
