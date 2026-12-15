"""Author reusable landings and support kit; derive wall anchors from the actual shaft function."""
import math
import random
import sys
from pathlib import Path

import bpy
from mathutils import Vector

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_geological_expedition import ASSET, ART, OPT, ROCK, TEX, area, bar, box, camera_at, cylinder, make_mesh, surface, texture
from chamber_geometry import SIZE, wall_side_at, write_wall_profile

OUT = ASSET / 'models/expedition'
REVIEW = ART / 'infrastructure-review'
THEMES = (
    'SEDIMENTARY_CAVERNS','FROZEN_PERMAFROST','ABANDONED_MINE','LAVA_RIFT',
    'GRANITE_MANTLE','ANCIENT_RUINS','CORE_ANOMALY','INFINITE_ABYSS',
)
REVIEW_DEPTHS = (12, 112, 179, 289, 389, 478, 578, 698)


def weld_group(group, before, name):
    bpy.ops.object.select_all(action='DESELECT')
    objects = list(group.objects)[before:]
    for obj in objects:
        obj.select_set(True)
    bpy.context.view_layer.objects.active = objects[0]
    bpy.ops.object.join()
    obj = bpy.context.object
    bpy.context.scene.cursor.location = (0,0,0)
    bpy.ops.object.origin_set(type='ORIGIN_CURSOR')
    obj.name = name
    return obj


def chipped_cap(group, stone, seed, x=0., y=0., wx=1., wy=1., top=.50, bottom=-.12):
    # Hidden within the landing footprint. Small edge chips never remove the central collision area.
    rng=random.Random(seed)
    outline=[(-.50,-.40),(-.421,-.50),(.405,-.50),(.50,-.405),(.50,.409),(.411,.50),(-.42,.50),(-.50,.42)]
    verts=[]
    for row,(s,z) in enumerate(((.97,bottom),(1.,top-.105),(.975,top))):
        for index,(a,b) in enumerate(outline):
            c = 1. if row == 2 else 1-rng.random()*.017
            h = z if row == 2 else z+rng.uniform(-.017,.022)
            verts.append((x+a*s*wx*c,y+b*s*wy*c,h))
    faces=[tuple(reversed(range(8))),tuple(range(16,24))]
    for row in range(2):
        for i in range(8):
            a=row*8+i
            b=row*8+(i+1)%8
            faces.append((a,b,b+8,a+8))
    obj=make_mesh(group,'Water-cut rock cap',verts,faces,stone,False,
                  uv=[((a+.39*c)*1.8,(b+.52*c)*1.8) for a,b,c in verts])
    return obj


def surface_uv(obj):
    # Use the physical longest axis as grain on timber and milled rail.
    if not obj.data.uv_layers:
        return
    uv=obj.data.uv_layers.active
    longest=max(obj.dimensions)
    if longest < .12:
        return
    for el in uv.data:
        el.uv=(el.uv.x*max(.55,longest),el.uv.y*max(.55,longest*.73))


