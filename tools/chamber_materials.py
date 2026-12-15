"""Scan-based cave materials with portable glTF roughness and tangent normals."""
from pathlib import Path
import subprocess

from build_geological_expedition import ART, OPT, surface, texture


def scan(name, asset='Rock048', roughness=.78, normal=.64, tint=None):
    stem=ART/'chamber-materials'/f'{asset}_1K-JPG'
    source=Path(f'{stem}_Color.jpg')
    albedo=texture(source,'cave-scan')
    if tint:
        tagged=OPT/f'{asset}-{tint}-tone.jpg'
        if not tagged.exists():
            tones={'calcite':('86,78,100','#a5612c','16'),
                   'ice':('97,57,100','#5f97b4','19'),
                   'masonry':('91,78,100','#8b7250','17')}
            modulation,color,weight=tones[tint]
            subprocess.run(['magick',str(albedo),'-modulate',modulation,'-fill',color,
                            '-colorize',weight,'-quality','88',str(tagged)],check=True)
        albedo=tagged
    return surface(name,(.39,.38,.36),roughness,maps=(albedo,stem),normal_scale=normal)


def substrate():
    return scan('Photogrammetric fractured rock substrate',normal=.68)
