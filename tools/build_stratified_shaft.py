"""Build the full inward 720 m shaft with matching position, normals, UV and color at every edge.

Blender -b -t 8 --python-exit-code 17 -P tools/build_stratified_shaft.py -- --render
"""
from pathlib import Path
import json
import math
import sys

import bpy
from mathutils import Matrix, Vector

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_geological_expedition import ASSET, ART, OPT, ROCK, PARTS, area, box, camera_at, make_mesh, surface, texture
from chamber_geometry import BOUNDARIES, COUNT, HALF, PROFILES, ROWS, RX, RZ, SIDES, SIZE, band, contour, mineral_vein, mix, write_wall_profile
from chamber_uv import ring_uv

# Linear diffuse modulation. Textured base and normals are shared across the whole asset.
PALETTES = ((.78,.70,.54),(.55,.72,.82),(.75,.58,.41),(.51,.37,.31),
            (.73,.72,.65),(.59,.66,.54),(.43,.51,.62),(.34,.39,.48))
LIGHTS = ((.98,.81,.62),(.53,.76,1),(.96,.67,.44),(1,.42,.18),
          (.67,.76,.88),(.72,.87,.67),(.54,.70,.88),(.64,.68,.84))
PASSAGES = ('limestone', 'ice', 'mine', 'basalt', 'fault', 'ruins', 'conduit', 'deep')
OUT = ASSET / 'models/expedition'
REVIEW = ART / 'strata-review'


def point(a,d):
    return Vector(contour(a,d))


def draw_color(a,d,radius):
    one,two,k=band(d)
    veining=.79+.16*math.sin(d*.21+4.3*math.sin(a))+.09*math.cos(d*.83-9*a)
    quartz,shattered=mineral_vein(a,d,radius)
    trace=(.65+.19*math.cos(3.4*radius+2.8*d))*quartz
    return (*[mix(mix(x,y,k)*veining*(1-.17*shattered),m,trace)
              for x,y,m in zip(PALETTES[one],PALETTES[two],(.985,.970,.915))],1)


def section(group, index, material):
    verts=[];faces=[];normals=[];colors=[]
    for row in range(ROWS+1):
        d=(index*ROWS+row)*SIZE/ROWS
        for side in range(SIDES):
            a=side*math.tau/SIDES
            v=point(a,d)
            tang=point(a+.001,d)-point(a-.001,d)
            axial=point(a,d+.015)-point(a,d-.015)
            verts.append(v-Vector((0,0,-index*SIZE)))
            normals.append(tang.cross(axial).normalized())
            colors.append(draw_color(a,d,math.hypot(v.x,v.y)))
            if row<ROWS:
                first=row*SIDES+side
                next_=row*SIDES+(side+1)%SIDES
                faces.append((first,next_,next_+SIDES,first+SIDES))
    obj=make_mesh(group,f'Stratum_{index:02d}',verts,faces,material,True)
    obj.location.z=-index*SIZE
    layers=obj.data.color_attributes
    tint=layers.new(name='Stratum tint',type='FLOAT_COLOR',domain='POINT')
    for i,c in enumerate(colors):
        tint.data[i].color=c
    layers.active_color=tint
    uv=obj.data.uv_layers.new(name='Rock surface')
    uv_rows = [
        ring_uv(verts[row*SIDES:(row+1)*SIDES], (index*ROWS+row)*SIZE/ROWS)
        for row in range(ROWS+1)
    ]
    for poly in obj.data.polygons:
        row,col=divmod(poly.index,SIDES)
        for i,(r,c) in zip(poly.loop_indices,((row,col),(row,col+1),(row+1,col+1),(row+1,col))):
            uv.data[i].uv=uv_rows[r][c]
    obj.data.normals_split_custom_set_from_vertices(normals)
    return obj


