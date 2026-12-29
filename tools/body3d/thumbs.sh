#!/bin/zsh
# thumbs.sh app的assets/body3d目录 深色模式下黑色器械的颜色(r,g,b)
cd ${0:a:h}; O=out/${WHO:-me}; S=($(node thumbs.mjs $2)) || exit 1
one() {
  local n=$1 D=$(mktemp -d); rm -f $O/$n.png
  "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome" --headless=new --user-data-dir=$D --hide-scrollbars --default-background-color=00000000 --enable-unsafe-swiftshader --window-size=$S[1],$(($S[2]+200)) --screenshot=$PWD/$O/$n.png "file://$PWD/$O/$n.html" >/dev/null 2>&1 &
  for i in {1..150}; do [ -s $O/$n.png ] && break; sleep .3; done; sleep .8; pkill -f "user-data-dir=$D"; sleep .5; rm -rf $D 2>/dev/null
  python3 - $O/$n.png $2/$n $O/thumbs.txt <<'P'
import sys, shutil
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from PIL import Image
sheet, out, ids = Image.open(sys.argv[1]).convert("RGBA"), Path(sys.argv[2]), open(sys.argv[3]).read().split()
shutil.rmtree(out, ignore_errors=True); out.mkdir(parents=True)
def cut(job):
    i, n = job; x, y = i % 14 * 240, i // 14 * 240
    sheet.crop((x, y, x + 240, y + 240)).resize((192, 192), Image.LANCZOS).save(out / f"{n}.webp", quality=80, method=6)
with ThreadPoolExecutor(8) as pool: list(pool.map(cut, enumerate(ids)))
print(out.name, len(ids), sum(f.stat().st_size for f in out.iterdir()) // 1024, "KB")
P
}
one thumbs $1 & one thumbs-dark $1 & wait
