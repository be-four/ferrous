from pathlib import Path
import re,difflib
o=Path('old/smali_classes3/com/ferrous/music')
n=Path('latest/smali_classes3/com/ferrous/music')
patch=[]
def replace(s,a,b):
 assert s.count(a)==1,(a,s.count(a))
 return s.replace(a,b)
def meth(s,name):
 m=re.search(r'^\.method '+re.escape(name)+r'\n.*?^\.end method',s,re.M|re.S);assert m,name
 return m.group()
def transfer(name,fn):
 p=n/name;old=p.read_text();new=fn(old)
 assert old!=new,name
 patch.extend(difflib.unified_diff(old.splitlines(True),new.splitlines(True),fromfile='a/'+str(p),tofile='b/'+str(p)))
 p.write_text(new)
def service(current):
 s=(o/'PlaybackService.smali').read_text()
 # Exact current cloud service/start integration.
 s=replace(s,'    invoke-super {p0}, Landroidx/media3/session/MediaSessionService;->onCreate()V\n','''    invoke-super {p0}, Landroidx/media3/session/MediaSessionService;->onCreate()V

    invoke-static {p0}, Lcom/ferrous/music/CloudStudio;->service(Ljava/lang/Object;)V
''')
 start='private final start(Lcom/ferrous/music/Track;Lcom/ferrous/music/PlayMode;)V'
 s=replace(s,meth(s,start),meth(current,start))
 # Preserve device wake lock & pause intent, not selection or cache algorithm.
 s=replace(s,'    invoke-interface {v4, v7}, Landroidx/media3/exoplayer/ExoPlayer;->setHandleAudioBecomingNoisy(Z)V\n','''    invoke-interface {v4, v7}, Landroidx/media3/exoplayer/ExoPlayer;->setHandleAudioBecomingNoisy(Z)V

    invoke-interface {v4, v7}, Landroidx/media3/exoplayer/ExoPlayer;->setWakeMode(I)V
''')
 s=replace(s,'.field private startupRoute:Ljava/lang/String;','.field private playbackIntent:Z\n\n.field private startupRoute:Ljava/lang/String;')
 open_name='private final open(Lcom/ferrous/music/Track;ZZJZ)V'
 m=meth(s,open_name)
 x=replace(m,'    move/from16 v11, p3\n\n    const/4 v0, 0x0','''    move/from16 v11, p3

    invoke-static {v9, v10}, Lcom/ferrous/music/CloudStudio;->playAllowed(Ljava/lang/Object;Ljava/lang/Object;)Z

    move-result v0

    if-nez v0, :play_allowed

    return-void

    :play_allowed
    const/4 v0, 0x1

    iput-boolean v0, v9, Lcom/ferrous/music/PlaybackService;->playbackIntent:Z

    const/4 v0, 0x0''')
 x=replace(x,'    invoke-interface {v0}, Landroidx/media3/exoplayer/ExoPlayer;->clearMediaItems()V\n','''    invoke-interface {v0}, Landroidx/media3/exoplayer/ExoPlayer;->clearMediaItems()V

    const/4 v1, 0x1

    invoke-interface {v0, v1}, Landroidx/media3/exoplayer/ExoPlayer;->setPlayWhenReady(Z)V
''')
 s=replace(s,m,x)
 prep='private final prepareSource(Lcom/ferrous/music/Track;Lcom/ferrous/music/MediaSourceOption;JZLandroidx/media3/exoplayer/source/MediaSource;)V'
 m=meth(s,prep)
 x=replace(m,'    invoke-interface {v1, p5}, Landroidx/media3/exoplayer/ExoPlayer;->setPlayWhenReady(Z)V\n','''    iget-boolean v3, p0, Lcom/ferrous/music/PlaybackService;->playbackIntent:Z

    and-int/2addr p5, v3

    invoke-interface {v1, p5}, Landroidx/media3/exoplayer/ExoPlayer;->setPlayWhenReady(Z)V
''')
 s=replace(s,m,x)
 s += '\n.method public final setPlaybackIntent(Z)V\n    .locals 0\n    iput-boolean p1, p0, Lcom/ferrous/music/PlaybackService;->playbackIntent:Z\n    return-void\n.end method\n'
 return s
