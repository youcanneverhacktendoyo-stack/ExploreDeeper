import hashlib
import json
import math
import re
import struct
import wave
from collections import Counter
from pathlib import Path
from build_articulated_avatar import read_glb, accessor_values
from chamber_uv import distortion, legacy_uv, ring_uv

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'app/src/main/assets'


def glb(path):
    content = path.read_bytes()
    magic, version, length = struct.unpack_from('<III', content)
    assert magic == 0x46546c67 and version == 2 and length == len(content), path
    json_length = struct.unpack_from('<I', content, 12)[0]
    document = json.loads(content[20:20 + json_length])
    assert all('bufferView' in image for image in document.get('images', [])), path
    for accessor in document.get('accessors', []):
        assert all(math.isfinite(number) for number in accessor.get('min', []) + accessor.get('max', [])), path
    return document, {'bytes': length, 'embeddedImages': len(document.get('images', [])),
                      'sha256': hashlib.sha256(content).hexdigest()}


def infrastructure_model(path):
    doc, report = glb(path)
    themes = {'SEDIMENTARY_CAVERNS', 'FROZEN_PERMAFROST', 'ABANDONED_MINE', 'LAVA_RIFT',
              'GRANITE_MANTLE', 'ANCIENT_RUINS', 'CORE_ANOMALY', 'INFINITE_ABYSS'}
    deck_names = {f'Deck_{name}' for name in themes}
    assert {node['name'] for node in doc['nodes']} == deck_names | {'GuideRails', 'GuideCarriage', 'IronSupport'}
    assert len(doc['nodes']) == len(doc['meshes']) == 11 and len(doc['materials']) >= 8
    assert not doc.get('cameras') and not doc.get('extensionsRequired')
    counts = {}
    bounds = {}
    for node in doc['nodes']:
        name = node['name']
        assert set(node) == {'name', 'mesh'}, (name, 'Clone should load at identity')
        prims = doc['meshes'][node['mesh']]['primitives']
        accessors = [doc['accessors'][p['attributes']['POSITION']] for p in prims]
        low = [min(a['min'][axis] for a in accessors) for axis in range(3)]
        high = [max(a['max'][axis] for a in accessors) for axis in range(3)]
        bounds[name] = low, high
        if name in deck_names:
            assert abs(high[1] - .5) < .001 and abs(low[1] + .5) < .01, (name, low, high)
            for horizontal in (0, 2):
                assert -.501 <= low[horizontal] < -.46 and .46 < high[horizontal] <= .501, (name, low, high)
        counts[name] = sum(doc['accessors'][p['indices']]['count'] // 3 for p in prims)
        assert counts[name] <= 2000, (name, counts[name])
    # Rail tops are the steel primitive, while the higher iron end stop is outside the swept course.
    rails = next(n for n in doc['nodes'] if n['name'] == 'GuideRails')
    rail_top = next(p for p in doc['meshes'][rails['mesh']]['primitives']
                    if doc['materials'][p['material']]['name'] == 'Worn rail crown')
    crown_y = doc['accessors'][rail_top['attributes']['POSITION']]['max'][1]
    carriage_low, carriage_high = bounds['GuideCarriage']
    assert abs(carriage_low[1] - crown_y) < .002, 'Rollers must run on the rail crown'
    assert .19 <= carriage_high[1] <= .23, 'Saddle must meet the deck underside'
    assert abs(bounds['IronSupport'][0][2] + .5) < .001 and abs(bounds['IronSupport'][1][2] - .5) < .001
    report['trianglesByPart'] = counts
    return report


def main():
    report = {'environment': {}, 'audio': {}, 'entrance': {}, 'pickups': {}}
    well, result = glb(ASSETS / 'models/entrance/vertical_ruin_well.glb')
    position_accessors = [well['accessors'][primitive['attributes']['POSITION']]
                          for mesh in well['meshes'] for primitive in mesh['primitives']]
    assert all(abs(accessor['max'][1]) < .001 and accessor['min'][1] < -.7
               for accessor in position_accessors), 'Well lip must face glTF +Y with the throat below it'
    report['entrance']['well'] = result
    cover, result = glb(ASSETS / 'models/entrance/fractured_well_cover.glb')
    result['fragments'] = sorted(node['name'] for node in cover['nodes'] if 'mesh' in node)
    assert result['fragments'] == [f'CoverFragment_{index}' for index in range(8)]
    report['entrance']['cover'] = result
    presence = ASSETS / 'models/presence'
    if presence.is_dir():
        path = presence / 'trailhead_vault.glb'
        room, binary = read_glb(path)
        room_node = next(n for n in room['nodes'] if n['name'].startswith('Connected limestone vault'))
        edges = Counter()
        roof, throat = -math.inf, math.inf
        for prim in room['meshes'][room_node['mesh']]['primitives']:
            coordinates = accessor_values(room, binary, prim['attributes']['POSITION'])
            indices = [int(v[0]) for v in accessor_values(room, binary, prim['indices'])]
            points = [tuple(round(value, 5) for value in xyz) for xyz in coordinates]
            roof = max(roof, max(p[1] for p in points))
            throat = min(throat, min(p[1] for p in points))
            for i in range(0, len(indices), 3):
                a,b,c = [points[j] for j in indices[i:i+3]]
                for start, end in ((a,b),(b,c),(c,a)):
                    if start != end:
                        edges[tuple(sorted((start,end)))] += 1
        cut = [edge for edge, count in edges.items() if count == 1]
        assert len(cut) == 128 and all(a[1] < -3.45 and b[1] < -3.45 for a,b in cut), 'Unsealed wall or roof edge'
        assert set(edges.values()) <= {1,2} and roof > 5 and throat < -3.55
        report['entrance']['connectedVault'] = {'bytes': path.stat().st_size, 'openEdgesAtThroat': len(cut),
                                                'roofHeightMeters': roof, 'throatMeters': -throat}
        glove_parts = {'Palm','Cuff','Sleeve'} | {f'Finger{i}_{joint}' for i in range(5) for joint in 'AB'}
        report['trackingGloves'] = {}
        for side in ('left','right'):
            doc, stats = glb(presence / f'glove_{side}.glb')
            assert {node['name'] for node in doc['nodes']} == {side.capitalize()+'Glove'+p for p in glove_parts}
            assert len(doc['meshes']) == len(glove_parts)
            assert sum('normalTexture' in material for material in doc['materials']) >= 4
            stats['actuatedParts'] = len(glove_parts)
            report['trackingGloves'][side] = stats
    for path in sorted((ASSETS / 'models/environment').glob('*.glb')):
        document, result = glb(path)
        primitives = [primitive for mesh in document['meshes'] for primitive in mesh['primitives']]
        result['triangles'] = sum(document['accessors'][primitive['indices']]['count'] // 3 for primitive in primitives)
        assert result['triangles'] < 6000, path
        assert all('normalTexture' in material for material in document['materials']
                   if material['name'].endswith('_StonePBR')), path
        report['environment'][path.stem] = result
    assert len(report['environment']) == 8
    # Seasonal Christmas overlay lives outside the eight core biome files so the
    # validated 720 m geological course and its biome count stay untouched.
    report['christmas'] = {}
    for path in sorted((ASSETS / 'models/christmas').glob('*.glb')):
        document, result = glb(path)
        result['triangles'] = sum(document['accessors'][primitive['indices']]['count'] // 3
                                  for mesh in document['meshes'] for primitive in mesh['primitives'])
        # The wall module is instanced twelve times, so it stays in the same
        # budget as the recycled biome modules. The hero tree is a single
        # entrance centrepiece and may carry denser branch/bauble detail.
        triangle_limit = 12000 if path.stem == 'hero_tree' else 6000
        assert result['triangles'] < triangle_limit, path
        assert len(document['materials']) >= 5, path
        assert any('emissiveFactor' in material for material in document['materials']), path
        report['christmas'][path.stem] = result
    assert set(report['christmas']) == {'hero_tree', 'wall_module'}
    shell_path = ASSETS / 'models/environment_shell/continuous_cavern.glb'
    shell, result = glb(shell_path)
    document, binary = read_glb(shell_path)
    primitive = document['meshes'][0]['primitives'][0]
    positions = accessor_values(document, binary, primitive['attributes']['POSITION'])
    normals = accessor_values(document, binary, primitive['attributes']['NORMAL'])
    height = max(position[1] for position in positions) - min(position[1] for position in positions)
    assert abs(height - 24.32) < .0001
    assert document['accessors'][primitive['indices']]['count'] // 3 <= 6000
    boundaries = {}
    for position, normal in zip(positions, normals):
        if abs(abs(position[1]) - height / 2) < .0001:
            key = (round(position[0], 4), round(position[2], 4))
            boundaries.setdefault(key, {})['upper' if position[1] > 0 else 'lower'] = normal
    assert len(boundaries) >= 64
    assert all(set(pair) == {'upper', 'lower'} and sum(a * b for a, b in zip(pair['upper'], pair['lower'])) > .999
               for pair in boundaries.values()), 'Axial shell vertices and normals must match without seams'
    result['axialPeriodMeters'] = height
    result['boundaryPairs'] = len(boundaries)
    report['continuousShell'] = result
    expedition = ASSETS / 'models/expedition'
    if expedition.is_dir():
        shaft_path = expedition / 'stratified_shaft.glb'
        if shaft_path.exists():
            spec = json.loads((expedition / 'strata.json').read_text())
            boundaries = spec['boundaries']
            assert boundaries == [80, 160, 250, 360, 460, 560, 660]
            doc, binary = read_glb(shaft_path)
            assert len(doc['nodes']) == spec['segments'] == 31 and len(doc['materials']) == 1
            profile = (expedition / 'wall_profile.bin').read_bytes()
            magic, spokes, rows, step = struct.unpack_from('<4sIIf', profile)
            assert magic == b'EDW2' and spokes == spec['radialSamples'] and 0 < step < 1
            assert abs((rows - 1) * step - spec['segments'] * spec['metresPerSegment']) < .001
            assert len(profile) == 16 + spokes * rows * 8
            coordinates = struct.unpack_from(f'<{spokes * rows * 2}f', profile, 16)
            def contour_row(j):
                # glTF uses -Blender Y as Z. The UV mapping was authored on the Blender ring.
                return [(coordinates[2*(j*spokes+i)],-coordinates[2*(j*spokes+i)+1],-j*step)
                        for i in range(spokes)]
            expected_uv = [ring_uv(contour_row(j),j*step) for j in range(rows)] if spec.get('wallUV') == 'metric_ring' else None
            checked = set()
            edges = []
            clear = float('inf')
            for i, node in enumerate(doc['nodes']):
                assert node['name'] == f'Stratum_{i:02d}'
                height = spec['metresPerSegment']
                translation = node.get('translation', [0, 0, 0])
                assert abs(translation[1] + height * i) < .0001
                prim, = doc['meshes'][node['mesh']]['primitives']
                source = prim['attributes']
                values = [accessor_values(doc, binary, source[key])
                          for key in ('POSITION','NORMAL','TEXCOORD_0','COLOR_0')]
                top,bottom = {},{}
                for p,n,uv,c in zip(*values):
                    radial = math.hypot(p[0]/7.15, p[2]/7.85)
                    clear = min(clear, radial)
                    depth = -p[1] - translation[1]
                    row = round(depth / step)
                    spoke = round(math.atan2(-p[2], p[0]) * spokes / math.tau) % spokes
                    x,z = coordinates[2*(row*spokes+spoke):2*(row*spokes+spoke)+2]
                    assert abs(depth - row * step) < .0002
                    assert abs(p[0] - x) < .0002 and abs(p[2] - z) < .0002
                    if expected_uv is not None:
                        u,v = expected_uv[row][spoke]
                        allowed = (u,expected_uv[row][-1][0]) if spoke == 0 else (u,)
                        assert min(abs(uv[0]-a) for a in allowed) < .00015 and abs(uv[1]-(1-v)) < .00015
                    checked.add((row, spoke))
                    if abs(p[1]) < .0001 or abs(p[1]+height) < .0001:
                        key = (round(p[0], 4), round(p[2], 4))
                        out = top if abs(p[1]) < .0001 else bottom
                        out.setdefault(key, []).append((n, uv, c))
                assert len(top) == len(bottom) == spec['radialSamples']
                edges.append((top,bottom))
            assert clear > .90, clear
            for (_, above), (below, _) in zip(edges, edges[1:]):
                assert above.keys() == below.keys(), 'Shaft has a physical gap'
                for key in above:
                    for normal, uv, tint in above[key]:
                        assert any(sum(a*b for a,b in zip(normal,n)) > .9999
                                   and max(abs(a-b) for a,b in zip(uv,other_uv)) < .0001 and tint == color
                                   for n,other_uv,color in below[key]), key
            report['stratifiedShaft'] = {'sections': len(edges), 'matchedSeams': len(edges)-1,
                                         'minimumNormalisedRadius': clear, 'bytes': shaft_path.stat().st_size}
            assert len(checked) == spokes * rows
            if expected_uv is not None:
                # Compare the two mappings on the same shipped contour. A
                # direction reversal would flip tangent normal maps in a patch.
                legacy, metric = [], []
                for j in range(0,rows-1,3):
                    a,b=contour_row(j),contour_row(j+1)
                    legacy.extend(r for r,_ in distortion(a,b,legacy_uv(spokes,j*step),legacy_uv(spokes,(j+1)*step)))
                    for ratio,det in distortion(a,b,expected_uv[j],expected_uv[j+1]):
                        assert det > 0, (j,ratio,'folded rock UV')
                        metric.append(ratio)
                def percentile(lists,percent):
                    return [round(sorted(v)[int((len(v)-1)*percent)],3) for v in lists]
                summary={f'p{round(p*100)}LegacyAndMetric':percentile((legacy,metric),p) for p in (.5,.95,.99)}
                assert summary['p95LegacyAndMetric'][1] < .84*summary['p95LegacyAndMetric'][0], summary
                report['stratifiedShaft']['uvAspectRatio'] = summary
            room_profile = {}
            for name, depth in zip(spec['chamberProfiles'], (40,104,175,289,390,482,584,719)):
                row = round(depth / step)
                coords = [coordinates[2*(row*spokes+i):2*(row*spokes+i)+2] for i in range(spokes)]
                plane_area = abs(sum(x*b-z*a for (x,z),(a,b) in zip(coords,coords[1:]+coords[:1]))/2)
                profile_width = max(x for x,z in coords)-min(x for x,z in coords)
                forward = -min(z for x,z in coords)
                assert plane_area > 170 and profile_width > 12.5 and forward > 10.7, (name, plane_area, profile_width, forward)
                room_profile[name] = {'depth':depth, 'sectionAreaM2':round(plane_area,1),
                                      'widthM':round(profile_width,1), 'forwardM':round(forward,1)}
            assert room_profile['terminal chamber']['sectionAreaM2'] > 2.2 * room_profile['karst gallery']['sectionAreaM2']
            report['stratifiedShaft']['roomProfiles'] = room_profile
            report['landingInfrastructure'] = infrastructure_model(expedition / 'landing_infrastructure.glb')
            report['landingInfrastructure']['verifiedWallSamples'] = len(checked)
        manifest = json.loads((expedition / 'manifest.json').read_text())
        assert len(manifest) == 10 and len({item['name'] for item in manifest}) == 10
        source = (ROOT / 'app/src/main/java/com/picoxr/exploredeeper/game/ExpeditionLandmarks.kt').read_text()
        runtime_landmarks = [(name.lower(), float(depth), float(angle))
                             for name, depth, angle in re.findall(r'\b([A-Z_]+)\(([0-9.]+)f, ([0-9.]+)f,', source)]
        assert runtime_landmarks == [(item['name'], item['depth'], item['azimuth']) for item in manifest]
        rooms = expedition / 'chambers'
        assert {p.stem for p in rooms.glob('*.glb')} == {name for name,_,_ in runtime_landmarks if name != 'lantern_ledge'}
        report['chamberInteriors'] = {}
        for part in sorted(rooms.glob('*.glb')):
            room, info = glb(part)
            node, = room['nodes']
            assert node == {'mesh':0,'name':'Room_'+part.stem}
            prims = room['meshes'][0]['primitives']
            assert all('TEXCOORD_1' not in p['attributes'] for p in prims), (part, 'split UV names after mesh join')
            data,binary = read_glb(part)
            for p in prims:
                material=room['materials'][p['material']]
                if 'baseColorTexture' in material.get('pbrMetallicRoughness', {}):
                    uv=accessor_values(data,binary,p['attributes']['TEXCOORD_0'])
                    assert min(max(axis)-min(axis) for axis in zip(*uv)) > .015, (part, material['name'])
            info['triangles'] = sum(room['accessors'][p['indices']]['count']//3 for p in prims)
            assert 800 < info['triangles'] <= 16500, (part.stem,info)
            assert info['bytes'] < 2_700_000 and len(prims) >= (1 if part.stem == 'black_chamber' else 2)
            assert not room.get('extensionsRequired'), part
            if part.stem == 'core':
                locations = [xyz for p in prims for xyz in accessor_values(data,binary,p['attributes']['POSITION'])]
                controller = (ROOT / 'app/src/main/java/com/picoxr/exploredeeper/game/FallingRunController.kt').read_text()
                floor_depth = float(re.search(r'CORE_FLOOR_DEPTH_METERS = (\d+\.\d+)f',controller)[1])
                anchor = next(depth for name,depth,_ in runtime_landmarks if name == 'core')
                floor = [xyz for xyz in locations if abs(xyz[1]+floor_depth-anchor) < .0001]
                assert len(floor) > 92 and min(x[2] for x in floor) < -16
                assert min(x[0] for x in floor) < -11 and max(x[0] for x in floor) > 11
            report['chamberInteriors'][part.stem] = info
        report['expedition'] = {}
        for item in manifest:
            path = expedition / (item['name'] + '.glb')
            data, result = glb(path)
            assert len(data['nodes']) == len(data['meshes']) == 1, (path, 'Export leaked lighting or review geometry')
            assert not data.get('cameras') and not data.get('extensionsRequired'), path
            assert any('normalTexture' in m for m in data['materials']), path
            assert all('alphaMode' not in m or m['alphaMode'] == 'OPAQUE' for m in data['materials']), path
            primitives = data['meshes'][0]['primitives']
            result['triangles'] = sum(data['accessors'][p['indices']]['count'] // 3 for p in primitives)
            assert result['triangles'] == item['triangles'] <= 9000, path
            assert result['bytes'] < 2_700_000, path
            bounds = [data['accessors'][p['attributes']['POSITION']] for p in primitives]
            assert min(b['min'][2] for b in bounds) <= -.25, (path, 'No embedded backing')
            assert max(b['max'][2] for b in bounds) < 2.0, (path, 'Wall detail reaches into the play lane')
            report['expedition'][item['name']] = result
        shell_doc, binary = read_glb(expedition / 'expedition_cavern.glb')
        surface = shell_doc['meshes'][0]['primitives'][0]
        assert shell_doc['accessors'][surface['indices']]['count'] // 3 < 6000
        positions = accessor_values(shell_doc, binary, surface['attributes']['POSITION'])
        normals = accessor_values(shell_doc, binary, surface['attributes']['NORMAL'])
        seams = {}
        for p, n in zip(positions, normals):
            radial = math.hypot(p[0] / 7.15, p[2] / 7.85)
            assert .92 <= radial <= 1.08, 'Wall relief exceeds the playable envelope'
            if abs(abs(p[1]) - 12.16) < .0001:
                seams.setdefault((round(p[0], 4), round(p[2], 4)), {})[p[1] > 0] = n
        assert len(seams) == 64 and all(len(v) == 2 and sum(a * b for a, b in zip(v[True], v[False])) > .999
                                       for v in seams.values()), 'Expedition shell visible seams'
    vault, result = glb(ASSETS / 'models/environment_shell/cavern_vault.glb')
    primitive = vault['meshes'][0]['primitives'][0]
    bounds = vault['accessors'][primitive['attributes']['POSITION']]
    assert bounds['min'][1] > 4.5 and bounds['max'][1] > 9
    assert bounds['min'][0] < -8 and bounds['max'][0] > 8
    assert result['bytes'] < 700_000 and vault['accessors'][primitive['indices']]['count'] < 7200
    assert all('normalTexture' in material for material in vault['materials'])
    report['vault'] = result
    trap, result = glb(ASSETS / 'models/hazards/spike_trap.glb')
    bounds = [trap['accessors'][primitive['attributes']['POSITION']]
              for mesh in trap['meshes'] for primitive in mesh['primitives']]
    assert min(bound['min'][0] for bound in bounds) >= -.5 and max(bound['max'][0] for bound in bounds) <= .5
    assert abs(min(bound['min'][1] for bound in bounds) + .8) < .001
    assert max(bound['max'][1] for bound in bounds) < .5
    assert result['bytes'] < 400_000 and any('normalTexture' in material for material in trap['materials'])
    report['spikeTrap'] = result
    for path in sorted((ASSETS / 'models/pickups').glob('*.glb')):
        document, result = glb(path)
        result['triangles'] = sum(document['accessors'][primitive['indices']]['count'] // 3
                                  for mesh in document['meshes'] for primitive in mesh['primitives'])
        assert result['bytes'] < 400_000 and result['triangles'] < 5000, path
        assert path.stem == 'gold_coin' or any('normalTexture' in material for material in document['materials']), path
        report['pickups'][path.stem] = result
    assert set(report['pickups']) == {'energy_cell', 'shield', 'time_slow', 'air_dash', 'safety_rope', 'abyss_shard', 'gold_coin'}
    avatar, result = glb(ASSETS / 'models/player/third_person_explorer_skinned.glb')
    result['bones'] = len(avatar['skins'][0]['joints'])
    result['clips'] = sorted(animation['name'] for animation in avatar['animations'])
    assert result['bones'] == 17
    assert result['clips'] == sorted(['IDLE', 'RUN', 'JUMP_START', 'FALL_LOOP', 'LAND', 'HIT', 'DEATH', 'ROCKET_DIVE'])
    document, binary = read_glb(ASSETS / 'models/player/third_person_explorer_skinned.glb')
    weights = [weight for mesh in document['meshes'] for primitive in mesh['primitives']
               for weight in accessor_values(document, binary, primitive['attributes']['WEIGHTS_0'])]
    assert all(abs(sum(weight) - 1) < .001 and all(value >= 0 for value in weight) for weight in weights)
    result['weightedExportVertices'] = len(weights)
    result['clipDurations'] = {}
    for animation in document['animations']:
        names = {document['nodes'][channel['target']['node']]['name'] for channel in animation['channels']}
        assert {'LeftUpperArm', 'RightUpperArm', 'LeftForearm', 'RightForearm', 'LeftHand', 'RightHand'} <= names
        result['clipDurations'][animation['name']] = max(
            values[0] for sampler in animation['samplers']
            for values in accessor_values(document, binary, sampler['input']))
    report['avatar'] = result
    equipment, result = glb(ASSETS / 'models/player/rocket_equipment.glb')
    assert result['bytes'] < 400_000
    assert any('normalTexture' in material for material in equipment['materials'])
    assert sum(1 for node in equipment['nodes'] if node.get('name', '').startswith('UpwardDiveNozzle')) == 2
    report['rocketEquipment'] = result
    for path in sorted((ASSETS / 'audio').glob('*.wav')):
        with wave.open(str(path)) as audio:
            # The early theme loops were authored at 44.1 kHz; newer feedback
            # and the Christmas loop are 48 kHz. Both are mono 16-bit.
            assert audio.getframerate() in (44100, 48000) and audio.getsampwidth() == 2 \
                and audio.getnchannels() == 1, path
            count = audio.getnframes()
            samples = struct.unpack(f'<{count}h', audio.readframes(count))
        peak = max(abs(sample) for sample in samples)
        # 48 kHz assets (including the Christmas loop) are authored with silent
        # loop boundaries. The older 44.1 kHz one-shots predate that rule.
        edge_limit = 50 if audio.getframerate() == 48000 else 32767
        assert peak < 32767 and abs(samples[0]) < edge_limit and abs(samples[-1]) < edge_limit, path
        report['audio'][path.stem] = {'duration': count / audio.getframerate(),
                                    'rate': audio.getframerate(), 'peak': peak / 32768,
                                    'clippedSamples': sum(abs(sample) == 32767 for sample in samples)}
    output = ROOT / '.scratch/game-content-validation.json'
    output.parent.mkdir(exist_ok=True)
    output.write_text(json.dumps(report, indent=2))
    print(f'PASS: vertical well / 8 cover fragments, {len(report["environment"])} environment modules, '
          f'{len(report["christmas"])} Christmas overlay assets, '
          f'{len(report["pickups"])} PBR pickups, 17 bones / 8 weighted clips, {len(report["audio"])} WAVs; {output}')


if __name__ == '__main__':
    main()
