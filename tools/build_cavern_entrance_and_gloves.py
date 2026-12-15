"""Build the playable vault and left/right physical-scale glove meshes in Blender.

Runtime assets use standard opaque glTF PBR. Offline inspection lights, cameras,
glass and light scattering are created only after the runtime meshes export.
Blender +Z maps to glTF +Y; the glove palm points down glTF -Z.
"""
import json
import math
import random
import sys
from pathlib import Path

import bpy
import numpy as np
from mathutils import Matrix, Vector
from mathutils.noise import noise_vector

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_geological_expedition import (
    ASSET, ART, OPT, ROCK, area, box, camera_at, lan, make_mesh, surface, texture,
)

OUT = ASSET / 'models/presence'
REVIEW = ART / 'presence-review'


def export(path, group):
    bpy.ops.object.select_all(action='DESELECT')
    for obj in group.objects:
        obj.select_set(True)
    bpy.context.view_layer.objects.active = next(iter(group.objects))
    bpy.ops.export_scene.gltf(filepath=str(path), export_format='GLB', use_selection=True,
        use_active_scene=True, collection=group.name, export_animations=False,
        export_image_format='JPEG', export_jpeg_quality=87)


def vault(group, rock, wet, cap):
    """One connected surface, from crown to irregular walls to the recessed well throat."""
    segments = 128
    # (ellipse radii X/Y, height, offset X/Y, relief budget).
    # Traverse outward over the roof, down the walls, then across the floor towards the cut.
    controls = [
        (.28,.26,5.43,.62,-.18,.01), (1.5,1.4,5.39,.66,-.20,.13),
        (3.4,3.1,5.10,.62,-.20,.35), (5.5,5.0,4.72,.58,-.18,.59),
        (7.3,6.4,3.57,.45,-.17,.66), (8.05,7.1,2.29,.42,-.13,.62),
        (8.33,7.34,1.01,.35,-.10,.51), (8.15,7.18,.14,.27,-.07,.38),
        (7.56,6.65,-.22,.10,-.06,.18), (6.64,5.86,-.14,.04,-.02,.12),
        (5.56,4.92,-.095,.02,0,.10), (4.50,4.08,-.09,.00,0,.09),
        (3.44,3.14,-.075,0,0,.065), (2.32,2.23,-.065,0,0,.046),
        (1.64,1.60,-.10,0,0,.028), (1.22,1.22,-.15,0,0,.02),
        (1.18,1.18,-.47,0,0,.023), (1.25,1.24,-1.19,0,0,.054),
        (1.36,1.35,-2.12,0,0,.086), (1.58,1.52,-2.65,0,0,.12),
        (2.22,2.05,-2.93,0,0,.12), (3.30,2.95,-3.22,0,0,.16),
        (4.76,4.35,-3.44,0,0,.18), (6.18,6.45,-3.58,0,0,.13),
        (7.60,8.10,-3.69,0,0,.08),
    ]
    def lerp3(a,b,t):
        return a+(b-a)*t
    profile = []
    for i, (a,b) in enumerate(zip(controls, controls[1:])):
        step_count = 3 if i < 9 else 2
        for k in range(step_count):
            profile.append(tuple(lerp3(x,y,k/step_count) for x,y in zip(a,b)))
    profile.append(controls[-1])
    vertices, faces, row_uv, mats = [], [], [], []
    last, v = None, 0
    for row, (rx,ry,z,cx,cy,amp) in enumerate(profile):
        if last:
            v += math.hypot((rx+ry-last[0]-last[1])*.5,z-last[2])
        last = rx,ry,z
        row_uv.append(v)
        for col in range(segments):
            a = math.tau*col/segments
            deformed = a + .055 * math.sin(3*a+z*.51)
            x = math.cos(deformed)*rx
            y = math.sin(deformed)*ry
            n = noise_vector(Vector((x*.83,y*.83,z*1.31)))
            grain = math.sin(6.5*z+.89*x+.66*y + .8*math.sin(a*3+.33*z))
            sides = .56*math.sin(4*a+.43*z) + .29*math.cos(7*a-.70*z) + .26*grain + n.x*.38
            roof = .52*math.sin(5*a+.42*rx) + .25*math.sin(8*a+rx*1.3) + n.y*.64
            radial = amp * sides
            if row <= 14:
                radial *= .4
            height = z + amp * roof * (.81 if row < 16 else .43 if row < 26 else .34)
            if row < 18:
                falloff = min(1, rx*.72) * (1 if row < 13 else (18-row)/5)
                seam = math.tanh(math.sin(.51*x+.82*y+.37)*3)
                height += falloff * (-.30*seam + .13*math.sin(1.37*x-.24*y) + .26*n.z)
            vertices.append((cx+x+radial*math.cos(deformed), cy+y+radial*math.sin(deformed), height))
    for row in range(len(profile)-1):
        for col in range(segments):
            a = row*segments+col
            b = row*segments+(col+1)%segments
            faces.append((a,b,b+segments,a+segments))
            mats.append(1 if profile[row][2] < .55 and (row > 38 or math.sin(col*.11)>0) else 0)
    center = len(vertices)
    vertices.append((.62,-.18,5.43))
    for col in range(segments):
        faces.append((center,(col+1)%segments,col))
        mats.append(0)
    obj = make_mesh(group,'Connected limestone vault and annular well throat',vertices,faces,rock,True)
    obj.data.materials.append(wet)
    uv = obj.data.uv_layers.new(name='Rock scale metres')
    for poly in obj.data.polygons:
        poly.material_index = mats[poly.index]
        row = poly.index // segments
        col = poly.index % segments
        if poly.loop_total == 4 and 15 <= row < 24:
            corners = ((row,col),(row,col+1),(row+1,col+1),(row+1,col))
            for i,(r,k) in zip(poly.loop_indices,corners):
                uv.data[i].uv = (k*17/segments, row_uv[r]*.51)
        else:
            for i in poly.loop_indices:
                x,y,z = vertices[obj.data.loops[i].vertex_index]
                uv.data[i].uv = ((.93*x+.35*y+.24*z)*.46,(-.35*x+.93*y+.37*z)*.46)
    # A masonry curb has interlocked segments at the lip, not a torus or suspended trim.
    for i in range(28):
        t = (i+.5) * math.tau/28
        inset = 1.29 + .024 * math.sin(t*6)
        stone = box(group,'Keyed limestone well curb',
            (inset*math.cos(t), inset*math.sin(t),-.024 + .024*math.sin(t*7)),
            (.30,.35,.19+.04*math.sin(t*8)),cap,.045)
        stone.rotation_euler[2] = t
    return obj


