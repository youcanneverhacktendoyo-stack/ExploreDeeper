"""Binary-surgical patch of the RUN Hips vertical-bob cusp in the explorer GLB.

The RUN Hips translation channel (glTF Y = vertical) bobs twice per gait cycle
with sharp LINEAR V-cusps at both troughs: the segment velocity flips from
-0.327 m/s to +0.327 m/s on a single key (0.655 m/s velocity discontinuity,
twice per cycle). The peaks were authored flat (wrap ~0.09), only the troughs
cusps. Root cause is the foot-height IK reacting to the rectified-sine leg
flexion at its zero crossings.

Blender re-export is destructive (24 fps resample, key collapse), so this
patcher overwrites ONLY the eight neighbour keys of the two troughs inside the
single RUN Hips translation output accessor. Each trough neighbourhood is
replaced by a constant-acceleration parabola anchored on the unchanged trough
(T) and peak (E) keys, three key intervals each side:

    y(s) = T + (E - T) * s^2 / 9,   s in {-3..+3}

Trough value, peak value, amplitude, period and both endpoint keys are
preserved exactly (cyclic closure untouched). x/z stay zero. File length and
every other byte are unchanged.

Usage: python3 glb_patch_run_hips_bob.py src.glb dst.glb
"""
import array
import json
import math
import struct
import sys

N_KEYS = 29
PERIOD = 14
TROUGHS = (0, 14)          # key 28 duplicates key 0 at the clip end
W = 3                      # parabola half-window in keys


def read_glb(path):
    with open(path, "rb") as f:
        header = f.read(12)
        clen, ctype = struct.unpack("<II", f.read(8))
        json_raw = f.read(clen)
        blen, btype = struct.unpack("<II", f.read(8))
        blob = bytearray(f.read(blen))
    assert header[:4] == b"glTF" and ctype == 0x4E4F534A and btype == 0x004E4942
    return header, json_raw, json.loads(json_raw), blob


def accessor_offset(gltf, idx):
    acc = gltf["accessors"][idx]
    bv = gltf["bufferViews"][acc["bufferView"]]
    return bv.get("byteOffset", 0) + acc.get("byteOffset", 0), acc


def f32(x):
    return struct.unpack("<f", struct.pack("<f", x))[0]


def main(src, dst):
    header, json_raw, gltf, blob = read_glb(src)
    nodes = gltf["nodes"]
    run = next(a for a in gltf["animations"] if a["name"] == "RUN")

    target = None
    for ch in run["channels"]:
        node = nodes[ch["target"]["node"]].get("name", "?")
        if node == "Hips" and ch["target"]["path"] == "translation":
            target = ch
            break
    assert target is not None, "RUN Hips.translation channel not found"
    sampler = run["samplers"][target["sampler"]]
    assert sampler.get("interpolation", "LINEAR") == "LINEAR"
    out_idx = sampler["output"]

    # The accessor must be private to this channel (no shared sampler output).
    for anim in gltf["animations"]:
        for ch in anim["channels"]:
            if anim["samplers"][ch["sampler"]]["output"] == out_idx and ch is not target:
                raise AssertionError("Hips translation accessor is shared; aborting")

    off, acc = accessor_offset(gltf, out_idx)
    assert acc["type"] == "VEC3" and acc["componentType"] == 5126 and acc["count"] == N_KEYS
    raw = array.array("f")
    raw.frombytes(bytes(blob[off:off + N_KEYS * 12]))
    vecs = [list(raw[k * 3:(k + 1) * 3]) for k in range(N_KEYS)]
    ys = [v[1] for v in vecs]

    # Structural assertions: x/z frozen at zero, exact 14-key periodicity.
    for v in vecs:
        assert v[0] == 0.0 and v[2] == 0.0, "unexpected horizontal Hips motion"
    for k in range(PERIOD + 1):
        assert ys[k] == ys[k + PERIOD], f"periodicity broken at k{k}"
    # Troughs and peaks exactly where expected.
    for t in TROUGHS:
        assert ys[t] == min(ys), f"k{t} is not the trough"
        assert ys[(t + W) % (N_KEYS - 1)] == max(ys), f"peak missing near k{t}"
    # Symmetric neighbourhoods around each trough.
    for t in TROUGHS:
        for s in range(1, W + 1):
            lo = (t - s) % (N_KEYS - 1)
            hi = (t + s) % (N_KEYS - 1)
            assert ys[lo] == ys[hi], f"asymmetric trough neighbourhood t={t} s={s}"

    T = f32(ys[0])
    E = f32(ys[W])
    arc = {s: f32(T + (E - T) * s * s / (W * W)) for s in (1, 2)}

    changed = []
    new_ys = list(ys)
    for t in TROUGHS:
        for s in (1, 2):
            for k in ((t - s) % (N_KEYS - 1), (t + s) % (N_KEYS - 1)):
                new_ys[k] = arc[s]
                changed.append(k)
    changed = sorted(set(changed))
    assert changed == [1, 2, 12, 13, 15, 16, 26, 27], changed

    # Trough and endpoint keys remain byte-identical.
    for k in (0, 14, 28):
        assert new_ys[k] == ys[k]

    new_floats = array.array("f")
    for k in range(N_KEYS):
        new_floats.extend([vecs[k][0], new_ys[k], vecs[k][2]])
    blob[off:off + N_KEYS * 12] = new_floats.tobytes()

    # Report post-patch segment velocities around both troughs.
    times = array.array("f")
    t_acc = gltf["accessors"][sampler["input"]]
    t_off, _ = accessor_offset(gltf, sampler["input"])
    times.frombytes(bytes(blob[t_off:t_off + N_KEYS * 4]))
    dt = times[1] - times[0]

    def seg_v(k_hi):
        return (new_ys[k_hi] - new_ys[k_hi - 1]) / dt

    report = {"T": T, "E": E, "changed_keys": changed,
              "new_values": {str(s): arc[s] for s in (1, 2)},
              "boundary_trough_wrap": round(abs(seg_v(1) - seg_v(N_KEYS - 1)), 4),
              "mid_trough_wrap": round(abs(seg_v(15) - seg_v(14)), 4)}

    with open(dst, "wb") as f:
        f.write(header)
        f.write(struct.pack("<II", len(json_raw), 0x4E4F534A))
        f.write(json_raw)
        f.write(struct.pack("<II", len(blob), 0x004E4942))
        f.write(blob)
    print(json.dumps(report, indent=2))
    print("->", dst)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