def configure(scene):
    scene.render.engine='CYCLES'
    scene.cycles.samples=18
    scene.cycles.use_denoising=True
    scene.cycles.max_bounces=5
    scene.cycles.volume_bounces=1
    scene.world=bpy.data.worlds.new('Underground bounce')
    scene.world.use_nodes=True
    scene.world.node_tree.nodes.get('Background').inputs['Strength'].default_value=.023
    scene.render.resolution_x=810
    scene.render.resolution_y=456
    scene.render.resolution_percentage=100
    scene.render.image_settings.file_format='PNG'
    scene.view_settings.view_transform='AgX'


def optical(scene):
    group=bpy.data.collections.new('Offline boundary lens study')
    scene.collection.children.link(group)
    mist=bpy.data.materials.new('Scattered cave air')
    mist.use_nodes=True
    n,l=mist.node_tree.nodes,mist.node_tree.links
    n.clear()
    v=n.new('ShaderNodeVolumePrincipled')
    v.inputs['Density'].default_value=.0024
    v.inputs['Anisotropy'].default_value=.27
    l.new(v.outputs['Volume'],n.new('ShaderNodeOutputMaterial').inputs['Volume'])
    box(group,'Bounded scattering volume',(0,0,-365),(22,22,724),mist,0)
    for i,b in enumerate(BOUNDARIES):
        area(group,'Upper wall bounce',(1.9,-1.9,-b+6),(6.1,2,-b-2),610,LIGHTS[i],2.8)
        area(group,'Lower wall bounce',(-2.4,.9,-b-6),(-3.6,6.0,-b-12),795,LIGHTS[i+1],2.7)
        area(group,'Indirect reflection',(1.5,2.3,-b+2),(-6,4,-b-4),255,(.78,.81,.89),3.0)
        # A physical shallow puddle in a rocky ledge: reviewed offline, not exported.
        if i in (0,3):
            wet=surface('Polished erosion ledge',(.14,.16,.153),.35,
                        maps=(texture(f'{ROCK}_Color.jpg','shell'),ROCK),normal_scale=.63)
            # Use the exact computed wall radius at this depth: the ledge is a
            # ledge only if its back penetrates the wall and it has a rock underside.
            wall=point(math.pi,b+2.15).x
            bed=[]
            for row in range(2):
                for k in range(60):
                    a=k*math.tau/60
                    size=(.79,1)[row]
                    bed.append((wall+.12+size*(1.04+.12*math.sin(5*a))*math.cos(a),
                        size*(1.41+.14*math.sin(3*a))*math.sin(a),-b-2.15-(1-row)*.58))
            faces=[tuple(reversed(range(60))),tuple(range(60,120))]
            for k in range(60):
                j=(k+1)%60
                faces.append((k,j,j+60,k+60))
            make_mesh(group,'Groundwater shelf bonded to the rock',bed,faces,wet,
                      uv=[((x+.29*z)*.54,y*.54) for x,y,z in bed])
            liquid=surface('Water with Fresnel and refraction',(.12,.19,.19),.09)
            bs=liquid.node_tree.nodes.get('Principled BSDF')
            bs.inputs['Transmission Weight'].default_value=1
            bs.inputs['IOR'].default_value=1.333
            pool=[(wall+.59+(.43+.042*math.sin(k*.94))*math.cos(k*math.tau/48),
                    (.99+.13*math.sin(k*.72))*math.sin(k*math.tau/48),-b-2.12) for k in range(48)]
            make_mesh(group,'Shallow water over stone',pool,[tuple(range(len(pool)))],liquid)
    return group