def field_png(name, rgb, seed, leather=False, normal=False):
    rnd = np.random.default_rng(seed)
    size=384
    y,x=np.mgrid[:size,:size]
    if leather:
        base=.76+.12*rnd.random((size,size))+.07*np.sin((x+y*.21)*.37)*np.cos(y*.27)
    else:
        base=.70+.21*(.5+.5*np.sin(x*math.tau/7)*np.cos(y*math.tau/5))+.07*rnd.random((size,size))
    img=bpy.data.images.new(name,width=size,height=size,alpha=False)
    pixels=np.ones((size,size,4),dtype=np.float32)
    if normal:
        dy,dx=np.gradient(base)
        nx,ny=-dx*1.08,-dy*1.08
        norm=np.sqrt(nx*nx+ny*ny+1)
        pixels[:,:,:3]=np.stack((nx/norm, ny/norm, 1/norm),axis=-1)*.5+.5
        img.colorspace_settings.name='Non-Color'
    else:
        pixels[:,:,:3]=base[:,:,None]*np.asarray(rgb)[None,None,:]
    img.pixels.foreach_set(pixels.ravel())
    img.file_format='PNG'
    target=OPT/f'{name}.png'
    img.filepath_raw=str(target)
    img.save()
    return img


def glove_materials():
    def glove(name, color, roughness, seed, leather=False):
        material=surface(name,color,roughness)
        n=material.node_tree.nodes
        t=n.new('ShaderNodeTexImage')
        t.image=field_png(name,color,seed,leather)
        material.node_tree.links.new(t.outputs['Color'],n.get('Principled BSDF').inputs['Base Color'])
        micro=n.new('ShaderNodeTexImage')
        micro.image=field_png(name+' relief',color,seed,leather,True)
        normal=n.new('ShaderNodeNormalMap')
        normal.inputs['Strength'].default_value=.34 if leather else .47
        material.node_tree.links.new(micro.outputs['Color'],normal.inputs['Color'])
        material.node_tree.links.new(normal.outputs['Normal'],n.get('Principled BSDF').inputs['Normal'])
        return material
    return {
        'canvas': glove('Petrol expedition canvas',(.14,.23,.238),.83,102),
        'leather': glove('Grained umber leather',(.265,.164,.109),.64,208,True),
        'rubber': glove('Palm silicone grip',(.122,.114,.1),.72,306,True),
        'pads': glove('Burnished knuckle padding',(.365,.265,.182),.54,307,True),
        'thread': surface('Waxed seam thread',(.218,.147,.084),.93),
        'brass': surface('Oxidised buckle and rivets',(.31,.22,.113),.37,.77),
    }


