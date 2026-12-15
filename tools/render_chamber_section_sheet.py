"""Generate a comparison of actual shipped chamber cross-sections from the EDW2 profile."""
from html import escape
from pathlib import Path
import struct

ROOT = Path(__file__).resolve().parents[1]
ASSET = ROOT / 'app/src/main/assets/models/expedition/wall_profile.bin'
OUT = ROOT / 'artifacts/expedition-chamber-sections.svg'
STATIONS = (
    ('石灰岩侧洞',40), ('冷阱冰洞',104), ('矿井横巷',175), ('玄武岩裂谷',289),
    ('花岗岩断层',390), ('地下蓄水室',482), ('地热检修厅',584), ('地心终点厅',719),
)


def text(x,y,words,size=19,color='#cad5d3',extra=''):
    return f'<text x="{x}" y="{y}" fill="{color}" font-size="{size}" {extra}>{escape(words)}</text>'


def main():
    data = ASSET.read_bytes()
    magic, spokes, rows, step = struct.unpack_from('<4sIIf', data)
    assert magic == b'EDW2'
    values = struct.unpack_from(f'<{spokes*rows*2}f', data, 16)
    lines = ['<svg xmlns="http://www.w3.org/2000/svg" width="1280" height="815" viewBox="0 0 1280 815">',
             '<rect width="1280" height="815" fill="#10191b"/>',
             '<g font-family="PingFang SC, Source Han Sans SC, system-ui, sans-serif">',
             text(42,58,'地心远征 · 八层井道横截面',34,'#f1f5ec'),
             text(43,94,'直接取自 APK 井壁网格的采样数据｜统一比例｜青色为洞室；圆点为下落区中心',18),
             text(1230,94,'米制单位',16,extra='text-anchor="end"')]
    for i,(name,depth) in enumerate(STATIONS):
        row=round(depth/step)
        v=[values[2*(row*spokes+spoke):2*(row*spokes+spoke)+2] for spoke in range(spokes)]
        area=abs(sum(x*t-z*s for (x,z),(s,t) in zip(v,v[1:]+v[:1]))/2)
        cardx, cardy=42+302*(i%4),128+324*(i//4)
        cx,cy=cardx+142,cardy+169
        scale=6.12
        coords=' '.join(f'{cx+x*scale:.2f},{cy+z*scale:.2f}' for x,z in v)
        lines.extend((f'<rect x="{cardx}" y="{cardy}" width="286" height="302" rx="13" fill="#19262a" stroke="#334246"/>',
                      text(cardx+18,cardy+33,name,20,'#f4f6ef'),
                      text(cardx+264,cardy+33,f'{depth} m',16,'#93b3b4','text-anchor="end"')))
        for g in (-15,-10,-5,0,5,10,15):
            xi,zi=cx+g*scale,cy+g*scale
            lines.append(f'<path d="M{xi:.2f} {cy-21*scale:.2f}v{37*scale:.2f} M{cx-21*scale:.2f} {zi:.2f}h{42*scale:.2f}" fill="none" stroke="#283a3e" stroke-width="1"/>')
        lines.extend((f'<polygon points="{coords}" fill="#225b61" fill-opacity=".72" stroke="#9adad8" stroke-width="2"/>',
                      f'<circle cx="{cx}" cy="{cy}" r="3.6" fill="#e5f4ed"/>',
                      text(cardx+18,cardy+279,f'{area:.0f} m²',18,'#c7e9e7')))
    lines.extend((text(42,786,'剖切深度为各层代表点；过层处的真实网格逐渐接续。',16,'#8ba3a5'),
                  '</g></svg>'))
    OUT.write_text('\n'.join(lines),encoding='utf-8')


if __name__ == '__main__':
    main()
