#!/bin/zsh
# see.sh 脚本.mjs 宽 高 [参数...]：跑脚本生成网页，用本机的 Chrome 截成 out/$WHO/脚本.jpg（长边不超过 1600）
cd ${0:a:h}; N=${1%.mjs}; O=out/${WHO:-me}; D=$(mktemp -d)
node $1 ${@:4} || exit 1
rm -f $O/$N.png
"/Applications/Google Chrome.app/Contents/MacOS/Google Chrome" --headless=new --user-data-dir=$D --hide-scrollbars --enable-unsafe-swiftshader --window-size=$2,$(($3+150)) --screenshot=$PWD/$O/$N.png "file://$PWD/$O/$N.html" >/dev/null 2>&1 &
for i in {1..100}; do [ -s $O/$N.png ] && break; sleep .3; done; sleep .6; pkill -f "user-data-dir=$D"; sleep .5; rm -rf $D 2>/dev/null
python3 - $O/$N $2 $3 <<'P'
import sys; from PIL import Image
n,w,h=sys.argv[1],int(sys.argv[2]),int(sys.argv[3]); i=Image.open(n+'.png').convert('RGB').crop((0,0,w,h)); k=min(1,1600/max(w,h)); i.resize((round(w*k),round(h*k)),Image.LANCZOS).save(n+'.jpg',quality=82)
P
stat -f "%N %z" $O/$N.jpg; rm -f $O/$N.png
