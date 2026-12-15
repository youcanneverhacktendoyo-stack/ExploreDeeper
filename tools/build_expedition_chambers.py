"""Author the physical room interiors used in game; review two angles per room."""
import math
import random
import sys
from pathlib import Path

import bpy
from mathutils import Vector

sys.path.insert(0,str(Path(__file__).resolve().parent))
from build_geological_expedition import ASSET, ART, OPT, OUT, ROCK, area, bar, box, camera_at, cylinder, make_mesh, rounded_stone, surface, texture, tube
from chamber_geometry import FLOOR, SIZE, contour, ease, wall_ring, wall_side_at
from chamber_materials import scan, substrate

ROOMS=(('calcite_gallery',40),('icefall',83),('mine_hoist',172),('magma_seam',264),
       ('quartz_fault',374),('buried_archive',474),('core_conduit',576),('black_chamber',668),('core',719))
REVIEW=ART/'chamber-review'


def materials():
    iron=ASSET/'textures/metal/Metal032_1K-JPG'
    wood=ASSET/'textures/wood/Wood062_1K-JPG'
    rock=substrate()
    return dict(
        rock=rock, ochre=scan('Calcite wet rind',roughness=.43,normal=.58,tint='calcite'),
        dry_calcite=scan('Dry porous calcite',roughness=.68,normal=.56,tint='calcite'),
        ice=scan('Fractured glacial ice','Ice001',roughness=.32,normal=.57,tint='ice'),
        glaze=scan('Glossy blue ice cut face','Ice001',roughness=.20,normal=.36,tint='ice'),
        snow=surface('Porous frozen deposition',(.68,.75,.77),.87),
        basalt=scan('Dark basalt and scoria','Rock035',normal=.66),
        granite=scan('Fresh coarse fault parting','Rock030',normal=.72),
        quartz=surface('White quartz filled fracture',(.50,.53,.52),.29),
        masonry=scan('Weathered travertine ashlar',roughness=.81,normal=.51,tint='masonry'),
        steel=surface('Worn mill steel and corrosion',(.20,.17,.13),.52,.61,
                      maps=(texture(f'{iron}_Color.jpg','metal'),iron),normal_scale=.49),
        wood=surface('Water darkened crosscut timber',(.19,.11,.06),.88,
                     maps=(texture(f'{wood}_Color.jpg','wood'),wood),normal_scale=.78),
        nickel=surface('Brushed nickel instruments',(.39,.38,.32),.32,.75),
        lamp=surface('Warm enclosed diffuser', (1,.62,.27),.26,emission=1.85),
        cold=surface('Pale blue electrical status glass',(.31,.64,.80),.29,emission=.72),
        ember=surface('Muted orange fissure interior',(.9,.20,.044),.55,emission=1.45),
        liquid=surface('Still groundwater reflected into the cave',(.045,.095,.104),.18,.26),
    )


def natural_surface(x,y,z,d,brow=False):
    """Metre-scale erosion and local fracture joints, continuous on the shelf."""
    bend=(.32*math.sin(.79*x+.38*y+d)+.19*math.cos(.61*y-1.19*x))
    fine=.12*math.sin(2.27*x-1.41*y+d)+.072*math.sin(3.61*y+.43*x)
    if brow:
        bend += .45*math.sin(x*.61 + .25*y)
    return z+bend+fine


