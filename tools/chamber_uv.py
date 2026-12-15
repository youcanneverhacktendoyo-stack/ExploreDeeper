"""Continuous arc-length coordinates for the sampled rock courses."""
import math

TILES_PER_RING = 18
DEPTH_SCALE = .32


def ring_uv(ring, depth):
    edges = [math.dist(a, b) for a, b in zip(ring, ring[1:] + ring[:1])]
    length = sum(edges)
    walk = 0.
    uv = []
    for i, edge in enumerate(edges+[0.]):
        angle = i * math.tau / len(ring)
        # Keep one integer seam and avoid a strong axial twist. Two thirds of
        # the coordinate follows actual wall distance; the remainder damps shear
        # where a pocket changes circumference sharply between adjacent rings.
        u = TILES_PER_RING * (.70*walk/length + .30*i/len(ring))
        u += .012*depth + .09*math.sin(2*angle+depth*.041)
        v = DEPTH_SCALE*depth + .14*math.sin(2*angle+depth*.053)
        uv.append((u,v))
        walk += edge
    return uv


def legacy_uv(count, depth):
    result=[]
    for i in range(count+1):
        a=i*math.tau/count
        u=11*i/count+.029*depth+.48*math.sin(3*a+depth*.12)+.19*math.cos(5*a-depth*.09)
        v=depth*.27+.65*math.sin(a+.041*depth)+.33*math.sin(3*a-.087*depth)
        result.append((u,v))
    return result


def distortion(ring, next_ring, uv, next_uv):
    """Aspect ratio of metre-to-UV magnification, independent of uniform texel density."""
    for i,p in enumerate(ring):
        q=ring[(i+1)%len(ring)]
        r=next_ring[i]
        a=[b-c for b,c in zip(q,p)]
        b=[b-c for b,c in zip(r,p)]
        aa=math.sqrt(sum(x*x for x in a))
        along=sum(x*y for x,y in zip(a,b))/aa
        across=math.sqrt(sum(x*x for x in b)-along*along)
        s,t=uv[i]; u,v=uv[i+1]; w,k=next_uv[i]
        x=(u-s)/aa; y=(v-t)/aa
        z=(w-s-along*x)/across; j=(k-t-along*y)/across
        det=x*j-y*z
        trace=x*x+y*y+z*z+j*j
        major=(trace+math.sqrt(max(0.,trace*trace-4*det*det)))*.5
        yield major/max(abs(det),1e-12),det
