from pathlib import Path
import re, sys, struct, zipfile, hashlib
base=Path('base.apk')
if hashlib.sha256(base.read_bytes()).hexdigest() != '2ce4308a508ed8d61ffff577fe4fce4fd50fb750d51a448c3f9ccd1562d91e87':
    raise SystemExit('wrong base')
def hook():
    p=Path('decoded/smali_classes3/com/ferrous/music/MainActivity.smali')
    text=p.read_text()
    match=re.search(r'(?m)^\.method [^\n]*\bsettings\(Landroid/widget/LinearLayout;\)V\n[\s\S]*?^\.end method',text)
    if not match: raise ValueError('settings method not found')
    method=match.group()
    loc=re.search(r'(?m)^\s*\.locals (\d+)\s*$',method)
    if not loc or int(loc.group(1)) < 3:
        raise ValueError('insufficient scratch registers')
    injection='''

    move-object/from16 v1, p0
    move-object/from16 v2, p1
    iget-object v0, v1, Lcom/ferrous/music/MainActivity;->subPage:Ljava/lang/String;
    invoke-static {v1, v2, v0}, Lcom/ferrous/music/AboutDeveloper;->intercept(Landroid/app/Activity;Landroid/widget/LinearLayout;Ljava/lang/String;)Z
    move-result v0
    if-eqz v0, :ferrous_original_settings
    return-void
    :ferrous_original_settings
'''
    # Parameter debug annotations must stay at the top. Insert before first
    # executable instruction, after all .param / annotation / .line directives.
    pos=re.search(r'(?m)^    (?:[a-z][a-z0-9/-]*)(?: |$)',method[loc.end():])
    if not pos: raise ValueError('no instructions')
    at=loc.end()+pos.start()
    p.write_text(text[:match.start()]+method[:at]+injection+method[at:]+text[match.end():])
    print('Patched settings entry, original branch remains reachable')
def package():
    with zipfile.ZipFile(base) as src, zipfile.ZipFile('unsigned.apk','w') as dst, zipfile.ZipFile('assembled.apk') as assembled:
        for info in src.infolist():
            n=info.filename
            if re.match(r'META-INF/[^/]+\.(SF|RSA|DSA|EC)$',n,re.I) or n.upper()=='META-INF/MANIFEST.MF':continue
            if n=='classes3.dex': data=assembled.read(n)
            elif n=='AndroidManifest.xml':
                data=bytearray(src.read(n)); a='1.30.0'.encode('utf-16le'); b='1.30.1'.encode('utf-16le')
                assert data.count(a)==1
                assert struct.unpack_from('<I',data,3744)[0]==46
                data=data.replace(a,b);struct.pack_into('<I',data,3744,47)
            else: data=src.read(n)
            dst.writestr(info,data)
        dst.write('helper/classes.dex','classes4.dex',compress_type=zipfile.ZIP_DEFLATED)
        for p in sorted(Path('app/src/main/assets/developer').iterdir()):
            dst.write(p,'assets/developer/'+p.name,compress_type=zipfile.ZIP_DEFLATED)
    with zipfile.ZipFile(base) as a,zipfile.ZipFile('unsigned.apk') as b:
        changed=[n for n in a.namelist() if n in b.namelist() and a.read(n)!=b.read(n)]
        print('Original entries changed:', changed)
        assert set(changed)=={'AndroidManifest.xml','classes3.dex'}
        assert b.testzip() is None
if sys.argv[1]=='hook':hook()
else:package()