def shelf(g,name,d,z,inner,start,end,m,width=.82,thickness=1.15,natural=0.,brow=False,basin=None,min_y=None):
    # Both bounding rows enter the actual wall. Intermediate rows break up the
    # plane: no level petal, razor edge or straight taper is visible in a side view.
    vertices=[]
    samples=43 if basin else 31 if natural else 23
    steps=20 if basin else 8 if natural else 2
    stride=steps*2
    for i in range(samples):
        angle_fraction=i/(samples-1)
        a=start+(end-start)*angle_fraction
        ca,sa=math.cos(a), math.sin(a)
        shore=inner+.24*math.sin(9*a+d)+.20*math.cos(17*a)
        if natural:
            shore += natural*(.43*math.sin(4*a+d)+.22*math.sin(22*a-.35*d))
        if min_y is not None:
            shore = max(shore, min_y/sa)
        wall = max(math.hypot(*contour(a,d-z+off)[:2]) for off in (-.85,0,thickness+.85))
        rim=max(wall+.54,shore+width)
        if natural:
            # Taper the two ends into the rock, hiding the end cap rather than
            # letting a vertical rectangular face cut across the host wall.
            taper=ease(min(angle_fraction,1-angle_fraction)/.135)
            shore=(rim-.15)*(1-taper)+shore*taper
        for j in range(steps):
            t=j/(steps-1)
            radius=shore+(rim-shore)*t
            x,y=radius*ca,radius*sa
            relief=natural*(natural_surface(x,y,z,d,brow)-z)
            upper,lower=z+relief,z-thickness+relief
            if natural:
                lower += .20*math.sin(a*13+.8*d)*(1-t)
            if basin:
                yc,rx,ry,depth=basin
                r=math.hypot(x/rx,(y-yc)/ry)
                bank=ease((r-.64)/.62)
                if r < 1.45:
                    # The water plane crosses this bowl at ~r=.97, covering
                    # submerged rock while intersecting intact high banks.
                    bowl=z-depth+(depth+.24)*bank
                    upper=(1-ease((r-1.18)/.27))*bowl+ease((r-1.18)/.27)*upper
            vertices.extend(((x,y,upper),(x,y,lower)))
    faces=[]
    for i in range(samples-1):
        a,b=i*stride,(i+1)*stride
        faces.append((a,a+1,b+1,b))
        for j in range(0,stride-2,2):
            faces.extend(((a+j,b+j,b+j+2,a+j+2),(a+j+1,a+j+3,b+j+3,b+j+1)))
        k=stride-2
        faces.append((a+k,b+k,b+k+1,a+k+1))
    for j in range(0,stride-2,2):
        a=(samples-1)*stride+j
        faces.extend(((j,j+2,j+3,j+1),(a,a+1,a+3,a+2)))
    obj=make_mesh(g,name,vertices,[tuple(reversed(f)) for f in faces],m,bool(natural))
    # Blender joins layers by name. A different name here would make other
    # pieces sample one pixel from their textures after the combined export.
    uv=obj.data.uv_layers.new(name='UVMap')
    for poly in obj.data.polygons:
        axis=max(range(3),key=lambda i:abs(poly.normal[i]))
        for index in poly.loop_indices:
            x,y,h=vertices[obj.data.loops[index].vertex_index]
            uv.data[index].uv=((y if axis==0 else x)*.42,(y if axis==2 else h)*.42)
    return obj


def vertical_column(g,name,x,y,z0,z1,rad,mat,seed,sides=6,drift=.18):
    rng=random.Random(seed)
    phase=rng.random()*math.tau
    radii=[rad*rng.uniform(.87,1.12) for _ in range(sides)]
    verts=[]
    for i,(pos,scale) in enumerate(((0,.92),(.10,1),(.61,.92),(.91,.96),(1,.79))):
        for j in range(sides):
            a=phase+math.tau*j/sides
            r=radii[j]*scale
            z=z0+(z1-z0)*pos + (0 if i==0 else .17*math.sin(j*1.6+seed))
            verts.append((x+r*math.cos(a)+drift*pos,y+r*math.sin(a),z))
    faces=[tuple(reversed(range(sides))),tuple(range(4*sides,5*sides))]
    for i in range(4):
        for j in range(sides):
            k=(j+1)%sides
            faces.append((i*sides+j,i*sides+k,(i+1)*sides+k,(i+1)*sides+j))
    return make_mesh(g,name,verts,faces,mat,False,[(.39*x+.31*y,.51*z+.16*y) for x,y,z in verts])


def pool(g,name,y,z,rx,ry,m,ripples=False):
    count=64
    verts=[(0,y,z)]
    for depth in range(1,11):
        for i in range(count):
            a=i*math.tau/count
            q=depth/10
            r=q*(1+.047*math.sin(5*a)+.024*math.cos(13*a))
            x,v=r*rx*math.cos(a),r*ry*math.sin(a)
            bump=.0035*math.sin(22*(math.hypot(x-.65,v-.18)+.013*math.cos(5*a)))
            bump+=.0020*math.sin(v*17+x*5)*math.cos(x*8)
            verts.append((x,y+v,z+(bump*min(q*7,1.) if ripples else 0)))
    faces=[(0,i+1,(i+1)%count+1) for i in range(count)]
    for j in range(9):
        a=1+j*count
        b=a+count
        faces.extend((a+i,b+i,b+(i+1)%count,a+(i+1)%count) for i in range(count))
    return make_mesh(g,name,verts,faces,m,True,[(x*.61,y*.61) for x,y,_ in verts])