def shaped(group,name,profiles,mat,segments=18,axis='Z',hand_sign=1):
    """Profiles store (longitudinal, radii across/thickness, sideways drift)."""
    vertices=[]; uv=[]; faces=[]
    for j,(long,w,t,shift) in enumerate(profiles):
        for i in range(segments):
            a=math.tau*i/segments
            # Cross-section is flattened where leather rests against bones.
            c,s=math.cos(a),math.sin(a)
            x=math.copysign(abs(c)**.72,c)*w+shift*hand_sign
            d=math.copysign(abs(s)**.77,s)*t*(1+.045*math.sin(j*.61+4*a))
            vertices.append((x,long,d) if axis=='Y' else (x,-d,long))
            uv.append((i/segments,j/(len(profiles)-1)))
    for j in range(len(profiles)-1):
        for i in range(segments):
            a=j*segments+i; b=j*segments+(i+1)%segments
            faces.append((a,b,b+segments,a+segments))
    faces.append(tuple(reversed(range(segments))))
    faces.append(tuple(range(len(vertices)-segments,len(vertices))))
    faces=[tuple(reversed(f)) for f in faces]
    return make_mesh(group,name,vertices,faces,mat,True,uv)


def detail(group, name, at, size, mat, flatten=1):
    bpy.ops.mesh.primitive_uv_sphere_add(segments=18, ring_count=10, radius=1, location=at)
    obj=bpy.context.object
    for c in list(obj.users_collection):
        c.objects.unlink(obj)
    group.objects.link(obj)
    obj.name=name
    for v in obj.data.vertices:
        v.co.x*=size[0];v.co.y*=size[1];v.co.z*=size[2]
        if v.co.z < 0:
            v.co.z*=flatten
    obj.data.materials.append(mat)
    for f in obj.data.polygons:
        f.use_smooth=True
    return obj


def merge_part(group, start, name):
    objects=list(group.objects)[start:]
    bpy.ops.object.select_all(action='DESELECT')
    for o in objects:
        o.select_set(True)
    bpy.context.view_layer.objects.active=objects[0]
    bpy.ops.object.join()
    obj=bpy.context.object
    obj.name=name
    return obj