def deck(group, theme, stone, m, seed):
    start=len(group.objects)
    iron, steel, timber, ice, bronze = [m[k] for k in ('iron','steel','timber','ice','bronze')]
    # Longitudinal braces and bearing pads meet either the fixed wall bracket or guide carriage.
    for y in (-.34,.34):
        box(group,'Riveted underframe',(0,y,-.30),(.95,.105,.39),iron,.022)
    for y in (-.115,.115):
        box(group,'Wall bracket seat',(0,y,-.365),(.85,.145,.24),iron,.015)
    for x in (-.39,.39):
        box(group,'Transverse saddle',(x,0,-.31),(.12,.81,.36),iron,.022)
    if theme=='ABANDONED_MINE':
        for i in range(7):
            x=(i-3)*.139
            plank=box(group,'End-grain timbers',(x,0,.277),(.129,.973-.013*(i%3),.446),
                      timber,.017)
            surface_uv(plank)
            for y in (-.35,.35):
                cylinder(group,'Recessed nail',(x,y,.466),(x,y,.499),.011,iron,8)
    elif theme in ('LAVA_RIFT','CORE_ANOMALY','INFINITE_ABYSS'):
        grid=theme=='LAVA_RIFT'
        box(group,'Recessed platform pan',(0,0,.12),(.969,.972,.70),stone if grid else iron,.039)
        for i in range(8 if grid else 3):
            stride = .116 if grid else .312
            x=(i-(3.5 if grid else 1))*stride
            plate=box(group,'Cast tread ribs' if grid else 'Machined access plate',(x,0,.462),
                      (.086 if grid else .302,.90,.077),steel if theme!='INFINITE_ABYSS' else stone,.011)
            surface_uv(plate)
        for y in (-.46,.46):
            box(group,'Tread perimeter',(0,y,.459),(.998,.08,.082),iron,.013)
        for x in (-.405,.405):
            for y in (-.445,.445):
                cylinder(group,'Captive plate bolt',(x,y,.482),(x,y,.50),.023,bronze,8)
    elif theme=='ANCIENT_RUINS':
        for i in range(2):
            for j in range(2):
                chipped_cap(group,stone,seed+i*4+j,(-.25,.25)[i],(-.25,.25)[j],
                            .496,.499,top=.5,bottom=-.22)
        for x in (-.48,.48):
            box(group,'Recessed stone clamp',(x,0,.10),(.04,.36,.54),bronze,.012)
    else:
        chipped_cap(group,stone,seed,top=.50,bottom=-.40)
        if theme=='FROZEN_PERMAFROST':
            # Frozen edge tongues bonded to stone; do not add slippery-looking surfaces on the landing itself.
            for i in range(6):
                x=(i-2.5)*.146
                chipped_cap(group,ice,seed+i,x,.448,.112,.095,top=.40+i%2*.06,bottom=-.36-i%3*.065)
        else:
            for x,y in ((-.33,.43),(.31,-.43)):
                box(group,'Bedded stone strap',(x,y,.21),(.092,.12,.48),iron,.011)
    return weld_group(group,start,'Deck_'+theme)


def cantilever(group,m,mode):
    start=len(group.objects)
    iron=m['iron']
    # Runtime segment spans local +Z in glTF (here Blender -Y); the wall end is positive.
    box(group,'Continuous upper chord',(0,0,0),(.183,1,.098),iron,.014)
    box(group,'Continuous lower chord',(0,.01,-.20),(.12,.97,.075),iron,.012)
    for s in (-1,0,1):
        bar(group,'Triangulating tie',(0,.162+s*.305,-.183),(0,s*.305-.123,0),
            .084,.084,iron)
    for y in (-.46,.46):
        for x in (-.077,.077):
            cylinder(group,'Anchor pin',(x,y,-.044),(x,y,.030),.018,m['bronze'],8)
    return weld_group(group,start,mode)


def rails(group,m):
    start=len(group.objects)
    iron,steel=m['iron'],m['steel']
    for y in (-.286,.286):
        box(group,'Extruded I-rail foot',(0,y,-.07),(1,.085,.045),iron,.009)
        box(group,'I-rail spine',(0,y,-.031),(1,.041,.086),iron,.006)
        box(group,'Rail top polished by rollers',(0,y,.024),(1,.069,.038),steel,.006)
    for x in (-.46,-.19,0,.19,.46):
        box(group,'Cross-sleeper',(x,0,-.11),(.045,.675,.058),iron,.006)
    for x in (-.472,.472):
        box(group,'Carriage end stop',(x,0,.053),(.053,.65,.13),iron,.011)
    return weld_group(group,start,'GuideRails')


