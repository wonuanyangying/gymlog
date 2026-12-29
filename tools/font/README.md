# 圆体是怎么来的

`app/src/main/res/font/` 里的三个文件由两套开源字体合成：汉字用 [975 圆体](https://github.com/lxgw/975Yuan)，数字和字母用 [Google Sans Flex](https://github.com/googlefonts/googlesans-flex) 的圆角版。都是 OFL 1.1 授权，允许改和打包，合成后的字体改名叫 GymLog Round。许可文件在 `app/src/main/assets/licenses/`。

只收了 GB2312 的 6763 个汉字、app 里用到的字和常用标点，别的字由系统字体补上。

## 重新生成

一般不用。只有想换字体、或者要加进更多汉字时才需要。

1. 下载放到 `tools/font/dl/`：
   - `dl/yuan975/`：975 圆体 26.07.26 的 `LXGW975YuanSC-400W.ttf`、`-500W.ttf`、`-700W.ttf`
   - `dl/gsflex/`：Google Sans Flex v6.000 压缩包里的可变字体 ttf
2. 装工具：`python3 -m venv venv && venv/bin/pip install fonttools brotli skia-pathops uharfbuzz`
3. 要加的字写进 `appchars.txt`。
4. `mkdir -p out && venv/bin/python -I build.py Regular`，再换成 `Medium`、`Bold` 各跑一次，把 `out/` 里的三个 ttf 拷进 `res/font/`。
