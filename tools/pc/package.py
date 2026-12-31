"""Stage the dependency closure as JNI libraries. Preload by SONAME, leaves first."""
from pathlib import Path
import struct
import shutil

def dynamic(path):
    data = path.read_bytes()
    if data[:6] != b'\x7fELF\x02\x01' or struct.unpack_from('<H',data,18)[0] != 183:
        raise ValueError(path)
    base = struct.unpack_from('<Q',data,40)[0]
    count = struct.unpack_from('<H',data,60)[0]
    sections = [struct.unpack_from('<IIQQQQIIQQ',data,base+i*64) for i in range(count)]
    name, deps = path.name, []
    for sec in sections:
        if sec[1] != 6:
            continue
        start = sections[sec[6]][4]
        for p in range(sec[4],sec[4]+sec[5],16):
            kind, value = struct.unpack_from('<QQ',data,p)
            if kind not in (1,14):
                continue
            field = data[start+value:data.index(0,start+value)].decode()
            if kind == 1:
                deps.append(field)
            else:
                name = field
    return name, deps

assets = Path('assets')
jni = Path('jni/arm64-v8a')
jni.mkdir(parents=True,exist_ok=True)
assets.mkdir(exist_ok=True)
files = {}
for path in [*Path('native/lib').glob('lib*.so*'),
             *Path('native/lib/pulseaudio').glob('libpulsecommon-*.so'),
             Path('libsanzpc.so')]:
    # These three Android sysroot linker scripts contain only INPUT(-lc).
    if not path.is_file() or path.name in {"libpthread.so","librt.so","libutil.so"}:
        continue
    name, deps = dynamic(path)
    files[name] = (path,deps)
system = set('libc.so libm.so libdl.so libz.so liblog.so libandroid.so libOpenSLES.so libaaudio.so libmediandk.so libGLESv2.so libEGL.so libvulkan.so libjnigraphics.so libstdc++.so'.split())
staged = {}
def visit(name):
    if name in system or name in staged:
        return
    path,deps = files[name]
    for dep in deps:
        visit(dep)
    # PackageManager extracts files with a lib*.so basename only.
    filename = name if name.endswith('.so') else name.replace('.so.','_v') + '.so'
    shutil.copyfile(path,jni/filename)
    staged[name]=filename
visit('libsanzpc.so')
shutil.copyfile('native/lib/ossl-modules/legacy.so',jni/'libsanzlegacy.so')
for old in jni.glob('lib*.so'):
    if old.name not in staged.values() and old.name != 'libsanzlegacy.so':
        old.unlink()
(assets/'sanzpc-libs.txt').write_text('\n'.join(staged.values())+'\n',encoding='ascii')
print('Staged',len(staged),'ARM64 libraries')
