(()=>{
const host=document.createElement('div')
document.body.append(host)
const root=host.attachShadow({mode:'open'})
const mark=document.querySelector('#mark').innerHTML
root.innerHTML=`<style>
*{box-sizing:border-box}
:host{position:fixed;z-index:75;right:max(14px,2vw);bottom:calc(18px + env(safe-area-inset-bottom) + var(--lift,0px));font:15px/1.45 Text,sans-serif;color:var(--ink);letter-spacing:-.015em}

button,input{font:inherit;color:inherit;border:0;background:none;min-width:0}
button{cursor:pointer;transition:transform .18s,background .18s}
button:hover{transform:translateY(-2px)}
button:active{transform:scale(.94)}
:focus-visible{outline:2px solid #995314;outline-offset:2px}
svg{width:23px;height:23px;display:block}
#open{background:var(--ink);color:white;border-radius:30px;display:flex;gap:9px;align-items:center;padding:7px 16px 7px 7px;font-size:14px;box-shadow:0 5px 22px #15112232}
b{display:grid;place-items:center;background:var(--lav);width:34px;height:34px;border-radius:50%}
dialog{position:fixed;inset:auto max(12px,2vw) max(12px,env(safe-area-inset-bottom)) auto;width:min(384px,100vw - 24px);height:min(548px,100dvh - 28px);max-width:none;max-height:none;border:1px solid #ffffff75;border-radius:26px;background:var(--paper);color:inherit;padding:0;margin:0;box-shadow:0 22px 80px #15132338;overflow:hidden}
dialog[open]{display:flex;flex-direction:column;animation:feIn .32s cubic-bezier(.2,.8,.2,1)}
dialog::backdrop{background:#17152229}
header,form{display:flex;align-items:center;gap:10px}
header{padding:15px 16px;background:var(--lav);font-weight:600;font-size:17px}
header b{background:var(--paper)}
header button,form button{margin-left:auto;width:40px;height:40px;border-radius:50%;display:grid;place-items:center}
header button{background:#ffffff50;font-size:23px}
main{flex:1;overflow:auto;overscroll-behavior:contain;padding:18px}
h2{font-size:29px;line-height:1.08;font-weight:500;letter-spacing:-.05em;margin:16px 0 22px}
small{font-size:12px;color:#595858}
aside button{display:block;text-align:left;border:1px solid #25252628;border-radius:16px;padding:12px 14px;margin:8px 0;width:100%;background:#fff8}
aside button:hover{background:var(--lav)}
form{background:white;margin:10px 12px 14px;padding:6px 6px 6px 14px;border-radius:27px;border:1px solid #24262922}
input{flex:1;font-size:16px}
form button{background:var(--ink);color:white}
p{white-space:pre-wrap;overflow-wrap:anywhere;max-width:94%;padding:13px;margin:10px 0;background:white;border-radius:18px 18px 18px 4px;animation:feIn .23s ease-out}
.me{margin-left:auto;background:var(--lav);width:fit-content;border-radius:18px 18px 4px 18px}
footer{text-align:center;padding:0 8px}
i{display:inline-block;width:3px;height:15px;background:var(--ink);margin:0 2px;border-radius:4px;animation:feWave .65s infinite alternate}
i:nth-child(even){animation-delay:-.45s;height:21px}
i:nth-child(3){animation-delay:-.25s;height:25px}
@keyframes feWave{to{transform:scaleY(.23)}}
@keyframes feIn{from{opacity:0;transform:translateY(12px) scale(.97)}}
:host-context(.reduced) *{animation:none!important;transition:none}
@media(prefers-reduced-motion:reduce){*{animation:none!important;transition:none}}
</style>
<button id="open" aria-haspopup="dialog" aria-label="Open Ferrous Support"><b><svg viewBox="0 0 436 302">${mark}</svg></b>Support</button>
<dialog aria-label="Ferrous Support"><header><b><svg viewBox="0 0 436 302">${mark}</svg></b>Ferrous Support<button aria-label="Close">×</button></header>
<main><aside><small>AI assistant · Ferrous for Android</small><h2>How can I help<br>with your music?</h2>
<button>Why won’t a song play?</button><button>How do I listen offline?</button><button>Which version should I install?</button></aside><div role="log" aria-live="polite"></div></main>
<footer><small>AI can make mistakes. Keep passwords and keys private.</small></footer>
<form><input aria-label="Ask Ferrous Support" maxlength="700" placeholder="Ask about Ferrous…" autocomplete="off" required><button aria-label="Send"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M12 20V4m-7 7 7-7 7 7"/></svg></button></form></dialog>`
const $=q=>root.querySelector(q),d=$('dialog'),input=$('input'),main=$('main'),send=$('form button'),history=[]
const dock=document.querySelector('#dock')
const place=()=>{host.style.setProperty('--lift',dock.classList.contains('visible')?dock.offsetHeight+10+'px':'0px');host.style.visibility=document.querySelector('#intro.active')?'hidden':'visible'}
const observer=new MutationObserver(place)
for(const el of [dock,document.querySelector('#intro')])if(el)observer.observe(el,{attributes:true,attributeFilter:['class']})
new ResizeObserver(place).observe(dock)
place()
$('#open').onclick=()=>{d.showModal();input.focus()}
$('header button').onclick=()=>d.close()
d.onclick=e=>{if(e.target===d&&!d.matches(':hover'))d.close()}
for(const b of root.querySelectorAll('aside button'))b.onclick=()=>{input.value=b.textContent;$('form').requestSubmit()}
function bubble(msg){
 const p=document.createElement('p')
 if(msg){p.className='me';p.textContent=msg}
 else p.innerHTML='<span aria-label="Thinking"><i></i><i></i><i></i><i></i><i></i></span>'
 $('[role=log]').append(p);main.scrollTop=main.scrollHeight;return p
}
$('form').onsubmit=async e=>{
 e.preventDefault()
 const q=input.value.trim()
 if(!q||send.disabled)return
 $('aside').hidden=true;send.disabled=true;input.value=''
 bubble(q)
 const p=bubble()
 try{
 const r=await fetch('/api/ferrous-support',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({messages:[...history.slice(-8),q]}),signal:AbortSignal.timeout(32000)})
 if(!r.ok)throw Error(String(r.status))
 let answer=''
 for await(const s of r.body.pipeThrough(new TextDecoderStream())){
 const near=main.scrollHeight-main.scrollTop-main.clientHeight<90
 answer+=s;p.textContent=answer
 if(near)main.scrollTop=main.scrollHeight
 }
 if(!answer.trim())throw Error()
 history.push(q,answer.slice(0,2700))
 }catch(err){
 p.textContent=err.message==='429'?'Please wait a minute before trying again.':'Support couldn’t finish that reply. Please try again.'
 if(!input.value)input.value=q
 }finally{send.disabled=false}
}
})()