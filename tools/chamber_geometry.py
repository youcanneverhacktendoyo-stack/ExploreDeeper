"""Common physical contours for the 720 m cave and its support sockets.

Coordinates are Blender metres: lateral x, forward y, negative z is depth.
Each contour encloses the playable shaft; the side lobes are real cave volume.
"""
import math
import struct

SIZE, COUNT = 24.32, 31
SIDES, ROWS = 96, 44
RX, RZ = 7.15, 7.85
BOUNDARIES = (80, 160, 250, 360, 460, 560, 660)
HALF = (19, 22, 25, 26, 22, 24, 25)
FLOOR = 720.08
PROFILES = ('karst gallery', 'cold trap', 'mine crosscut', 'basalt slot',
            'fault planes', 'buried cistern', 'service hall', 'terminal chamber')


def mix(a, b, t):
    return a + (b-a)*t


def ease(t):
    t = max(0., min(1., t))
    return t*t*(3-2*t)


def band(d):
    for i, (b, h) in enumerate(zip(BOUNDARIES, HALF)):
        if d < b-h:
            return i, i, 0.
        if d <= b+h:
            return i, i+1, ease((d-b+h)/(2*h))
    return 7, 7, 0.


def pocket(d, center, roof, sill):
    return ease((d-center+roof)/(.73*roof)) * ease((center+sill-d)/(.72*sill))


def wedge(a, center, half_angle):
    delta = abs(math.atan2(math.sin(a-center), math.cos(a-center)))
    return ease(1.-delta/half_angle)


def section_radius(a, yaw, x, y, exponent):
    return (abs(math.cos(a-yaw)/x)**exponent +
            abs(math.sin(a-yaw)/y)**exponent) ** (-1/exponent)


def noise(a, d, scales=(1.,1.,1.)):
    # Oblique, independent wavelengths; no identical horizontal bricks or full rings.
    return (scales[0] * (.31*math.sin(3*a+d*.31)+.19*math.sin(5*a-d*.43)) +
            scales[1] * (.14*math.sin(11*a-d*.71)+.11*math.cos(17*a+d*.67)) +
            scales[2] * (.071*math.sin(29*a+d*.62)+.043*math.sin(37*a-d*.81)))


