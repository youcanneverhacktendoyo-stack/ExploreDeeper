"""Binary-surgical patch of the RUN shin loop cusp in the explorer avatar GLB.

The Blender import/export roundtrip resamples every clip at the importer's 24 fps
scene rate and collapses key counts, so it cannot make a surgical change. This
patcher overwrites ONLY the changed float quaternions inside the RUN
LeftShin/RightShin rotation output accessors; every other byte is copied
verbatim and the file length is unchanged.

Exact glTF-space generative model (verified on the shipped accessor):
  q(k) = delta(axis, m * rect(k)) (x) q_base
where the delta axis is constant to dot-product 1.0 across all 29 keys,
m = radians(38), and rect(k) = max(0, -sin(tau*p) * side_sign) is the
half-wave rectified authoring flexion. Its cusp sits on the loop seam: the
shin reaches the contact pose at 4.4 rad/s then instantly holds.

The patch replaces rect with a seam-gated flexion (smoothstep window + flat
segment pin) so the first/last LINEAR segment slopes match across the wrap;
peak flexion -50 deg and the endpoint poses are preserved exactly.

Usage: python3 glb_patch_run_shins.py src.glb dst.glb
"""
import array
import json
import math
import struct
import sys

TAU = math.tau
N_KEYS = 29
WINDOW = 0.15
TARGETS = {"LeftShin": 1.0, "RightShin": -1.0}


def smoothstep(x):
    return x * x * (3.0 - 2.0 * x)


def q_mul(a, b):
    return [
        a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1],
        a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0],
        a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3],
        a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2],
    ]


def q_inv(q):
    return [-q[0], -q[1], -q[2], q[3]]


def normalize(v):
    n = math.sqrt(sum(c * c for c in v)) or 1.0
    return [c / n for c in v]


def flexion_series(sign):
    out = []
    for k in range(N_KEYS):
        p = k / (N_KEYS - 1)
        rect = max(0.0, -math.sin(p * TAU) * sign)
        flex = rect * (smoothstep(p / WINDOW) if p < WINDOW else
                       smoothstep((1.0 - p) / WINDOW) if p > 1.0 - WINDOW else 1.0)
        if sign > 0 and k == N_KEYS - 2:
            flex = 0.0
        if sign < 0 and k == 1:
            flex = 0.0
        out.append((rect, flex))
    return out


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


def main(src, dst):
    header, json_raw, gltf, blob = read_glb(src)
    nodes = gltf["nodes"]
    run = next(a for a in gltf["animations"] if a["name"] == "RUN")
    report = {}
    for ch in run["channels"]:
        tgt = ch["target"]
        node = nodes[tgt["node"]].get("name", "?")
        if node not in TARGETS or tgt["path"] != "rotation":
            continue
        sign = TARGETS[node]
        sampler = run["samplers"][ch["sampler"]]
        assert sampler.get("interpolation", "LINEAR") == "LINEAR"
        off, acc = accessor_offset(gltf, sampler["output"])
        assert acc["type"] == "VEC4" and acc["componentType"] == 5126 and acc["count"] == N_KEYS
        raw = array.array("f")
        raw.frombytes(bytes(blob[off:off + N_KEYS * 16]))
        quats = [list(raw[k * 4:(k + 1) * 4]) for k in range(N_KEYS)]
        q_base = quats[0]

        # Delta rotations q_k (x) q_base^-1: fixed axis, angle affine in rect.
        deltas = [q_mul(normalize(q), q_inv(normalize(q_base))) for q in quats]
        k_ref = max(range(N_KEYS), key=lambda k: math.sqrt(sum(deltas[k][i] ** 2 for i in range(3))))
        axis = normalize([deltas[k_ref][i] for i in range(3)])
        angles = [2.0 * math.atan2(math.sqrt(sum(d[i] ** 2 for i in range(3))), d[3]) for d in deltas]
        rect = [r for r, _ in flexion_series(sign)]
        sr, sr2 = sum(rect), sum(r * r for r in rect)
        sa, sra = sum(angles), sum(r * a for r, a in zip(rect, angles))
        m = (N_KEYS * sra - sr * sa) / (N_KEYS * sr2 - sr * sr)
        resid = max(abs(angles[k] - (sa - m * sr) / N_KEYS - m * rect[k]) for k in range(N_KEYS))
        assert resid < 1e-6, f"{node}: delta-angle model residual {resid}"

        # Model roundtrip check on the strongest unchanged key before writing.
        # d = q * q_base^-1  =>  q = d * q_base.
        d_test = [axis[i] * math.sin(m * rect[k_ref] / 2.0) for i in range(3)]
        d_test.append(math.cos(m * rect[k_ref] / 2.0))
        q_test = normalize(q_mul(d_test, normalize(q_base)))
        assert max(abs(q_test[i] - normalize(quats[k_ref])[i]) for i in range(4)) < 1e-5

        new_floats = array.array("f")
        changed = []
        for k, (r, flex) in enumerate(flexion_series(sign)):
            if abs(flex - r) < 1e-12:
                q_out = quats[k]  # untouched key: original bytes
            elif flex == 0.0:
                q_out = q_base    # pinned key: exact stored base pose
            else:
                d = [axis[i] * math.sin(m * flex / 2.0) for i in range(3)]
                d.append(math.cos(m * flex / 2.0))
                q_out = normalize(q_mul(d, normalize(q_base)))
                changed.append(k)
            new_floats.extend(q_out)

        # Endpoint keys must stay byte-identical (loop closure preserved).
        for k in (0, N_KEYS - 1):
            for i in range(4):
                assert new_floats[k * 4 + i] == raw[k * 4 + i], f"{node} endpoint k{k} changed"
        blob[off:off + N_KEYS * 16] = new_floats.tobytes()
        report[node] = {"delta_slope": round(m, 8), "model_resid": round(resid, 2),
                        "changed_keys": changed}

    assert set(report) == {"LeftShin", "RightShin"}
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
