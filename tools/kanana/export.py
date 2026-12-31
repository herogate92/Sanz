"""Create an offline arm64 speech pack. Only pinned source files may be imported."""
import hashlib, json, sys, shutil
from pathlib import Path
from types import SimpleNamespace
import torch
import numpy as np
from safetensors.torch import load_file
import onnxruntime as ort

src, out = map(lambda s: Path(s).resolve(), sys.argv[1:3])
assets = out / 'assets/kanana'
assets.mkdir(parents=True, exist_ok=True)
pins = {
    'audio.safetensors':'707215833a5940d71a22bd4cf771a435711630404ce2464ed58d015cf994032f',
    'filters.npy':'8abf12444e0d9c0fd6c5e49f8b977d41e47b51a5eb48d399c232578d3d5e914f',
    'K.gguf':'09c3fa869b01edb3942f301d57bdd02d011210ff89389ffcc87b40e63235539d',
    'ref-modeling_audio.py.txt':'00b9b01ecdeb21bf69b63c57e15eb46f1ed0c8d67269df23bd676ad5390ec343',
    'ref-rope.py.txt':'5fc3519e98b332e0cf841ca03999ac15c744230fac04dd7e5c1ce512a91777d0',
    'ref-config.json.txt':'e5af6ee8749edab77456fa7b4e3f58faac8524a167e80c30b54c443aa6da7f72'
}
for file,digest in pins.items():
    with (src/file).open('rb') as f:
        if hashlib.file_digest(f,'sha256').hexdigest()!=digest:
            raise ValueError(file)
for name in ('rope','modeling_audio'):
    code=(src/f'ref-{name}.py.txt').read_text(encoding='utf8')
    (out/f'ks_{name}.py').write_text(code.replace('from .rope import','from ks_rope import'),encoding='utf8')
sys.path.insert(0,str(out))
from ks_modeling_audio import Kanana2OAudioTower,block_causal_mask
torch.set_num_threads(4)
torch.manual_seed(1)
cfg=json.loads((src/'ref-config.json.txt').read_text())
ac=SimpleNamespace(**cfg['audio_config'])
ac.chunk_frames=6000
tower=Kanana2OAudioTower(ac,SimpleNamespace(**cfg['audio_projector_config']))
tower.load_state_dict({k.removeprefix('model.audio_tower.'):v for k,v in load_file(src/'audio.safetensors').items()},strict=True)
tower.float().eval()

class Encoder(torch.nn.Module):
    def __init__(self):
        super().__init__()
        self.e=tower.encoder
        self.p=tower.projector
        for i,t in enumerate(['full_attention','sliding_attention']):
            cos,sin=self.e._rotary(t,torch.arange(150)[None,:],torch.float32)
            self.register_buffer('cos'+str(i),cos)
            self.register_buffer('sin'+str(i),sin)
    def forward(self,mel):
        # One utterance, padded to the next multiple of eight frames.
        h=mel.unsqueeze(1)
        for conv in (self.e.conv2d1,self.e.conv2d2,self.e.conv2d3):
            h=torch.nn.functional.gelu(conv(torch.nn.functional.pad(h,(2,0,0,0))))
        h=self.e.conv_out(h.permute(0,3,1,2).flatten(2))
        n=h.size(1)
        h=h+self.e.pos_embed.weight[:n]
        mask=block_causal_mask(torch.ones((1,),device=mel.device,dtype=torch.long)*n,n,self.e.block_size,None,mel.device)
        for layer,kind in zip(self.e.layers,ac.layer_types):
            if kind=='full_attention':
                h=layer(h,mask,self.cos0[:,:n,:],self.sin0[:,:n,:])
            else:
                h=layer(h,mask,self.cos1[:,:n,:],self.sin1[:,:n,:])
        return self.p(self.e.norm(h)).squeeze(0)

with torch.inference_mode():
    m=Encoder().eval()
    file=assets/'audio.onnx'
    print('rotary',m.cos0.shape)
    torch.onnx.export(m,torch.randn(1,128,288),str(file),input_names=['mel'],output_names=['tokens'],
        dynamic_axes={'mel':{2:'frames'},'tokens':{0:'tokens_n'}},opset_version=17,dynamo=False)
    session=ort.InferenceSession(str(file),providers=['CPUExecutionProvider'])
    for n in (3,13,36,37,74,150):
        x=torch.randn(1,128,n*8)
        x[:,:,-3:]=0
        ref=tower.projector(tower.encoder(x,[n]))[0].numpy()
        actual=session.run(None,{'mel':x.numpy()})[0]
        err=np.mean(abs(actual-ref))
        print(n,actual.shape,err)
        assert actual.shape==ref.shape and err<0.001
    np.load(src/'filters.npy',allow_pickle=False).astype(np.float32).tofile(assets/'filters.f32')
    shutil.copyfile(src/'K.gguf',assets/'K.gguf')
    with file.open('rb') as f: print('ONNX SHA256',hashlib.file_digest(f,'sha256').hexdigest())