def segment_mesh(group,name,m,index=-1,tip=False):
    start=len(group.objects)
    if index < 0:
        cuff=index==-2
        mat=m['leather'] if cuff else m['canvas']
        widths=(.47,.49,.47,.46,.47,.46) if cuff else (.48,.50,.45,.40,.36,.32)
        shaped(group,name,[(z,w,w*.84,0) for z,w in zip((-.53,-.41,-.15,.15,.36,.54),widths)],mat)
        for z in ((-.34,.31) if cuff else (-.29,-.04,.21,.40)):
            scale=.98 if cuff else 1-(z+.5)*.27
            shaped(group,'Folded fabric hem',[(z-.025,.45*scale,.39*scale,0),(z,.50*scale,.43*scale,0),
                                              (z+.023,.45*scale,.39*scale,0)],
                   m['thread'] if cuff else m['canvas'],14)
        if cuff:
            box(group,'Adjuster buckle',(0,-.435,.07),(.28,.125,.37),m['brass'],.025)
            box(group,'Leather under buckle',(0,-.509,.07),(.18,.028,.25),m['leather'],.006)
        else:
            for x in (-.22,.22):
                for z in (-.39,-.21,-.03,.15,.33):
                    box(group,'Sleeve top stitching',(x,-.427+z*.18,z),(.025,.018,.11),m['thread'],0)
    else:
        rows=[(-.65,.36,.37,0),(-.49,.48,.45,0),(-.22,.50,.46,.017),
              (.13,.47,.43,.025),(.43,.42,.37,.037),(.57,.32,.27,.038)]
        if tip:
            rows[-2:]=[(.38,.37,.33,.025),(.59,.25,.25,.018),(.655,.08,.11,0)]
        shaped(group,name,rows,m['leather'],14)
        detail(group,'Finger dorsal shaped pad',(0,-.414,.05),(.31,.09,.34 if not tip else .29),m['pads'])
        detail(group,'Finger tactile panel',(0,.394,.12),(.24,.06,.32),m['rubber'])
        for z in (-.29,-.14):
            box(group,'Flexion seam',(0,-.468,z),(.47,.026,.035),m['thread'],0)
    return merge_part(group,start,name)


def glove(group,sign,m):
    start=len(group.objects)
    shaped(group,'Palm full grain body',[(-.514,.29,.33,-.025),(-.38,.34,.40,-.02),
          (-.14,.45,.49,.03),(.08,.49,.49,.018),(.26,.47,.43,-.01),
          (.47,.45,.30,-.03),(.514,.399,.27,-.035)],m['leather'],20,'Y',sign)
    detail(group,'Thenar thumb web',(sign*.40,-.06,-.065),(.218,.266,.34),m['leather'])
    detail(group,'Heel reinforced pad',(0,-.26,-.377),(.28,.177,.117),m['rubber'])
    detail(group,'Split tactile palm patch',(sign*.13,.14,-.444),(.25,.184,.087),m['rubber'])
    for i in range(4):
        x=(i-1.5)*.216
        detail(group,'Scalloped knuckle reinforcement',(x,.347-i*.022,.310),
            (.103,.15,.108),m['pads'],.35)
    for i in range(2):
        detail(group,'Segmented dorsal reinforcement',((i-.5)*.30,-.035,.429),
            (.176,.262,.083),m['canvas'],.55)
    for side in (-1,1):
        for y in (-.26,-.17,-.08,.01,.10,.19):
            x=side*(.29+(.07 if y>.02 else 0))
            stitch=box(group,'Double top stitched wax thread',(x,y,.482-abs(x)*.23),(.021,.049,.019),m['thread'],0)
            stitch.rotation_euler[2]=side*.21
    for x in (-.13,0,.13):
        box(group,'Tactile palm ridges',(x,.11,-.527),(.037,.19,.018),m['pads'],.007)
    merge_part(group,start,'GlovePalm')
    segment_mesh(group,'GloveSleeve',m)
    segment_mesh(group,'GloveCuff',m,-2)
    for index in range(5):
        segment_mesh(group,f'GloveFinger{index}_A',m,index)
        segment_mesh(group,f'GloveFinger{index}_B',m,index,True)


def render(scene,camera,file):
    scene.camera=camera
    scene.render.filepath=str(REVIEW/file)
    bpy.ops.render.render(write_still=True)


