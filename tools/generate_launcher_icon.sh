#!/bin/sh
set -eu
root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

# Back layer: geological depth bands and warm mantle glow.
magick -size 1024x1024 xc:none \
  -fill '#07131e' -draw 'roundrectangle 44,44 980,980 220,220' \
  -fill '#173d48' -draw "path 'M 55,300 C 250,235 405,345 610,275 C 765,225 890,250 970,300 L 970,455 C 770,410 620,505 425,435 C 250,375 140,445 55,420 Z'" \
  -fill '#254c50' -draw "path 'M 55,430 C 250,365 405,475 610,405 C 765,355 890,380 970,430 L 970,555 C 770,510 620,605 425,535 C 250,475 140,545 55,520 Z'" \
  -fill '#512520' -draw "path 'M 55,555 C 250,495 405,605 610,535 C 765,485 890,510 970,560 L 970,720 C 770,670 620,765 425,695 C 250,635 140,705 55,680 Z'" \
  -fill '#9f351c' -draw "path 'M 55,680 C 250,620 405,730 610,660 C 765,610 890,635 970,685 L 970,850 C 770,800 620,895 425,825 C 250,765 140,835 55,810 Z'" \
  -fill '#f36a24' -draw 'circle 512,810 774,810' -blur 0x34 \
  "$tmp/back.png"

# Front layer: fractured ruin rim, luminous runes, and a readable black abyss.
magick -size 1024x1024 xc:none \
  -fill '#14232b' -stroke '#5f7777' -strokewidth 20 -draw 'circle 512,500 854,500' \
  -fill '#02040a' -stroke '#65d9ce' -strokewidth 18 -draw 'circle 512,507 779,507' \
  -fill '#07101b' -stroke none -draw 'circle 512,512 726,512' \
  -fill '#ea5a22' -draw 'circle 512,655 624,655' -blur 0x22 \
  -fill '#02040a' -draw 'circle 512,520 674,520' \
  -fill '#9effee' -stroke none \
  -draw 'polygon 500,166 524,166 535,220 489,220' \
  -draw 'polygon 240,390 265,372 300,410 272,444' \
  -draw 'polygon 759,390 784,410 752,447 723,414' \
  -draw 'polygon 312,710 340,691 365,734 332,754' \
  -draw 'polygon 686,691 714,710 690,754 657,734' \
  -fill '#273a40' -stroke '#0b151b' -strokewidth 10 \
  -draw 'polygon 150,260 270,150 385,190 335,300 220,345' \
  -draw 'polygon 654,188 770,150 875,270 805,352 690,296' \
  -draw 'polygon 152,650 260,704 330,818 205,865 120,770' \
  -draw 'polygon 694,812 760,700 874,650 907,780 815,866' \
  "$tmp/front.png"

magick "$tmp/back.png" "$tmp/front.png" -compose over -composite -depth 8 "$root/app/src/main/res/mipmap-xxxhdpi/ic_spatial_launcher.png"
magick "$tmp/front.png" -resize 1424x1424 -depth 8 "$root/app/src/main/res/drawable/ic_launcher_foreground.png"
magick "$tmp/back.png" -depth 8 "$root/app/src/main/res/drawable/icon_3d_layer_0.png"
magick "$tmp/front.png" -depth 8 "$root/app/src/main/res/drawable/icon_3d_layer_1.png"
magick "$tmp/back.png" -alpha extract -threshold 4% -depth 8 "$root/app/src/main/res/drawable/icon_3d_sdf_0.png"
magick "$tmp/front.png" -alpha extract -threshold 4% -depth 8 "$root/app/src/main/res/drawable/icon_3d_sdf_1.png"
