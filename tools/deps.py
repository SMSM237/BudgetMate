"""Fetch reproducible build inputs. No downloading by the installed app."""
import struct, hashlib, json, os, urllib.request, zipfile, shutil
from pathlib import Path
base=Path(__file__).resolve().parents[1]
cache=base/'build/deps'
assets=base/'build/ml/assets'
cache.mkdir(exist_ok=True,parents=True)
assets.mkdir(exist_ok=True,parents=True)
def fetch(name,source,digest):
    dest=cache/name
    def check(p):
        with p.open('rb') as f: return hashlib.file_digest(f,'sha256').hexdigest()==digest
    if dest.exists() and check(dest): return dest
    part=cache/(name+'.partial')
    for url in source:
        try:
            print('Getting',name,flush=True)
            with urllib.request.urlopen(url,timeout=180) as response, part.open('wb') as f:
                shutil.copyfileobj(response,f,1024*1024)
            if not check(part):
                raise ValueError('unexpected SHA-256 for '+name)
            part.replace(dest)
            return dest
        except Exception as e:
            print(e)
            part.unlink(missing_ok=True)
    raise SystemExit('Missing or invalid '+str(dest))
def hf(n):
    return ['https://huggingface.co/Xenova/multilingual-e5-small/resolve/'+ref+'/'+n for ref in ['761b726dd34fb83930e26aab4e9ac3899aa1fa78','main']]
def maven(n,suffix,sha):
    artifact=n+'-1.22.0.'+suffix
    return fetch(artifact,['https://'+host+'/maven2/com/microsoft/onnxruntime/'+n+'/1.22.0/'+artifact for host in ['repo.maven.apache.org','repo1.maven.org']],sha)
model=fetch('model.onnx',hf('onnx/model_quantized.onnx'),'f80102d3f2a1229f387d3c81909990d8945513e347b0eab049f7de3c6f98c193')
tok=fetch('tokenizer.json',hf('tokenizer.json'),'0b44a9d7b51c3c62626640cda0e2c2f70fdacdc25bbbd68038369d14ebdf4c39')
aar=maven('onnxruntime-android','aar','04a4617a9c797cf49225595e45b5546081cb34c86ac817581141577d3b7dbfe2')
jar=maven('onnxruntime','jar','41bb3b51b6a2e489cd39f538d5a1c74e4333845ab1ccad63e752b6f19ebeee45')
with zipfile.ZipFile(aar) as z:
    (cache/'android.jar').write_bytes(z.read('classes.jar'))
    for abi in ['arm64-v8a','x86_64']:
        d=base/'build/ml/lib'/abi
        d.mkdir(exist_ok=True,parents=True)
        for lib in ['libonnxruntime.so','libonnxruntime4j_jni.so']:
            (d/lib).write_bytes(z.read('jni/'+abi+'/'+lib))
with zipfile.ZipFile(jar) as z:
    (assets/'ThirdPartyNotices.txt').write_bytes(z.read('ThirdPartyNotices.txt'))
if not (assets/'e5.onnx').exists() or not os.path.samefile(model,assets/'e5.onnx'):
    (assets/'e5.onnx').unlink(missing_ok=True)
    try:os.link(model,assets/'e5.onnx')
    except OSError:shutil.copyfile(model,assets/'e5.onnx')
# Compact unigram vocabulary. Java String ordering is UTF-16 code-unit order.
j=json.loads(tok.read_text())
v=j['model']['vocab']
assert j['model']['type']=='Unigram' and len(v)==250002
pieces=sorted((s.encode('utf-16be'),i,w) for i,(s,w) in enumerate(v) if 4<=i<len(v)-1)
with (assets/'pieces.bin').open('wb') as out:
    out.write(struct.pack('>iii',0x45355431,len(pieces),max(len(s)//2 for s,_,_ in pieces)))
    offset=12+16*len(pieces)
    for s,i,w in pieces:
        out.write(struct.pack('>iiif',offset,len(s)//2,i,w))
        offset+=len(s)
    for s,i,w in pieces: out.write(s)
print('Verified all model and runtime inputs.')