transfer('PlaybackService.smali',service)
def listener(current):
 s=(o/'PlaybackService$onCreate$6.smali').read_text()
 name='public onIsPlayingChanged(Z)V'
 m=meth(s,name)
 x=replace(m,'    .line 184\n    iget-object v0, p0, Lcom/ferrous/music/PlaybackService$onCreate$6;->this$0:Lcom/ferrous/music/PlaybackService;\n','''    .line 184
    iget-object v0, p0, Lcom/ferrous/music/PlaybackService$onCreate$6;->this$0:Lcom/ferrous/music/PlaybackService;

    invoke-static {v0, p1}, Lcom/ferrous/music/CloudStudio;->pauseIfBlocked(Ljava/lang/Object;Z)Z

    move-result v0

    if-eqz v0, :policy_allowed

    return-void

    :policy_allowed
    iget-object v0, p0, Lcom/ferrous/music/PlaybackService$onCreate$6;->this$0:Lcom/ferrous/music/PlaybackService;
''')
 s=replace(s,m,x)
 s+='\n.method public onPlayWhenReadyChanged(ZI)V\n    .locals 1\n    iget-object v0, p0, Lcom/ferrous/music/PlaybackService$onCreate$6;->this$0:Lcom/ferrous/music/PlaybackService;\n    invoke-virtual {v0, p1}, Lcom/ferrous/music/PlaybackService;->setPlaybackIntent(Z)V\n    return-void\n.end method\n'
 return s
transfer('PlaybackService$onCreate$6.smali',listener)
transfer('PlaybackService$Commands.smali', lambda _: (o/'PlaybackService$Commands.smali').read_text())
transfer('LocalMusicRepository.smali',lambda _: (o/'LocalMusicRepository.smali').read_text())
def buffer(_):
 s=(o/'WaveBuffer.smali').read_text()
 name='private final allowed()I'
 m=meth(s,name)
 x=replace(m,'    :goto_1\n    return v0','''    :goto_1
    const-string v1, "streaming"

    invoke-static {v1}, Lcom/ferrous/music/CloudStudio;->allowed(Ljava/lang/String;)Z

    move-result v1

    if-nez v1, :allowed

    const/4 v0, 0x0

    :allowed
    return v0''')
 return replace(s,m,x)
transfer('WaveBuffer.smali',buffer)
def prefs(current):
 s=(o/'Preferences.smali').read_text()
 name='public final value(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;'
 m=meth(s,name);x=replace(m,'    .locals 1','    .locals 3')
 x=replace(x,'    :cond_0\n    return-object v0','''    :cond_0
    const-string v1, "wave_prefetch"

    invoke-virtual {v1, p1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v1

    if-eqz v1, :return_value

    const-string v1, "aggressive"

    invoke-virtual {v1, v0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v2

    if-nez v2, :auto

    const-string v1, "moderate"

    invoke-virtual {v1, v0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v2

    if-nez v2, :auto

    const-string v1, "adaptive"

    invoke-virtual {v1, v0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v2

    if-eqz v2, :return_value

    const-string v0, "next"

    goto :return_value

    :auto
    const-string v0, "auto"

    :return_value
    return-object v0''')
 return replace(current,meth(current,name),x)
transfer('Preferences.smali',prefs)
def ui(current):
 old=(o/'MainActivity.smali').read_text()
 name='private final settings(Landroid/widget/LinearLayout;)V'
 m=meth(old,name)
 x=replace(m,'    if-eqz v1, :cond_d\n\n    .line 3722','''    if-eqz v1, :cond_d

    move-object/from16 v0, p0

    move-object/from16 v1, p1

    invoke-static {v0, v1}, Lcom/ferrous/music/IconGallery;->add(Landroid/app/Activity;Landroid/widget/LinearLayout;)V

    .line 3722''')
 x=replace(x,'"Ferrous 1.26.0"','"Ferrous 1.32.6"')
 result=replace(current,meth(current,name),x)
 name='private final assistantSnapshot()Lorg/json/JSONObject;'
 result=replace(result,meth(result,name),meth(old,name))
 return result
transfer('MainActivity.smali',ui)
for name in ('FailureRecoveryTask.smali','ManualResolveRetryTask.smali','WavePreparation.smali'):
 p=n/name;data=p.read_text()
 patch.extend(difflib.unified_diff(data.splitlines(True),[],fromfile='a/'+str(p),tofile='/dev/null'))
 p.unlink()
Path('restore-engine-1.32.7.patch').write_text(''.join(patch))