def signature(i, a, d):
    if i == 0:
        yaw = .25+.36*math.sin(d*.056)
        r = section_radius(a, yaw, 7.5, 8.6, 2.1)
        r += 8.8*pocket(d,40,21,23)*wedge(a,1.39,.98)
        r += 3.4*pocket(d,62,13,11)*wedge(a,3.81,.82)
        return r+noise(a,d) + .18*math.sin(d*1.2+5*math.cos(a+.5))
    if i == 1:
        r = section_radius(a, -.38, 7.4, 9.1, 2.55)
        cold = max(pocket(d,89,18,27),.88*pocket(d,129,20,24))
        r += 9.9*cold*wedge(a,1.9+.24*math.sin(d*.039),1.12)
        r += 3.3*pocket(d,122,24,29)*wedge(a,-.68,.76)
        return r+noise(a,d,(.54,.61,.6))+.23*(.5+.5*math.cos(19*a-.16*d))**3
    if i == 2:
        r = section_radius(a, 0, 7.15, 7.65, 10)
        gallery = max(pocket(d,175,17,13), .88*pocket(d,218,15,12))
        r += 9.2*gallery*wedge(a,1.56,.69)
        r += 5.6*pocket(d,195,11,13)*wedge(a,-1.54,.62)
        return r+noise(a,d,(.32,.35,.44))
    if i == 3:
        twist = .16*math.sin(d*.032)
        r = section_radius(a, twist, 6.67, 12.9, 5.3)
        r += 5.1*pocket(d,284,23,30)*wedge(a,1.6,.68)
        r += 2.8*pocket(d,333,19,18)*wedge(a,-1.65,.89)
        return r+noise(a,d,(.46,.77,.76))+.31*abs(math.sin(23*a+.085*d))
    if i == 4:
        # Two opposing shoulders step in near the fault; a diagonal tear opens up the far face.
        yaw = .57+.20*math.sin(d*.042)
        r = section_radius(a,yaw,7.33,9.7,6)
        r += 7.8*pocket(d,392,27,38)*wedge(a,1.11+.009*(d-392),.68)
        r += 2.9*math.sin(d*.062)**2*wedge(a,3.85,.98)
        r += .48*math.tanh(5*math.sin(3*a+d*.112))
        return r+noise(a,d,(.63,.77,.75))
    if i == 5:
        r = section_radius(a,.18,8.05,8.4,5.5)
        r += 9.85*pocket(d,482,20,25)*wedge(a,1.58,.90)
        r += 5.7*pocket(d,530,13,18)*wedge(a,.43,.88)
        return r+noise(a,d,(.32,.43,.41))
    if i == 6:
        hall = max(pocket(d,584,18,15),.68*pocket(d,627,16,23))
        r = section_radius(a,-.10,7.36+hall*2.1,8.4+hall*4.6,6.8)
        r += 4.4*hall*wedge(a,1.47,.79)
        return r+noise(a,d,(.45,.52,.48))
    # Tall black-rock vault, constricted throat then a much larger floor-bearing terminal volume.
    high = pocket(d,673,18,21)
    dome = ease((d-695)/22.)
    yaw = -.27
    r = section_radius(a,yaw,7.65+high*3.0+dome*5.25,8.1+high*3.1+dome*6.7,2.5)
    r += 4.8*high*wedge(a,2.05,1.21)+5.2*dome*wedge(a,1.57,1.0)
    return r+noise(a,d,(.98,1.02,1.05))


def mineral_vein(a,d,r):
    """Quartz exposed inside a torn parting, evaluated on the continuous bedrock."""
    if abs(d-374.7)>6 or math.sin(a)<.40:
        return 0.,0.
    x=r*math.cos(a)
    window=ease((7.45-abs(x))/2.1)*ease((math.sin(a)-.40)/.27)
    offset=d-(374.75-.29*x+.33*math.sin(x*.84)+.09*math.sin(x*3.4))
    width=.51+.14*math.sin(x*1.26)+.07*math.cos(x*5.4)
    quartz=(1-ease((abs(offset)-.07)/width))*window
    shattered=(1-ease(abs(offset)/1.38))*window
    return quartz,shattered


def contour(angle, depth):
    upper, lower, blend = band(depth)
    a = angle
    target = mix(signature(upper,a,depth),signature(lower,a,depth),blend)
    # Match the previous well connection at the first metre, keep a smooth opening after it.
    throat = section_radius(a,0,RX,RZ,2)
    r = mix(throat, max(throat*.91,target), ease((depth-.7)/13))
    quartz,shattered=mineral_vein(a,depth,r)
    r += .21*shattered - .075*quartz
    return r*math.cos(a),r*math.sin(a),-depth


def wall_ring(depth):
    return [contour(i*math.tau/SIDES,depth) for i in range(SIDES)]


def write_wall_profile(path):
    step=SIZE/ROWS
    rows=COUNT*ROWS+1
    content=bytearray(struct.pack('<4sIIf',b'EDW2',SIDES,rows,step))
    for row in range(rows):
        for x,forward,_ in wall_ring(row*step):
            content.extend(struct.pack('<ff',x,-forward))
    path.write_bytes(content)


def wall_side_at(x, depth, side):
    ring = wall_ring(depth)
    cuts = [
        p[1]+(q[1]-p[1])*(x-p[0])/(q[0]-p[0])
        for p,q in zip(ring,ring[1:]+ring[:1])
        if min(p[0],q[0]) <= x < max(p[0],q[0])
    ]
    return (max(cuts) if side > 0 else min(cuts)) if cuts else 0.