def render_options(scene):
    scene.render.engine='CYCLES'
    scene.cycles.samples=18
    scene.cycles.use_denoising=True
    scene.cycles.max_bounces=5
    scene.world=bpy.data.worlds.new('Low fill')
    scene.world.use_nodes=True
    scene.world.node_tree.nodes.get('Background').inputs['Strength'].default_value=.075
    scene.render.resolution_x,scene.render.resolution_y=960,540
    scene.render.resolution_percentage=100
    scene.render.image_settings.file_format='PNG'
    scene.view_settings.view_transform='AgX'


def glove_review(scene,group,name,sign):
    single={o.name.removeprefix(name.capitalize()):o for o in group.objects}
    palm=single['GlovePalm'];palm.scale=(.085,.108,.037)
    wrist=Vector((sign*.007,-.057,-.008))
    end=Vector((sign*.016,-.33,-.125))
    def bone(name,a,b,w,d):
        obj=single[name];obj.location=(a+b)*.5
        obj.rotation_mode='QUATERNION'
        obj.rotation_quaternion=(b-a).to_track_quat('Z','Y')
        obj.scale=(w,d,(b-a).length)
    bone('GloveSleeve',end,wrist,.087,.086)
    bone('GloveCuff',wrist.lerp(end,.13),wrist,.091,.089)
    for i in range(5):
        x=sign*(.035 if i==0 else .027-(i-1)*.017)
        a=Vector((x,.024 if i==0 else .044,-.002))
        b=Vector((x+(sign*.017 if i==0 else 0),a.y+(.025 if i==0 else .034),-.009))
        c=Vector((b.x,b.y+(.022 if i==0 else .026),-.020 if i<2 else -.017))
        bone(f'GloveFinger{i}_A',a,b,.022 if i==0 else .019,.020)
        bone(f'GloveFinger{i}_B',b,c,.020 if i==0 else .018,.017)
    render_options(scene)
    area(scene.collection,'Glove inspection key',(-.27,.23,.36),(0,-.03,0),7,(1,.79,.56),.34)
    area(scene.collection,'Glove inspection fill',(.14,-.24,.24),(0,-.03,0),4,(.68,.82,1),.33)
    area(scene.collection,'Palm grazing light',(.16,.12,-.27),(0,-.05,0),3,(1,.87,.67),.32)
    views=[camera_at(scene.collection,'Dorsal tracking pose',(.25,-.27,.37),(0,-.084,-.03),56),
           camera_at(scene.collection,'Palm pads',(-.22,.09,-.39),(0,-.065,-.03),54)]
    scene.camera=views[0]
    return views


