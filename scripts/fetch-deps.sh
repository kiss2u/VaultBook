#!/usr/bin/env bash
# Fetch binary dependencies not stored in git: zxing-cpp Android AAR,
# Kotlin stdlib, and generate launcher PNGs from scratch.
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p app/libs app/src/main/jniLibs/arm64-v8a
if [ ! -f app/libs/zxingcpp-classes.jar ] || [ ! -f app/src/main/jniLibs/arm64-v8a/libzxingcpp_android.so ]; then
  curl -fsSL -o /tmp/zxingcpp.aar https://repo1.maven.org/maven2/io/github/zxing-cpp/android/3.2.2/android-3.2.2.aar
  python3 - <<'PY'
import zipfile
z=zipfile.ZipFile('/tmp/zxingcpp.aar')
open('app/libs/zxingcpp-classes.jar','wb').write(z.read('classes.jar'))
for n in z.namelist():
    if n.endswith('arm64-v8a/libzxingcpp_android.so'):
        open('app/src/main/jniLibs/arm64-v8a/libzxingcpp_android.so','wb').write(z.read(n))
PY
fi
if [ ! -f app/libs/kotlin-stdlib-2.4.20.jar ]; then
  curl -fsSL -o app/libs/kotlin-stdlib-2.4.20.jar https://repo1.maven.org/maven2/org/jetbrains/kotlin/kotlin-stdlib/2.4.20/kotlin-stdlib-2.4.20.jar
fi
python3 - <<'PY'
# Generate simple launcher PNGs (solid rounded-square look) with stdlib only.
import struct, zlib, os
def png(path, size):
    raw=b''
    for y in range(size):
        raw+=b'\x00'+bytes([0x2E,0x7D,0x5B,0xFF])*size
    def chunk(t,d):
        c=struct.pack('>I',len(d))+t+d
        return c+struct.pack('>I',zlib.crc32(t+d)&0xffffffff)
    data=b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',size,size,8,6,0,0,0))+chunk(b'IDAT',zlib.compress(raw))+chunk(b'IEND',b'')
    os.makedirs(os.path.dirname(path),exist_ok=True)
    if not os.path.exists(path): open(path,'wb').write(data)
for d,s in [('mdpi',48),('hdpi',72),('xhdpi',96),('xxxhdpi',192)]:
    png(f'app/src/main/res/mipmap-{d}/ic_launcher.png',s)
    png(f'app/src/main/res/mipmap-{d}/ic_launcher_round.png',s)
PY
