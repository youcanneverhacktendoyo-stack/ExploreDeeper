"""Create deterministic, short mono boot impacts for the four deck surfaces."""
import math
from pathlib import Path
import random
import struct
import wave

RATE = 48000
OUT = Path(__file__).resolve().parents[1] / 'app/src/main/assets/audio'
PROFILES = {
    'rock': ([(76,.043,.29),(182,.027,.09),(562,.012,.034)], .42,.041,.22),
    'ice': ([(104,.036,.21),(372,.033,.10),(1197,.052,.080),(2381,.034,.040)], .51,.025,.26),
    'wood': ([(61,.068,.28),(128,.050,.18),(238,.042,.10),(443,.026,.044)], .25,.047,.26),
    'metal': ([(101,.049,.20),(287,.066,.18),(633,.088,.080),(1019,.063,.050),(1690,.044,.025)], .22,.027,.32),
}


def synth(mode, profile):
    modes, grit, grip, length = profile
    rng = random.Random(41 + sum(map(ord,mode)))
    out = bytearray()
    low = coarse = 0.
    for i in range(round(length*RATE)):
        t = i/RATE
        noise = rng.uniform(-1.,1.)
        low += .36*(noise-low)
        coarse += .09*(noise-coarse)
        attack = min(1.,t/.0015)
        body = sum(gain*math.sin(math.tau*f*t)*math.exp(-t/decay) for f,decay,gain in modes)
        sole = .32*coarse*math.exp(-t/.033)+.14*math.sin(2*math.pi*48*t)*math.exp(-t/.039)
        grains = (low-.8*coarse)*grit*math.exp(-t/grip)
        heel = t-.043
        scuff = .095*low*math.exp(-heel/.032)*min(1.,heel/.005) if heel>0 else 0.
        echo = .036*math.sin(math.tau*modes[0][0]*(t-.081))*math.exp(-(t-.081)/.045) if t>.081 else 0.
        signal = math.tanh((attack*(body+sole+grains)+scuff+echo)*1.78)
        out.extend(struct.pack('<h',round(32767*signal*min(1.,(length-t)/.028))))
    with wave.open(str(OUT/f'landing_surface_{mode}.wav'),'wb') as track:
        track.setparams((1,2,RATE,0,'NONE','not compressed'))
        track.writeframes(out)


if __name__ == '__main__':
    for mode,profile in PROFILES.items():
        synth(mode,profile)