def carriage(group,m):
    start=len(group.objects)
    for y in (-.286,.286):
        box(group,'Underside guide wheel housing',(0,y,.143),(.49,.136,.115),m['iron'],.021)
        for x in (-.18,.18):
            cylinder(group,'Track roller',(x,y-.035,.096),(x,y+.035,.096),.054,m['steel'],20)
            cylinder(group,'Wheel hub',(x,y-.076,.096),(x,y+.076,.096),.024,m['bronze'],12)
    box(group,'Road bed cross member',(0,0,.174),(.391,.73,.087),m['iron'],.012)
    return weld_group(group,start,'GuideCarriage')


def instance(group,source,name,loc,scale=(1,1,1)):
    obj=source.copy()
    obj.name=name
    obj.location=loc
    obj.scale=scale
    group.objects.link(obj)
    return obj


def look(section, model, extras, index):
    group=bpy.data.collections.new('Assembled anchored landings '+str(index))
    section.collection.children.link(group)
    import_path=OUT/'stratified_shaft.glb'
    before=set(section.objects)
    bpy.ops.import_scene.gltf(filepath=str(import_path))
    added=set(section.objects)-before
    depth=REVIEW_DEPTHS[index]
    # Keep only the three wall bins around this illustrative location.
    use=int(depth/SIZE)
    for obj in added:
        try:
            number=int(obj.name.split('_')[-1].split('.')[0])
        except (IndexError,ValueError):
            number=-100
        if obj.type=='MESH' and abs(number-use)>1:
            bpy.data.objects.remove(obj,do_unlink=True)
    t=THEMES[index]
    for lane,(x,y,z,amp,direction) in enumerate(((-.58,-.30,-depth,1.22,-1),
                                                (2.12,2.72,-depth-2.85,0.,1),
                                                (-2.05,-.45,-depth-5.63,.72,-1))):
        hx,hy=(.88,.83) if lane==0 else (.63,.65)
        slide=amp*.61 if amp else 0
        instance(group,model[t],t+' platform',(x+slide,y,z-.12),(hx*2,hy*2,.24))
        if amp:
            instance(group,extras['GuideRails'],'Anchor-mounted parallel tracks',(x,y,z-.41),
                     (2*(amp+hx*.53+.11),2*hy,1))
            instance(group,extras['GuideCarriage'],'Moving carriage coupled to deck',(x+slide,y,z-.41),
                     (min(1,hx*1.20),2*hy,1))
        tie=amp+hx*.19 if amp else hx*.61
        for rx in (x-tie,x+tie):
            start=Vector((rx,y+direction*hy*(.572 if amp else .23),z-(.53 if amp else .26)))
            end=Vector((rx,wall_side_at(rx,-z+1.02,direction)+direction*.49,z-1.02))
            displacement=end-start
            # Local +glTF Z -> Blender -Y. Orient along the actual segment while preserving up.
            obj=instance(group,extras['IronSupport'],'Support enters native rock',(start+end)*.5,
                         (1,displacement.length,1))
            obj.rotation_mode='QUATERNION'
            obj.rotation_quaternion=displacement.to_track_quat('-Y','Z')
    section.render.engine='CYCLES'
    section.cycles.samples=18
    section.cycles.use_denoising=True
    section.cycles.max_bounces=5
    section.world=bpy.data.worlds.new('Subterranean bounce')
    section.world.use_nodes=True
    section.world.node_tree.nodes.get('Background').inputs['Strength'].default_value=.028
    section.render.resolution_x,section.render.resolution_y=960,540
    section.render.resolution_percentage=100
    section.render.image_settings.file_format='PNG'
    section.view_settings.view_transform='AgX'
    lightcolor=((.97,.80,.58),(.59,.77,1),(.91,.68,.44),(1,.52,.23),
                (.76,.79,.86),(.80,.83,.63),(.59,.74,1),(.58,.66,.88))[index]
    area(group,'Visible mechanical work lamp',(-2.0,-2.3,-depth+2.4),(0,-.9,-depth-.9),
         460,lightcolor,1.7)
    area(group,'Opposite shaft bounce',(2.8,3.2,-depth-3.7),(0,-1,-depth-.6),265,(.61,.76,1),2.6)
    area(group,'Raking underside lamp',(-3.5,1.5,-depth-4.8),(-1,-3.5,-depth-.5),175,lightcolor,1.9)
    cameras=[
        camera_at(group,'Overhead landing sightline',(2.85,3.12,-depth+3.6),(-.51,-1.90,-depth-.7),29),
        camera_at(group,'Underdeck and wall abutment',(-3.65,2.55,-depth-2.2),(-.39,-2.1,-depth-.40),28),
    ]
    section.camera=cameras[0]
    return [(section,camera,REVIEW/f'{depth:03d}-{t.lower()}-{view+1}.png')
            for view,camera in enumerate(cameras)]