def portal(g,y,z,w,h,m):
    for side in (-1,1):
        x=side*w
        box(g,'Timber bed block',(x,y,z-.13),(.64,.70,.28),m['rock'],.055)
        bar(g,'Old mortised post',(x,y,z),(x*.95,y,z+h),.37,.43,m['wood'])
        bar(g,'Half lap diagonal',(x,y,z+h*.60),(x*.55,y,z+h*.94),.20,.24,m['wood'])
        cylinder(g,'Through bolt',(x,y-.24,z+h*.9),(x,y+.24,z+h*.9),.06,m['steel'],8)
    box(g,'Loaded lintel',(0,y,z+h),(2*w+.51,.52,.47),m['wood'],.055)


def design(g,key,d,m):
    rng=random.Random(105+d)
    if key=='calcite_gallery':
        shelf(g,'Grooved limestone basin and bed',d,-2.85,6.3,.55,2.42,m['rock'],
              natural=.80,basin=(9.40,2.65,1.62,.50))
        shelf(g,'Weathered limestone overhang',d,5.40,6.5,.60,2.49,m['rock'],
              thickness=1.9,natural=1.0,brow=True)
        pool(g,'Shallow water touching the irregular basin shore',9.40,-2.82,3.08,1.87,m['liquid'],ripples=True)
        for i in range(15):
            x=rng.uniform(-4.9,4.45)
            y=7.79+.068*x*x+rng.uniform(-.27,.57)
            z=natural_surface(x+.5,y,5.4,d,True)-1.52
            width=rng.uniform(.51,1.16)
            length=rng.uniform(.78,3.1)
            verts=[]
            for w in range(11):
                u=w/10
                f=.53+.45*math.sin(u*5.3+i)**2
                for face in (-1,1):
                    verts.extend(((x+width*u,y+.12*math.sin(7*u+i)+face*.18,z),
                                  (x+width*u-.28,y+.31+.18*math.sin(9*u+i)+face*.035,z-length*f)))
            fs=[]
            for j in range(0,40,4):
                fs.extend(((j,j+4,j+5,j+1),(j+2,j+3,j+7,j+6),(j+1,j+5,j+7,j+3),(j,j+2,j+6,j+4)))
            fs.extend(((0,1,3,2),(40,42,43,41)))
            mineral=m['ochre' if i%4==1 else 'dry_calcite']
            make_mesh(g,'Folded rooted flowstone drapery',verts,fs,mineral,True,[(x*.69,z*.69) for x,y,z in verts])
        for i in range(17):
            x,y=rng.uniform(-4.8,4.7),rng.uniform(7.52,10.25)
            h,rad=rng.uniform(.23,1.73),rng.uniform(.11,.39)
            if math.hypot(x/3.13,(y-9.40)/1.9)<1.15: continue
            base=natural_surface(x,y,-2.85,d)*.80-.57-.17
            points=[(x+math.sin(i+t*2)*h*.17,y+.16*t,base+h*t,rad*(1-.92*t),rad*(1-.94*t))
                    for t in (0,.22,.55,.81,1)]
            tube(g,'Drip-fed clustered stalagmite',points,m['dry_calcite'],11)
    elif key=='icefall':
        shelf(g,'Scoured cold trap floor',d,-3.0,6.65,.75,2.7,m['rock'],
              thickness=1.7,natural=.65,basin=(8.98,2.31,1.38,.30))
        shelf(g,'Overhanging frozen feeder',d,5.1,6.65,.76,2.55,m['rock'],thickness=1.8,natural=.88,brow=True)
        for i in range(27):
            x=rng.choice((-3.6,-1.6,2.55))+rng.uniform(-1.27,1.22)
            y=7.95+.105*abs(x)+rng.uniform(-.29,.81)
            h=rng.uniform(1.5,7.08)
            r=rng.uniform(.15,.55)
            root=3.73+.88*(natural_surface(x,y,5.1,d,True)-5.1)
            # Long growth lines merge into the rock overhang; thin blue tips are separate faces.
            tube(g,'Ice ribbon anchored to frozen feeder',
                 [(x+.26*t*math.sin(i),y-.27*t,root-h*t,r*(1-.94*t),r*.68*(1-.89*t)) for t in (0,.2,.49,.7,1)],
                 m['ice' if i%3 else 'glaze'],8)
        pool(g,'Ice covered seep basin',8.98,-2.95,2.64,1.60,m['glaze'])
        for i in range(22):
            rounded_stone(g,'Weathered ice and snow bank',
                          (rng.uniform(-4.3,4.3),rng.uniform(7.6,9.5),-3.05+rng.random()*.24),
                          (rng.uniform(.45,1.19),rng.uniform(.59,1.30),rng.uniform(.21,.61)),m['snow' if i%3 else 'ice'],350+i)
        # The first wave of ice is visible from the shaft itself. Its roots
        # follow the ceiling lip and it remains outside the landing lanes.
        shelf(g,'Branching ice brow at the shaft opening',d,3.65,5.04,.48,1.93,m['rock'],
              thickness=1.09,natural=.82,brow=True,min_y=4.46)
        shelf(g,'Wet ice apron rooted under the icefall',d,-5.72,5.2,.54,2.2,m['ice'],
              thickness=1.70,natural=.92,min_y=4.46)
        for j in range(13):
            a=.72+j*.088
            r=5.83+.45*math.sin(j*.85)
            x,y=r*math.cos(a),r*math.sin(a)
            if y < 4.8:
                y=4.8+.11*j
            h=4.2+1.45*math.sin(j*.88)+rng.random()*.95
            root=2.93+.82*(natural_surface(x,y,3.65,d,True)-3.65)
            size=.30+.13*rng.random()
            tube(g,'Near ice spill folded into outer rock',[
                (x+.26*math.sin(j)*t,y+.26*t,root-h*t,size*(1-.95*t),size*.52*(1-.94*t))
                for t in (0,.17,.39,.61,.83,1)],m['ice' if j%3 else 'glaze'],8)
        for x in (-2.65,2.4):
            box(g,'Ice station lamp embedded in the scree',(x,5.9,-4.91),(.39,.37,.47),m['steel'],.04)
            box(g,'Frosted lamp behind metal hood',(x,5.701,-4.83),(.25,.053,.24),m['cold'],.027)
        # The headset's actual forward-right sightline meets this face before
        # it reaches the gallery. Give that face its own frozen seep and relief.
        for k in range(14):
            a=.14+k*.047
            root=4.10+1.12*math.sin(k*.46)
            h=6.15+1.54*math.sin(k*1.24)+.62*rng.random()
            w=.23+.15*rng.random()
            points=[]
            for t in (0,.14,.30,.49,.68,.84,1):
                z=root-h*t
                x,y,_=contour(a+.05*t*math.sin(k),d-z)
                relief=.11+.28*(1-t)*math.sin(math.pi*t)
                points.append((x-math.cos(a)*relief,y-math.sin(a)*relief,z,
                               w*(1-.91*t),w*.74*(1-.89*t)))
            tube(g,'Wall-grown blue seep visible from the shaft',points,m['ice' if k%4 else 'glaze'],7)
        shelf(g,'Irregular ice fan below the near-wall seep',d,-4.85,6.82,.14,.82,m['ice'],
              thickness=1.08,natural=.64)
    elif key=='mine_hoist':
        shelf(g,'Dug mine crosscut floor',d,-2.46,6.35,.64,2.50,m['rock'],thickness=1.10)
        far=wall_side_at(0,d,1)
        for y in (6.20,8.32,10.34,12.42):
            if y < far-.5:
                portal(g,y,-2.20,2.82,4.1,m)
        for i in range(22):
            y=6.16+i*.36
            if y>=far+.1:
                break
            box(g,'Recessed rail sleeper',(0,y,-2.14),(2.7,.24,.17),m['wood'],.025)
        for x in (-.73,.73):
            box(g,'Wear-polished mine track',(x,(far+5.95)*.5,-2.01),(.10,far-5.95,.13),m['steel'],.018)
        for y in (6.12,10.55):
            box(g,'Timber-mounted lamp enclosure',(-2.59,y,.48),(.24,.28,.45),m['steel'],.025)
            box(g,'Crosscut lamp lens',(-2.59,y-.16,.49),(.14,.038,.26),m['lamp'],.024)
        box(g,'Ore tub on rails',(.06,9.15,-1.62),(1.85,1.27,.55),m['steel'],.09)
        for x in (-.76,.76):
            for y in (8.70,9.58):
                cylinder(g,'Flanged ore tub wheel',(x-.12,y,-1.93),(x+.12,y,-1.93),.21,m['steel'],12)
        for x in (-2.85,2.85):
            cylinder(g,'Vertical hoist guide',(x,6.62,-10),(x,6.62,10),.09,m['steel'],10)
    elif key=='magma_seam':
        shelf(g,'Continuous cooled basalt channel bed',d,-5.42,6.65,.52,2.63,m['basalt'],thickness=2.4)
        for side in (-1,1):
            start,end=(.65,1.07) if side>0 else (2.03,2.50)
            shelf(g,'Cooling basalt bench',d,-4.35,7.55,start,end,m['basalt'],thickness=2.4,natural=.82)
            for i in range(18):
                x=side*(3.5+(i%6)*.76)
                y=7.12+(i//6)*1.11+.27*rng.random()
                h=rng.uniform(2.10,8.4)*(1+.15*(i//6))
                vertical_column(g,'Grouped contracting hexagonal column',x,y,-5.6,-5.6+h,.54,m['basalt'],i+31,6)
        points=[(-.55+math.sin(i*.65)*.76,6.95+i*.53,-5.30,.17+.09*math.sin(i),.052) for i in range(14)]
        # Low hot material is visible between opaque banks, away from collision lanes.
        verts=[(x+sign*w,y,z) for x,y,z,w,_ in points for sign in (-1,1)]
        make_mesh(g,'Basalt cleft with exposed molten interior',verts,
                  [(i,i+1,i+3,i+2) for i in range(0,len(verts)-2,2)],m['ember'])
        for i,(x,y,z,w,_) in enumerate(points[:-2]):
            for side in (-1,1):
                rounded_stone(g,'Cooled bank of the hot seam',(x+side*(w+.49),y,z-.23),(.86,.75,.75),m['basalt'],451+i*2+side)
    elif key=='quartz_fault':
        shelf(g,'Fault talus fan',d,-4.7,6.65,.50,2.68,m['basalt'],thickness=1.4,natural=.8)
        for i in range(15):
            x=rng.uniform(-6.7,6.7)
            rounded_stone(g,'Granite debris rooted in talus',(x,7.14+abs(x)*.27,-4.51),
                          (rng.uniform(.8,1.8),1.6,rng.uniform(.46,1.24)),m['granite'],630+i)
    elif key=='buried_archive':
        shelf(g,'Cistern stair bed under original floor',d,-3.42,6.45,.49,2.66,m['rock'],thickness=2.1)
        for i in range(12):
            y=6.17+i*.38
            box(g,'Worn down stone stair',(0,y,-3.11+i*.13),(4.50,.43,.42),m['masonry'],.063)
        for y in (9.55,12.30):
            for side in (-1,1):
                for course in range(7):
                    box(g,'Offset coursed vault pier',(side*2.31,y,-2.02+.47*course),
                        (.82,.89-.06*(course%2),.47),m['masonry'],.055)
            for i in range(17):
                a=math.pi*(i+.5)/17
                block=box(g,'Radial arch voussoir',(2.30*math.cos(a),y,.99+2.30*math.sin(a)),
                          (.468,.92,.57),m['masonry'],.030)
                block.rotation_euler[1]=math.pi/2-a
            box(g,'Arch crown backing',(0,y,3.7),(5.48,.93,.61),m['masonry'],.10)
        for side in (-1,1):
            for i in range(7):
                y=9.86+i*.55
                box(g,'Cistern wall course',(side*2.73,y,-.66),(.40,.56,2.24),m['masonry'],.055)
        pool(g,'Water in abandoned stone cistern',12.85,-1.44,1.78,1.48,m['liquid'],ripples=True)
    elif key=='core_conduit':
        shelf(g,'Heavy service hall foundation',d,-4.75,6.6,.50,2.71,m['rock'],thickness=1.22)
        for y in (6.85,9.8,12.9):
            for x in (-4.71,4.71):
                box(g,'Foundation pier',(x,y,-3.85),(.82,1.01,1.98),m['rock'],.09)
                bar(g,'Pipe rack upright',(x,y,-3.4),(x,y,5.35),.29,.34,m['steel'])
            box(g,'Pipe rack bridge',(0,y,4.04),(9.58,.29,.39),m['steel'],.043)
        for n in range(3):
            x=-4.12+n*.56
            r=.22+n*.056
            cylinder(g,'Service header with a welded shell',(x,7.0,-9.3),(x,7.0,4.7),r,m['steel'],14)
            cylinder(g,'Hot brine pipe through transverse hall',(x,7.08,4.7),(x,13.4,4.7),r,m['steel'],14)
            for z in (-4.,-.33,3.62):
                cylinder(g,'Bolted header flange',(x,7,z-.09),(x,7,z+.09),r*1.45,m['nickel'],14)
        for x in (-3,0,3):
            box(g,'Trapped gasket luminaire',(x,6.71,3.75),(.78,.22,.25),m['steel'],.04)
            box(g,'Diffusing service light',(x,6.56,3.73),(.63,.062,.12),m['cold'],.022)
    elif key=='black_chamber':
        for n in range(3):
            z=4.6-n*4.5
            start=.52+n*.36
            shelf(g,'Fallen strata terrace',d,z,7.95-n*.38,start,start+1.34,m['basalt'],
                  thickness=1.67,natural=1.1)
        for i in range(16):
            x=(i-7.5)*.75
            y=8.16+.36*abs(x)+rng.uniform(-.2,.50)
            rock=box(g,'Black rock detached at a fault edge',(x,y,-2.95+.23*i),
                     (1.56,2.8,4.1+rng.uniform(-.3,1.34)),m['basalt'],.29)
            rock.rotation_euler=(.28+rng.uniform(-.1,.18),.25,-.41)
    elif key=='core':
        z=d-FLOOR
        rim=[(x*1.015,y*1.015,z) for x,y,_ in wall_ring(FLOOR)]
        # Visible from every angle; supported solid floor joins the rock, eight faceted
        # subgrade bands make the room close naturally underneath the last landing.
        verts=[(0,0,z)]+rim
        make_mesh(g,'Terminal chamber physical floor cap',verts,
                  [(0,i+1,(i+1)%len(rim)+1) for i in range(len(rim))],m['rock'],False,
                  [(.36*x,.36*y) for x,y,_ in verts])
        for i in range(32):
            a=i*math.tau/32
            px,py,_=contour(a,FLOOR)
            mult=.89+.050*rng.random()
            rounded_stone(g,'Terminal bedrock scree',(px*mult,py*mult,z+.15),
                          (1.7,2.2,1.20+rng.random()*1.5),m['basalt'],840+i)
        for i in range(16):
            y=2.5+i*.49
            box(g,'Walkway timber-free grating',(0,y,z+.055),(3.44,.485,.102),m['steel'],.019)
        deck_y=8.43
        box(g,'Survey bay concrete raft',(0,deck_y,z+.12),(6.42,4.28,.24),m['granite'],.108)
        for x in (-3.05,3.05):
            for y in (6.63,8.07,9.56,10.39):
                cylinder(g,'Guardrail upright',(x,y,z+.15),(x,y,z+1.20),.052,m['steel'])
            for hh in (.61,1.17):
                cylinder(g,'Guardrail section',(x,6.60,z+hh),(x,10.39,z+hh),.061,m['steel'])
        for x in (-2.45,2.45):
            box(g,'Studded instrument stand',(x,9.63,z+.56),(1.04,.84,1.02),m['steel'],.075)
            box(g,'Readable instrument glass',(x,9.15,z+.85),(.65,.078,.21),m['cold'],.035)
        for x in (-2.8,-1.94,1.94,2.8):
            y=6.35 if abs(x)>2 else 3.77
            box(g,'Low fixed worklight',(x,y,z+.25),(.21,.22,.45),m['steel'],.024)
            box(g,'Glazed footlight',(x,y-.123,z+.34),(.15,.032,.15),m['lamp'],.02)
        for x in (-3.68,3.68):
            box(g,'Anchored bay upright',(x,10.9,z+2.15),(.52,1.0,4.25),m['steel'],.057)
        box(g,'Observation bay structural head',(0,10.9,z+4.28),(7.7,.71,.48),m['steel'],.069)
        for side in (-1,1):
            box(g,'Recessed radiation screen flank',(side*3.0,13.15,z+1.96),(2.12,.49,3.74),m['basalt'],.20)
        for xx in (-3.68,3.68):
            for yy in (11.15,13.3):
                box(g,'Foundation plinth below column',(xx,yy,z+.22),(.84,.91,.46),m['granite'],.059)
            bar(g,'Load tie into geothermal service bay',(xx,10.9,z+4.28),(xx,14.62,z+3.93),.28,.33,m['steel'])
            bar(g,'Splayed lateral anchor',(xx,11.05,z+3.75),(xx*2.28,13.9,z+.26),.18,.23,m['steel'])
            cylinder(g,'Feed pipe to lateral rock chase',(xx,13.13,z+2.18),(xx*2.41,13.13,z+2.18),.24,m['steel'],16)
        for yy in (11.8,12.8,14.9):
            box(g,'Equipment grate crossbar',(0,yy,z+3.98),(7.55,.18,.20),m['steel'],.029)
        for n in (0,1,2,6,7,8):
            x=(n-4)*.655
            height=.83+.72*(.5+.5*math.sin(n*1.14))
            yc=12.66
            cylinder(g,'Bolted geothermal exchanger cartridge',(x,yc,z+.58),(x,yc,z+3.55),.217,m['steel'],12)
            cylinder(g,'Exchanger lower collar',(x,yc,z+.53),(x,yc,z+.68),.258,m['nickel'],12)
            box(g,'Shielded warm inspection slit',(x,yc-.22,z+1.96),(.072,.034,height),m['ember'],.018)
        for x in (-2.2,2.2):
            cylinder(g,'Lower fluid manifold',(x,12.63,z+.81),(x,10.22,z+.81),.24,m['steel'],14)
            cylinder(g,'Manifold access flange',(x,10.24,z+.81),(x,10.10,z+.81),.34,m['nickel'],16)
        # A large recovered bore core stands on a bolted gantry above the
        # receiving bed. The retaining legs and heat sources are separate solids.
        for side in (-1,1):
            x=5.15*side
            bar(g,'Bore cradle diagonal into foundation',(x,14.2,z+.21),(3.8*side,15.65,z+6.95),
                .42,.53,m['steel'])
            box(g,'Bore cradle rock footing',(x,14.2,z+.15),(1.28,1.32,.31),m['granite'],.07)
            bar(g,'Rear bore cradle brace',(x,17.65,z+.13),(3.8*side,15.65,z+6.95),
                .26,.34,m['steel'])
        bar(g,'Bore cradle overhead truss',(-3.94,15.65,z+6.95),(3.94,15.65,z+6.95),.49,.61,m['steel'])
        vertical_column(g,'Large fractured bore specimen',0,15.49,z+.22,z+6.1,1.66,m['basalt'],154,9,drift=.38)
        for i in range(6):
            a=i*math.tau/6
            x=1.53*math.cos(a)
            y=15.49+1.53*math.sin(a)
            bar(g,'Exposed hot seam along bore sample',(x,y,z+.70),(x*.89+.34,y,z+5.73),
                .052,.092,m['ember'])
        for x in (-3.33,3.33):
            box(g,'Shielded bore lamp housing',(x,14.75,z+3.88),(.44,.50,.57),m['steel'],.059)
            box(g,'Bore lamp lens',(x,14.46,z+3.87),(.31,.10,.36),m['lamp'],.04)


def bake_mesh(g,name):
    bpy.ops.object.select_all(action='DESELECT')
    objects=list(g.objects)
    for obj in objects:
        obj.select_set(True)
    bpy.context.view_layer.objects.active=objects[0]
    bpy.ops.object.join()
    obj=bpy.context.object
    bpy.context.scene.cursor.location=(0,0,0)
    bpy.ops.object.origin_set(type='ORIGIN_CURSOR')
    bpy.ops.object.transform_apply(location=False,rotation=True,scale=True)
    obj.name=name
    return obj


def review(scene, group, key, d):
    from build_stratified_shaft import configure
    configure(scene)
    scene.render.resolution_x,scene.render.resolution_y=920,518
    scene.cycles.samples=16
    pre=set(scene.objects)
    bpy.ops.import_scene.gltf(filepath=str(OUT/'stratified_shaft.glb'))
    for obj in set(scene.objects)-pre:
        if obj.type=='MESH':
            digit=int(obj.name.split('_')[-1].split('.')[0])
            if abs(digit-int(d/SIZE))>1:
                bpy.data.objects.remove(obj,do_unlink=True)
            else:
                obj.location.z += d
    tints={'icefall':(.53,.75,1), 'magma_seam':(1,.48,.23), 'core_conduit':(.57,.77,1)}
    tone=tints.get(key,(1,.81,.61))
    light=bpy.data.collections.new('Measured exposure reference • offline')
    scene.collection.children.link(light)
    area(light,'Visible source key',(-2.25,5.03,4.25),(0,8.5,-.2),1250,tone,3.85)
    area(light,'Soft near player spill',(3.76,1.14,1.32),(0,8.5,-.8),530,(.63,.75,.91),3.2)
    area(light,'Distant warm bounce',(2.4,11.94,-.6),(1.7,5,0),300,(1,.61,.37),2.6)
    if key=='magma_seam':
        area(light,'Molten fissure bounce',(0,9,-4.9),(2.35,10,.10),540,(1,.29,.09),2.4)
    if key in ('calcite_gallery','icefall','buried_archive'):
        # Full transport is intentionally an offline reference. The mobile
        # artifact uses the same surface geometry and real roughness/specular.
        room=next(iter(group.objects))
        for i,mat in enumerate(room.data.materials):
            if mat and mat.name.startswith('Still groundwater'):
                local=mat.copy()
                bs=local.node_tree.nodes.get('Principled BSDF')
                bs.inputs['Transmission Weight'].default_value=.92
                bs.inputs['IOR'].default_value=1.333
                room.data.materials[i]=local
    if key in ('calcite_gallery','magma_seam','core'):
        mist=bpy.data.materials.new('Subtle participating air • offline')
        mist.use_nodes=True
        n,l=mist.node_tree.nodes,mist.node_tree.links
        n.clear()
        v=n.new('ShaderNodeVolumePrincipled')
        v.inputs['Density'].default_value=.012 if key=='magma_seam' else .006
        v.inputs['Anisotropy'].default_value=.35
        l.new(v.outputs['Volume'],n.new('ShaderNodeOutputMaterial').inputs['Volume'])
        box(light,'Bounded humid air volume',(0,2.15,0),(39,39,38),mist,0)
    if key=='core':
        eye=((-.30,.10,1.05),(0,7.85,.52))
        alt=((6.54,4.9,1.12),(0,14.9,2.40))
        area(light,'Bore fixture warm bounce',(-3.3,14.2,2.85),(0,15.4,2.5),1750,(1,.54,.27),2.0)
        area(light,'Bore fixture neutral spill',(3.3,13.95,3.0),(0,15.4,2.8),1200,(.65,.76,.89),2.1)
    elif key=='icefall':
        eye=((.1,.18,1.37),(0,8.66,-.42))
        alt=((5.49,.29,1.45),(8.0,3.42,.7))
    else:
        eye=((.1,.18,1.37),(0,8.66,-.42))
        alt=((-3.81,2.6,-2.5),(1,8.32,1.82))
    shots=[]
    for i,(loc,target) in enumerate((eye,alt),1):
        cam=camera_at(light,f'{d} m angle {i}',loc,target,21 if key=='core' else 23)
        shots.append((scene,cam,REVIEW/f'{d:03d}-{key}-{i}.png'))
    scene.camera=shots[0][1]
    return shots


def main():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    for path in (OPT,REVIEW,OUT/'chambers'):
        path.mkdir(parents=True,exist_ok=True)
    m=materials()
    scenes=[]
    for key,d in ROOMS:
        scene=bpy.data.scenes.new(f'{d:03d} m • {key}')
        bpy.context.window.scene=scene
        group=bpy.data.collections.new(f'{key} shared runtime structure')
        scene.collection.children.link(group)
        design(group,key,d,m)
        obj=bake_mesh(group,'Room_'+key)
        if '--review-only' not in sys.argv:
            bpy.ops.export_scene.gltf(filepath=str(OUT/'chambers'/f'{key}.glb'),export_format='GLB',
                                      use_selection=True,use_active_scene=True,export_animations=False,
                                      export_image_format='JPEG')
        scenes.append((scene,group,key,d))
    if '--export-only' in sys.argv:
        return
    shots=[]
    for scene,group,key,d in scenes:
        bpy.context.window.scene=scene
        shots.extend(review(scene,group,key,d))
    bpy.context.window.scene=shots[0][0]
    bpy.ops.file.pack_all()
    bpy.context.preferences.filepaths.save_version=0
    bpy.ops.wm.save_as_mainfile(filepath=str(ART/'expedition-chambers.blend'),compress=True)
    if '--render' in sys.argv:
        for scene,cam,path in shots:
            if '--pilot' in sys.argv and not path.name.startswith(('083-', '374-', '719-')):
                continue
            bpy.context.window.scene=scene
            scene.camera=cam
            scene.render.filepath=str(path)
            bpy.ops.render.render(write_still=True)


if __name__=='__main__':
    main()