def main():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    for path in (OUT,OPT,REVIEW):path.mkdir(parents=True,exist_ok=True)
    stage=bpy.context.scene;stage.name='Trailhead • connected rock interior'
    group=bpy.data.collections.new('Playable connected chamber');stage.collection.children.link(group)
    rock=surface('Moist limestone',(.39,.36,.31),.87,maps=(texture(f'{ROCK}_Color.jpg','shell'),ROCK),normal_scale=.82)
    wet=surface('Groundwater polished limestone',(.29,.28,.24),.43,
                maps=(texture(f'{ROCK}_Color.jpg','shell'),ROCK),normal_scale=.69)
    cap=surface('Worn hand cut limestone curb',(.36,.31,.25),.76,
                maps=(texture(f'{ROCK}_Color.jpg','shell'),ROCK),normal_scale=.66)
    iron=surface('Iron lantern mount',(.17,.133,.095),.51,.68)
    glass=surface('Lamplight amber lens',(.92,.46,.11),.39,emission=2.5)
    chamber=vault(group,rock,wet,cap)
    for degrees in (27,154):
        angle=math.radians(degrees)
        rim=max((v.co for v in chamber.data.vertices if 1.6 < v.co.z < 2.37),
                key=lambda v: v.x*math.cos(angle)+v.y*math.sin(angle)
                              - 12*abs(math.atan2(v.y,v.x)-angle))
        start=len(group.objects)
        lan(group,(0,-.24,0),iron,glass)
        transform=Matrix.Translation(rim) @ Matrix.Rotation(angle-math.pi/2,4,'Z')
        for obj in list(group.objects)[start:]:
            obj.matrix_world=transform @ obj.matrix_world
    export(OUT/'trailhead_vault.glb',group)

    # Inward-wound near-field darkness, used while the whole world is populated.
    shutter_scene=bpy.data.scenes.new('Loading curtain')
    bpy.context.window.scene=shutter_scene
    curtain=bpy.data.collections.new('Temporary loading enclave')
    shutter_scene.collection.children.link(curtain)
    black=surface('Absorbing blackout', (0,0,0),1)
    black.node_tree.nodes.get('Principled BSDF').inputs['Specular IOR Level'].default_value=0
    v=[(x,y,z) for x,y,z in [(-1,-1,-1),(1,-1,-1),(1,1,-1),(-1,1,-1),
                             (-1,-1,1),(1,-1,1),(1,1,1),(-1,1,1)]]
    make_mesh(curtain,'Blackout closed inward enclosure',v,
              [(0,1,2,3),(7,6,5,4),(4,5,1,0),(5,6,2,1),(6,7,3,2),(7,4,0,3)],black)
    export(OUT/'loading_curtain.glb',curtain)

    m=glove_materials()
    gloves=[]
    for name,sign in (('left',1),('right',-1)):
        scene=bpy.data.scenes.new('Expedition glove '+name)
        bpy.context.window.scene=scene
        gloveset=bpy.data.collections.new('Tracked parts '+name)
        scene.collection.children.link(gloveset)
        glove(gloveset,sign,m)
        for obj in gloveset.objects:
            obj.name=name.capitalize()+obj.name.split('.')[0]
        export(OUT/f'glove_{name}.glb',gloveset)
        gloves.append((scene,name,glove_review(scene,gloveset,name,sign)))

    bpy.context.window.scene=stage
    # Import the exact playable fractured cover for the contact review.
    bpy.ops.import_scene.gltf(filepath=str(ASSET/'models/entrance/fractured_well_cover.glb'))
    for obj in bpy.context.selected_objects:
        if obj.parent is None:obj.location.z+=.085
    render_options(stage)
    area(stage.collection,'Visible upper gallery light',(-4.6,-2.8,3.57),(0,0,.4),740,(1,.75,.44),1.2)
    area(stage.collection,'Reflected stone fill',(4.5,3.1,2.1),(0,0,.85),255,(.55,.71,.86),2.4)
    area(stage.collection,'Dim reflected throat light',(0,0,1.64),(0,0,-2),46,(.69,.80,1),1)
    views=[
        camera_at(stage.collection,'Spawn eye height',(1.65,-2.15,1.65),(0,0,.35),24),
        camera_at(stage.collection,'Turn 120 degrees',(1.65,-2.15,1.65),(4.28,-5.9,1.2),24),
        camera_at(stage.collection,'Look overhead',(1.65,-2.15,1.65),(.34,1.21,4.9),24),
        camera_at(stage.collection,'Look at physical well from lip',(.32,-1.47,1.65),(0,0,-1.85),23),
    ]
    stage.camera=views[0]
    bpy.ops.file.pack_all()
    bpy.context.preferences.filepaths.save_version=0
    bpy.ops.wm.save_as_mainfile(filepath=str(ART/'trailhead-and-explorer-gloves.blend'),compress=True)
    if '--render' in sys.argv:
        for i, camera in enumerate(views):
            render(stage,camera,f'chamber-{i+1}.png')
        for scene,name,cameras in gloves:
            bpy.context.window.scene=scene
            for i,camera in enumerate(cameras):
                render(scene,camera,f'glove-{name}-{i+1}.png')
    print('Playable presence asset export complete')


if __name__=='__main__':
    main()