def main():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    for d in (OUT,OPT,REVIEW):
        d.mkdir(parents=True,exist_ok=True)
    frame=bpy.context.scene
    frame.name='Platform infrastructure • runtime kit'
    group=bpy.data.collections.new('Physical landing assets')
    frame.collection.children.link(group)
    iron=ASSET/'textures/metal/Metal032_1K-JPG'
    wood=ASSET/'textures/wood/Wood062_1K-JPG'
    m={
        'iron':surface('Oxidised wrought iron',(.19,.15,.115),.74,.61,
                 maps=(texture(f'{iron}_Color.jpg','metal'),iron),normal_scale=.63),
        'steel':surface('Worn rail crown',(.29,.315,.312),.35,.7,
                 maps=(texture(f'{iron}_Color.jpg','metal'),iron),normal_scale=.35),
        'timber':surface('Water-stained mine timbers',(.23,.13,.064),.83,
                 maps=(texture(f'{wood}_Color.jpg','wood'),wood),normal_scale=.72),
        'ice':surface('Ice accretion bound to rock',(.51,.70,.75),.24,
                maps=(texture(TEX/'frozen_permafrost_runtime.jpg','ice'),ROCK),normal_scale=.38),
        'bronze':surface('Tarnished fasteners',(.22,.16,.10),.49,.67),
    }
    models={}
    for i,t in enumerate(THEMES):
        tex=TEX/f'{t.lower()}_runtime.jpg'
        layer=surface(t.lower()+' worn geological tread',(.3,.29,.27),.8,maps=(tex,ROCK),normal_scale=.7)
        models[t]=deck(group,t,layer,m,901+i)
    extras={'IronSupport':cantilever(group,m,'IronSupport')}
    extras['GuideRails']=rails(group,m)
    extras['GuideCarriage']=carriage(group,m)
    bpy.ops.object.select_all(action='DESELECT')
    for obj in group.objects:
        obj.select_set(True)
    bpy.context.view_layer.objects.active=next(iter(group.objects))
    bpy.ops.export_scene.gltf(filepath=str(OUT/'landing_infrastructure.glb'),export_format='GLB',
        use_selection=True,use_active_scene=True,collection=group.name,export_animations=False,export_image_format='JPEG')
    write_wall_profile(OUT/'wall_profile.bin')
    renders=[]
    for i in range(len(REVIEW_DEPTHS)):
        scene=bpy.data.scenes.new('Landing footprint review '+str(i+1))
        bpy.context.window.scene=scene
        renders+=look(scene,models,extras,i)
    bpy.context.window.scene=renders[0][0]
    bpy.ops.file.pack_all()
    bpy.context.preferences.filepaths.save_version=0
    bpy.ops.wm.save_as_mainfile(filepath=str(ART/'anchored-landing-infrastructure.blend'),compress=True)
    if '--render' in sys.argv:
        for scene,camera,file in renders:
            bpy.context.window.scene=scene
            scene.camera=camera
            scene.render.filepath=str(file)
            bpy.ops.render.render(write_still=True)
    print('Expedition infrastructure export complete')


if __name__=='__main__':
    main()
