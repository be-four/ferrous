(()=>{
const host=document.createElement('div')
document.body.append(host)
const root=host.attachShadow({mode:'open'})
const mark=document.querySelector('#mark').innerHTML
const icons={
 close:'M6 6l12 12M18 6 6 18', reset:'M4 9a8.5 8.5 0 1 1 .5 7 M4 3v6h6',
 play:'M3 10v4m4-8v12m5-15v18m5-14v10m4-7v4',
 down:'M12 3v12m-5-5 5 5 5-5M4 16v4h16v-4',
 lyrics:'M4 5h16M4 10h10M4 15h6m9-4v6a2.5 2.5 0 1 1-2.5-2.5H19m0-3.5 3-1',
 chart:'M3 17l7-7 4 4 7-8m-6 0h6v6',
 arrow:'M6 18 18 6M7 6h11v11', send:'M12 20V4m-7 7 7-7 7 7',
 stop:'M6 6h12v12H6z', copy:'M9 9h11v12H9zM5 15H4V3h11v2',
 check:'M4 12l5 5L20 6', next:'M9 6l6 6-6 6'
}
const icon=n=>'<svg aria-hidden="true" viewBox="0 0 24 24" fill="'+(n==='stop'?'currentColor':'none')+'" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round" stroke-linecap="round"><path d="'+icons[n]+'"/></svg>'
const logo='<b><svg aria-hidden="true" viewBox="0 0 436 302">'+mark+'</svg></b>'
const topics=[
 ['play','A song won’t play','A song won’t play. How do I find out what’s wrong?'],
 ['down','Listen offline','How can I save a song and play it offline?'],
 ['lyrics','Fix lyrics timing','How do I fix lyrics that appear too late?'],
 ['chart','Trending today','Which songs are trending today on Ferrous?']
]
root.innerHTML=`<style>
*{box-sizing:border-box}
:host{position:fixed;z-index:75;right:max(16px,2vw);bottom:calc(16px + env(safe-area-inset-bottom) + var(--lift,0px));font:15px/1.48 Text,system-ui,sans-serif;letter-spacing:-.012em;color:#242329;--tone:var(--lav,#cbb7ed);--soft:color-mix(in srgb,var(--tone) 35%,white);--edge:#24232917;--muted:#605d68;--dark:#25242a;--gap:16px}
[hidden]{display:none!important}
button,textarea{font:inherit;color:inherit;letter-spacing:inherit;appearance:none;min-width:0;padding:0;border:0;background:transparent;-webkit-tap-highlight-color:transparent}
button{display:flex;align-items:center;justify-content:center;cursor:pointer;transition:background .18s,transform .18s,color .18s}
button:focus-visible{outline:2px solid #514572;outline-offset:2px}
button:active:not(:disabled){transform:scale(.96)}
button:disabled{cursor:default}
svg{width:20px;height:20px;flex:none}
b{display:grid;place-items:center;background:var(--tone);width:36px;height:36px;border-radius:50%}
b svg{width:24px;height:20px;color:#242629}
#open{background:var(--dark);color:white;border-radius:32px;gap:9px;padding:6px 16px 6px 6px;font-size:14px;font-weight:550;box-shadow:0 4px 18px #15112230}
dialog{position:fixed;inset:auto max(var(--gap),2vw) calc(var(--gap) + var(--keyboard,0px)) auto;width:min(402px,100vw - 2 * var(--gap));height:min(614px,var(--space,100dvh) - 2 * var(--gap));max-width:none;max-height:none;border:1px solid #ffffff95;border-radius:28px;background:#faf9fc;color:inherit;padding:0;margin:0;box-shadow:0 24px 90px #15132340;overflow:hidden}
dialog[open]{display:flex;flex-direction:column;animation:enter .28s cubic-bezier(.2,.85,.2,1)}
dialog::backdrop{background:#19182733}
header{display:flex;align-items:center;gap:10px;padding:13px 14px 13px 18px;background:white;border-bottom:1px solid var(--edge)}
header .brand{display:grid;gap:1px}
#status{justify-content:flex-start;color:var(--muted);font-size:12px;gap:5px;min-height:23px;border-radius:6px}
#status svg{width:15px;height:15px}
#status:disabled{opacity:.6}
header strong{font-weight:600;font-size:16px;letter-spacing:-.035em}
header>button,form button{width:40px;height:40px;border-radius:50%;flex:none}
header>button{margin-left:auto}
#close{margin-left:0;background:#f3f2f6}
#reset[hidden]+#close{margin-left:auto}
main{flex:1;min-height:0;overflow:auto;overscroll-behavior:contain;scrollbar-width:thin;scrollbar-color:#cdcad4 transparent}
aside{padding:0 18px 16px}
.hero{position:relative;overflow:hidden;background:linear-gradient(125deg,#fff 2%,var(--soft) 70%,var(--tone));margin:0 -18px 17px;padding:26px 22px 29px}
.hero svg{position:absolute;right:-24px;bottom:4px;width:49%;height:94%;color:var(--tone)}
h2{position:relative;font-weight:540;font-size:clamp(26px,7vw,32px);line-height:1.08;letter-spacing:-.055em;margin:8px 0 0}
small{font-size:12px;color:var(--muted)}
aside button{background:white;height:51px;gap:11px;justify-content:flex-start;width:100%;margin:7px 0;padding:0 14px;border-radius:16px;border:1px solid var(--edge);font-size:14px;text-align:left}
aside button svg:last-child{margin-left:auto;width:16px;color:var(--muted)}
#chat{padding:0 17px}
.me{background:var(--soft);margin:18px 0 12px auto;max-width:88%;width:fit-content;padding:11px 15px;border-radius:19px 19px 5px 19px;animation:enter .2s ease-out}
.reply{padding:3px 4px 0;animation:enter .24s ease-out}
p{margin:0;white-space:pre-wrap;overflow-wrap:anywhere;line-height:1.56}
.path{margin:10px 0 3px;line-height:1.45;font-size:13px;padding:10px 12px;background:var(--soft);border-radius:12px;color:#34313b}
.controls{display:flex;gap:5px;margin:5px 0 12px;flex-wrap:wrap}
.controls button{gap:5px;color:#55525e;padding:7px 9px;border-radius:12px;font-size:12px}
.controls svg{width:16px;height:16px}
.controls .retry{background:var(--soft);color:var(--dark)}
footer{padding:10px 14px max(12px,env(safe-area-inset-bottom));background:#faf9fc}
footer small{display:block;text-align:center;margin-top:8px;font-size:11.5px}
form{display:flex;align-items:flex-end;gap:8px;padding:6px 6px 6px 16px;background:white;border-radius:26px;border:1px solid #29243829;transition:border-color .2s,box-shadow .2s}
form:focus-within{border-color:color-mix(in srgb,var(--tone) 80%,#272233);box-shadow:0 0 0 3px color-mix(in srgb,var(--tone) 26%,transparent)}
textarea,textarea:focus,textarea:focus-visible{outline:none!important;border:0!important;box-shadow:none!important;background:transparent;resize:none;flex:1;line-height:22px;font-size:16px;padding:9px 0;height:40px;max-height:106px;scrollbar-width:thin;caret-color:var(--dark)}
textarea::placeholder{color:#74707e}
form button{background:var(--dark);color:white}
form button:disabled{background:#eceaf0;color:#76717e}
.wait{display:flex;align-items:center;gap:3px;min-height:25px;color:var(--muted);font-size:13px}
.wait i{display:block;width:3px;height:13px;background:currentColor;border-radius:4px;animation:wave .55s infinite alternate}
.wait i:nth-child(2n){animation-delay:-.35s;height:19px}
.wait i:nth-child(3){animation-delay:-.19s;height:23px}
.wait i:last-child{margin-right:7px}
@keyframes wave{to{transform:scaleY(.28)}}
@keyframes enter{from{opacity:0;transform:translateY(10px) scale(.99)}}
@media(hover:hover){header button:hover,aside button:hover,.controls button:hover{background:var(--soft)}#open:hover{transform:translateY(-2px)}}
@media(max-width:500px){:host{--gap:8px}dialog{right:8px;border-radius:24px}#open{padding:5px 13px 5px 5px;font-size:13px}}
@media(max-height:510px){header{padding-block:5px}footer{padding-block:6px}.hero{display:none}footer small{margin-top:4px}}
:host-context(.reduced) *{animation:none!important;transition:none}
@media(prefers-reduced-motion:reduce){*{animation:none!important;transition:none}}
</style>
<button id="open" title="Ferrous Support" aria-haspopup="dialog" aria-label="Open Ferrous Support">${logo}<span>Support</span></button>
<dialog aria-label="Ferrous Support">
<header>${logo}<div class="brand"><strong>Ferrous Support</strong><button id="status">${icon("play")}Check Cloud status</button></div>
<button id="reset" title="New chat" aria-label="New chat" hidden>${icon('reset')}</button>
<button id="close" aria-label="Close">${icon('close')}</button></header>
<main><aside>
<div class="hero"><svg viewBox="0 0 180 140" aria-hidden="true">${Array.from({length:23},(_,i)=>'<rect fill="currentColor" opacity=".75" width="5" rx="3" x="'+i*8+'" y="'+(70-(8+Math.sin(i*.44)**2*(i+3)*2.7))+'" height="'+(16+Math.sin(i*.44)**2*(i+3)*5.4)+'"/>').join('')}</svg>
<small>Ferrous for Android</small><h2>What can I<br>help you with?</h2></div>
${topics.map(([id,t])=>'<button>'+icon(id)+t+icon('next')+'</button>').join('')}
</aside><div id="chat" role="log" aria-live="polite"></div></main>
<footer><form><textarea rows="1" dir="auto" maxlength="700" aria-label="Ask Ferrous Support" placeholder="Ask about Ferrous…" required></textarea><button aria-label="Send" disabled>${icon('send')}</button></form>
<small>AI can make mistakes. Keep passwords and keys private.</small></footer></dialog>`
const $=q=>root.querySelector(q),panel=$('dialog'),input=$('textarea'),main=$('main'),chat=$('#chat'),send=$('form button'),history=[]
const dock=document.querySelector('#dock'),intro=document.querySelector('#intro')
function place(){
 host.style.setProperty('--lift',dock?.classList.contains('visible')?dock.offsetHeight+10+'px':'0px')
 host.style.visibility=intro?.classList.contains('active')?'hidden':'visible'
}
const observer=new MutationObserver(place)
for(const el of [dock,intro])if(el)observer.observe(el,{attributes:true,attributeFilter:['class']})
if(dock)new ResizeObserver(place).observe(dock)
place()
let pending=null
const bottom=()=>{main.scrollTop=main.scrollHeight}
const near=()=>main.scrollHeight-main.clientHeight-main.scrollTop<95
function viewport(){
 if(!panel.open||!window.visualViewport)return
 const stick=near(),v=window.visualViewport
 panel.style.setProperty('--keyboard',Math.max(0,innerHeight-v.height-v.offsetTop)+'px')
 panel.style.setProperty('--space',v.height+'px')
 if(stick)bottom()
}
window.visualViewport?.addEventListener('resize',viewport)
window.visualViewport?.addEventListener('scroll',viewport)
$('#open').onclick=()=>{panel.showModal();viewport();fit();if(matchMedia('(pointer:fine)').matches)input.focus({preventScroll:true})}
$('#close').onclick=()=>panel.close()
panel.onclick=e=>{
 if(e.target!==panel)return
 const r=panel.getBoundingClientRect()
 if(e.clientX<r.left||e.clientX>r.right||e.clientY<r.top||e.clientY>r.bottom)panel.close()
}
$('#reset').onclick=()=>{
 if(pending)pending.abort()
 pending=null;input.setCustomValidity('');history.length=0;chat.replaceChildren()
 $('aside').hidden=false;$('#reset').hidden=true
 input.value='';fit();main.scrollTop=0
}
function fit(){
 input.style.height='40px'
 input.style.height=Math.min(106,Math.max(40,input.scrollHeight))+'px'
 $('#status').disabled=!!pending
 send.disabled=!pending&&!input.value.trim()
 const name=pending?'Stop':'Send'
 if(send.getAttribute('aria-label')!==name){
 send.setAttribute('aria-label',name)
 send.innerHTML=icon(pending?'stop':'send')
 }
 send.type=pending?'button':'submit'
}
input.oninput=fit
input.onkeydown=e=>{
 if(e.key==='Enter'&&!e.shiftKey&&!e.isComposing&&matchMedia('(pointer:fine)').matches){
 e.preventDefault()
 if(!pending)$('form').requestSubmit()
 }
}
send.onclick=()=>{if(pending)pending.abort()}
$('form').onsubmit=e=>{
 e.preventDefault()
 if(!pending&&input.value.trim()){const q=input.value.trim();input.value='';ask(q)}
}
root.querySelectorAll('aside button').forEach((b,i)=>b.onclick=()=>ask(topics[i][2]))
function action(el,name,symbol,fn){
 const b=document.createElement('button')
 b.innerHTML=icon(symbol)+name;b.onclick=()=>fn(b);el.append(b);return b
}
// Display a verified Android path if a short reply leaves out part of the route.
const paths=[
 [/earlier by|later by|lyric offset|lyric.*timing|timing.*lyric|lyrics.*(late|early|sync)|lyrics.*उशिर/i,'Player → Lyrics → Timing'],
 [/follow synced lyrics|lyrics text size/i,'Settings → Now Playing'],
 [/streaming diagnostics/i,'Settings → Streaming diagnostics'],
 [/clear audio cache/i,'Settings → Playback and audio → Clear audio cache'],
 [/prepare upcoming songs/i,'Settings → Playback and audio → Prepare upcoming songs'],
 [/equalizer|sleep timer|audio studio|bass boost|playback speed/i,'Settings → Playback and audio → Audio studio'],
 [/restore and merge|encrypted backup|backup and restore/i,'Settings → Backup and restore'],
 [/ferrous trending|trending (songs|today|this)|trending.*ferrous/i,'Ferrous Trending → Refresh charts'],
 [/retry failed songs|resume downloads|offline listening|listen offline|downloads|download song/i,'Library → Downloads'],
 [/share current song|listening analytics|cloud installation/i,'Settings → Ferrous Cloud'],
 [/ai ranking|ai recommendations|ai influence/i,'Settings → AI recommendations'],
 [/accent colour|colour theme|text size/i,'Settings → Appearance']
]
function route(q,answer,buttons){
 if(!/\b(where|enable|disable|change|adjust|find|fix|set|open|turn|switch|reset|late|early|stuck|timing)\b|कहाँ|कुठे|उशिर/i.test(q))return
 const hit=paths.find(([pattern])=>pattern.test(q)&&pattern.test(answer))
 if(!hit||answer.toLowerCase().includes(hit[1].toLowerCase()))return
 const hint=document.createElement('div')
 hint.className='path';hint.textContent=hit[1];buttons.before(hint)
}
function fallback(q){
 if(/offline|download (?:a |my |the )?(?:song|track|album)/i.test(q))return 'For offline listening, choose Download song in the song options. Check Library → Downloads for the completed copy. Check Wi-Fi only and Resume downloads if it is pending.'
 if(/lyric|timing/i.test(q))return 'Open the full player → Lyrics → Timing. Choose Earlier if lines appear late, or Later if they appear early. Start with 100 ms.'
 if(/403|won’t play|cannot play|buffering/i.test(q))return 'Try another song, then tap Retry on the original. If several tracks fail, compare Wi-Fi and mobile data and check Settings → Streaming diagnostics.'
 return ''
}
const statusPrompt='Check Ferrous Cloud status and uptime'
$('#status').onclick=()=>ask(statusPrompt,true)
async function ask(q,statusCheck=false){
 if(pending)return
 if(/(?:AQ\.|AIza)[\w-]{25,}|sk-[\w-]{18,}/.test(q)){
 input.value=q;input.setCustomValidity('Remove the private key from your question.');input.reportValidity();input.oninput=()=>{input.setCustomValidity('');fit()};fit();return
 }
 const ctrl=new AbortController()
 pending=ctrl;fit()
 $('aside').hidden=true;$('#reset').hidden=false
 const me=document.createElement('p'),a=document.createElement('div')
 me.className='me';me.dir='auto';me.textContent=q
 a.className='reply'
 a.innerHTML='<p dir="auto" aria-busy="true"><span class="wait"><i></i><i></i><i></i><i></i><i></i>Thinking…</span></p><div class="controls"></div>'
 chat.append(me,a)
 const p=a.firstChild,buttons=a.lastChild
 bottom()
 const timer=setTimeout(()=>ctrl.abort('timeout'),34000)
 let answer=''
 try{
 const r=await fetch('/api/ferrous-support',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({statusCheck,messages:[...history.slice(-12),q]}),signal:ctrl.signal})
 if(!r.ok)throw Error(String(r.status))
 if(!r.headers.get('content-type')?.includes('text/plain'))throw Error('Unexpected response')
 const reader=r.body.getReader(),decoder=new TextDecoder()
 while(true){
 const {value,done}=await reader.read()
 const stick=near()
 answer+=decoder.decode(value,{stream:!done})
 if(answer)p.textContent=answer
 if(stick)main.scrollTop=Math.min(main.scrollHeight,main.scrollTop+Math.max(0,me.getBoundingClientRect().top-main.getBoundingClientRect().top-14))
 if(done)break
 }
 if(!answer.trim())throw Error('Empty')
 if(pending!==ctrl)return
 route(q,answer,buttons)
 if(statusCheck)action(buttons,'Refresh','reset',()=>ask(statusPrompt,true))
 history.push(q,answer.slice(0,3100))
 action(buttons,'Copy','copy',async b=>{
 try{const hint=a.querySelector(".path");await navigator.clipboard.writeText(hint?answer+"\n\n"+hint.textContent:answer);b.innerHTML=icon('check')+'Copied'}
 catch{const range=document.createRange();range.selectNodeContents(p);const sel=window.getSelection();sel.removeAllRanges();sel.addRange(range);b.textContent='Select and copy'}
 setTimeout(()=>b.innerHTML=icon('copy')+'Copy',1700)
 })
 if(/\bapk\b|\binstall\b|download (?:the )?(?:app|ferrous|for android)|get (?:the )?(?:app|ferrous)/i.test(q)&&document.getElementById('download')){
 action(buttons,'Android download','down',()=>{panel.close();document.getElementById('download').scrollIntoView()})
 }
 }catch(e){
 if(pending!==ctrl)return
 const stopped=ctrl.signal.aborted&&ctrl.signal.reason!=='timeout'
 const hint=stopped?'':fallback(q)
 p.textContent=(answer?answer+'\n\n':'')+(stopped?'Reply stopped.':e.message==='422'?'Remove the private key from your question before sending.':e.message==='429'?'Please wait a minute before trying again.':'I couldn’t finish this reply. Try again shortly.')
 if(hint&&!answer&&e.message!=='422')p.textContent+='\n\nFrom the app guide\n'+hint
 if(e.message!=='422')action(buttons,'Retry','reset',()=>{
 if(pending)return
 if(a===chat.lastChild){a.remove();me.remove()}
 ask(q,statusCheck)
 }).className='retry'
 }finally{
 clearTimeout(timer)
 if(pending===ctrl){
 pending=null;fit();p.removeAttribute('aria-busy')
 if(near()&&a.offsetHeight<main.clientHeight-120)bottom()
 }
 }
}
})()