def integrate_landmarks_and_tint(scene, rock, runtime):
    # Offline multiplies the same vertex factor that glTF applies on device.
    review_material=rock.copy()
    n,l=review_material.node_tree.nodes,review_material.node_tree.links
    bs=n.get('Principled BSDF')
    previous=bs.inputs['Base Color'].links[0].from_socket
    multiply=n.new('ShaderNodeMixRGB')
    multiply.blend_type='MULTIPLY'
    multiply.inputs[0].default_value=1
    color=n.new('ShaderNodeVertexColor')
    color.layer_name='Stratum tint'
    l.new(previous,multiply.inputs[1])
    l.new(color.outputs['Color'],multiply.inputs[2])
    l.new(multiply.outputs['Color'],bs.inputs['Base Color'])
    for obj in runtime.objects:
        obj.data.materials[0]=review_material
    for name,_,depth,azimuth,_ in PARTS:
        before=set(scene.objects)
        interior = OUT/'chambers'/f'{name}.glb'
        if interior.is_file():
            bpy.ops.import_scene.gltf(filepath=str(interior))
            for obj in set(scene.objects)-before:
                if obj.parent in before or obj.parent is None:
                    obj.location.z -= depth
            continue
        bpy.ops.import_scene.gltf(filepath=str(OUT/f'{name}.glb'))
        imported=set(scene.objects)-before
        a=math.radians(azimuth)
        x,z=math.sin(a),math.cos(a)
        yaw=math.atan2(-x/RX,-z/RZ)
        placement=Matrix.Translation((RX*x,-RZ*z,-depth)) @ Matrix.Rotation(yaw,4,'Z')
        for obj in imported:
            if obj.parent not in imported:
                obj.matrix_world=placement @ obj.matrix_world


def main():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    for d in (OUT,OPT,REVIEW):
        d.mkdir(parents=True,exist_ok=True)
    scene=bpy.context.scene
    scene.name='Connected expedition shaft • 0–754 m'
    runtime=bpy.data.collections.new('Printable rock sections')
    scene.collection.children.link(runtime)
    from chamber_materials import substrate
    rock=substrate()
    for i in range(COUNT):
        section(runtime,i,rock)
    for o in runtime.objects:
        o.select_set(True)
    bpy.context.view_layer.objects.active=next(iter(runtime.objects))
    if not {'--review-only','--wet-review','--save-only'} & set(sys.argv):
        bpy.ops.export_scene.gltf(filepath=str(OUT/'stratified_shaft.glb'),export_format='GLB',
            use_selection=True,use_active_scene=True,collection=runtime.name,export_animations=False,
            export_image_format='JPEG',export_vertex_color='ACTIVE')
        (OUT/'strata.json').write_text(json.dumps({'segments':COUNT,'metresPerSegment':SIZE,
            'boundaries':BOUNDARIES,'transitionHalfWidths':HALF,'radialSamples':SIDES,
            'rowsPerSegment':ROWS,'chamberProfiles':PROFILES,'wallUV':'metric_ring'},indent=2))
        write_wall_profile(OUT/'wall_profile.bin')
    if '--export-only' in sys.argv:
        return
    configure(scene)
    group=optical(scene)
    integrate_landmarks_and_tint(scene,rock,runtime)
    shots=[]
    for i,b in enumerate(BOUNDARIES):
        for name,loc,target in (
            ('approach',(1.6,-2.3,-b+7),(-2.25,5.1,-b-8.0)),
            ('crossing',(-1.9,-2.25,-b),(-3.8,5.1,-b-7.6)),
            ('look-back',(.6,1.6,-b-6),(5.2,-4,-b+2.8)),
        ):
            camera=camera_at(group,f'{b} m {name}',loc,target,23)
            shots.append((camera,f'{b:03d}-{PASSAGES[i]}-{PASSAGES[i+1]}-{name}.png'))
    scene.camera=shots[0][0]
    bpy.ops.file.pack_all()
    bpy.context.preferences.filepaths.save_version=0
    bpy.ops.wm.save_as_mainfile(filepath=str(ART/'continuous-strata.blend'),compress=True)
    if '--render' in sys.argv or '--review-only' in sys.argv or '--wet-review' in sys.argv:
        for camera,name in shots:
            if '--wet-review' in sys.argv and not name.startswith(('080-','360-')):
                continue
            scene.camera=camera
            scene.render.filepath=str(REVIEW/name)
            bpy.ops.render.render(write_still=True)
    print(f'Exported {COUNT} connected circumferential sections; {len(shots)} transition views configured.')


if __name__=='__main__':
    main()
