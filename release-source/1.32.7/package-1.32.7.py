import argparse,hashlib,struct,zipfile,zlib,pathlib,json
from copy import copy
BASE_SHA='2ce761254d0b62ca28b73532bbd770a4d1ea7415e5aa9f1782eb622daba80afe'
old=b'1.32.6';new=b'1.32.7'
def manifest(b):
 x=bytearray(b);pos=8;resources=[];count=0
 while pos+8<=len(x):
  typ,h,n=struct.unpack_from('<HHI',x,pos);assert n>=8 and pos+n<=len(x)
  if typ==0x180:resources=list(struct.unpack_from('<'+'I'*((n-h)//4),x,pos+h))
  if typ==0x102:
   ext=pos+h;start,size,num=struct.unpack_from('<HHH',x,ext+8)
   for i in range(num):
    off=ext+start+i*size;name=struct.unpack_from('<I',x,off+4)[0]
    if name<len(resources) and resources[name]==0x0101021b:
     assert x[off+15]==0x10 and struct.unpack_from('<I',x,off+16)[0]==63
     struct.pack_into('<I',x,off+16,64);count+=1
  pos+=n
 assert count==1
 o=old.decode().encode('utf-16le');v=new.decode().encode('utf-16le');assert x.count(o)==1
 return bytes(x).replace(o,v)
def dex(b,count,src=old):
 assert b.startswith(b'dex\n') and b.count(src)==count,(b[:8],b.count(src))
 x=bytearray(b.replace(src,new));x[12:32]=hashlib.sha1(x[32:]).digest();struct.pack_into('<I',x,8,zlib.adler32(x[12:])&0xffffffff);return bytes(x)
if __name__=='__main__':
 p=argparse.ArgumentParser();p.add_argument('--base',required=True);p.add_argument('--dex',required=True);p.add_argument('--old-app',required=True);p.add_argument('--old-build',required=True);p.add_argument('--out',default='Ferrous-1.32.7-unsigned.apk');a=p.parse_args()
 assert hashlib.sha256(pathlib.Path(a.base).read_bytes()).hexdigest()==BASE_SHA
 d3=pathlib.Path(a.dex).read_bytes();d3=dex(d3,3)
 asset=pathlib.Path(a.old_app).read_bytes();build=pathlib.Path(a.old_build).read_bytes()
 assert hashlib.sha256(asset).hexdigest()=='9b82db010202523045b690e9aacf4ad330d933533c739a1f660acfa27799c55a'
 assert hashlib.sha256(build).hexdigest()=='3b3baff5e57adf3c9d3ac94be5a6c8f6078316ff69333205ca1de995a835a9af'
 assert json.loads(build)['assets']['app.imy']==hashlib.sha1(asset).hexdigest()
 with zipfile.ZipFile(a.base) as src,zipfile.ZipFile(a.out,'w') as out:
  for info in src.infolist():
   name=info.filename
   if name.startswith('META-INF/') and name.upper().endswith(('.RSA','.SF','.DSA','.EC','MANIFEST.MF')):continue
   data=src.read(name)
   if name=='AndroidManifest.xml':data=manifest(data)
   elif name=='classes3.dex':data=d3
   elif name=='classes6.dex':data=dex(data,1)
   elif name=='assets/chaquopy/app.imy':data=asset
   elif name=='assets/chaquopy/build.json':data=build
   out.writestr(copy(info),data)
 print('1.32.7 code64 with exact 1.30.1 Python assets and selected native playback classes; all unrelated payloads retained.')
