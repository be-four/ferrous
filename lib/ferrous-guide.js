const fs = require('node:fs')
const path = require('node:path')
const source = fs.readFileSync(path.join(process.cwd(),'support.md'),'utf8')
const ignore = new Set('a an are as at be can could do does did for from how i in into is it its me my of on or please show tell the this to was what when where which why with you your ferrous app and about want would ka ki ke ko se mai me hai kaise kya kase karu nahi मला कसे आहे'.split(' '))
const aliases = {
 made:'developers',created:'developers',developer:'developers',developed:'developers',founder:'developers',eq:'equalizer',equaliser:'equalizer',color:'colour',colors:'colour',customize:'appearance',
 suggestions:'recommendations',recommendation:'recommendations',personalization:'personalisation',
 widget:'widgets',download:'downloads',song:'songs',lyric:'lyrics',bluetooth:'bluetooth',
 delayed:'late',delay:'late',lag:'late',behind:'late',ahead:'early',sync:'synced',
 preloading:'prefetch',preload:'prefetch',timer:'timer',naam:'name',gana:'songs',gaane:'songs',
 'गाणे':'songs','गाणी':'songs','गाना':'songs','गाने':'songs','डाउनलोड':'downloads','ऑफलाइन':'offline',
 'पासवर्ड':'password','बॅकअप':'backup','बैकअप':'backup','नाव':'name','नाम':'name',
 'लिरिक्स':'lyrics','बोल':'lyrics','उशिरा':'late','देर':'late','आवाज':'volume','बॅटरी':'battery',
 'रंग':'colour','टाइमर':'timer','प्लेलिस्ट':'playlist','लपवलेली':'hidden','इतिहास':'history'
}
function words(t){
 return (t.normalize('NFKC').toLowerCase().match(/[\p{L}\p{N}\p{M}]+/gu)||[])
   .filter(w=>!ignore.has(w)).map(w=>Object.hasOwn(aliases,w)?aliases[w]:w)
}
const docs=[],freq=new Map(),ids=new Set()
for(const block of source.split(/^<a id="fe-/m).slice(1)){
 const match=block.match(/^([\w-]+)"><\/a>\s*#{2,3} ([^\n]+)\s*<!-- fe (.+) -->\s*/)
 if(!match)throw Error('Invalid support heading')
 const {id,path:route,keys}=JSON.parse(match[3])
 if(id!==match[1]||ids.has(id))throw Error('Invalid support ID')
 ids.add(id)
 if(['sources','examples','policy','escalate'].includes(id))continue
 const title=match[2].replace(/^\d+\. /,'')
 const body=block.slice(match[0].length).trim()
 const intro=body.split('\n\n')[0]
 let n=0
 function add(content,heading=''){
   if(!content)return
   const tf=new Map()
   for(const w of words(content))tf.set(w,(tf.get(w)||0)+1)
   const labels=new Set(words(heading)),tags=new Set(words(title+' '+keys+' '+route))
   const all=new Set([...tf.keys(),...tags])
   for(const t of all)freq.set(t,(freq.get(t)||0)+1)
   docs.push({id,ref:id+'-'+(++n),route,title,content,tf,labels,tags,all})
 }
 if(id==='overview'){
   add(body)
   add(body.split('\n').filter(line=>/^[23]\. /.test(line)).join('\n'),'source priority')
   continue
 }
 for(const part of body.split(/\n\s*\n/)){
   if(id==='lyrics'&&part.startsWith('|')){add('Player → Lyrics → Timing\n'+part,'lyrics timing reset earlier later');continue}
   if(part.startsWith('|')){
     for(const row of part.split('\n').slice(2)){
       const cells=row.split('|').slice(1,-1).map(t=>t.trim())
       if(cells.length)add(cells.join(' — '),cells[0])
     }
   }else if(part.startsWith('- ')){
     for(const item of part.split(/\n- /))add(item.replace(/^- /,''),item.match(/\*\*(.*?)\*\*/)?.[1])
   }else if(part && (part!==intro || id!=='issues'))add(part,part.match(/^\*\*(.*?)\*\*/)?.[1])
 }
}
// Keep related rows together when the lexical match alone loses the actual steps.
// Select by stable section and control label, never by table position.
function focus(q){
 const picks=new Set(), hints=[]
 function include(id,pattern){
   for(const d of docs)if(d.id===id&&pattern.test(d.content))picks.add(d)
 }
 const artist=/\b(?:artists?|singers?)\b/i.test(q)
 if((artist&&/\b(?:favou?rites?|change|edit|update|select|remove|choose|add)\b/i.test(q)&&!/(?:playlist|queue|album|search results)/i.test(q))||/listening profile/i.test(q)){
   include('profile',/^Your (profile|music|artists) —/)
   hints.push('For profile edits give the full path, explicitly say tap Continue on Your profile and Your music to reach Your artists, then explain selection, deselection, limits and saving.')
 }
 if(/recommend|suggest|same artists|same songs|discovery balance/i.test(q)&&/repet|same|taste|familiar|discover|different|new artists|variety/i.test(q)){
   include('taste',/^(Learn from listening|Discovery balance|If recommendations)/)
   include('private',/^Enable/)
   include('profile',/^Your artists/)
   include('options',/Hide from recommendations/)
   hints.push('For repetitive suggestions give Settings → Personalisation → Discovery balance → More discovery, profile and song feedback. Explain why Private listening pauses learning. Respect steps already tried and privacy preferences.')
 }
 if(/\b(?:theme|accent|text size|font size)\b/i.test(q)&&!/(?:lyrics|website)/i.test(q)){
   include('appearance',/^(Colour theme|Accent colour|Text size) —/)
   hints.push('Group requested controls under Settings → Appearance once. Explain each separately with actual choices and defaults. Distinguish lyrics size if relevant.')
 }
 if(/\b(?:pipeline|architecture|wave streamer|technical(?:ly)?|under the hood|behind the scenes|how .*stream(?:s|ing)?|search.*(?:resolve|stream|playback))\b/i.test(q)&&/song|audio|play|stream|wave|media3/i.test(q)){
   include('wave',/./)
   include('overview',/^2\. /)
   hints.push('For a technical playback question trace metadata, offline and attached source priority, matching, Wave Streamer, Python and yt-dlp, local relay, Media3 buffering, and Cloud role. Name the documented components. Do not stop at catalog lookup.')
 }
 if(/\b(?:songs?|tracks?|recordings?|playback|play)\b/i.test(q)&&/fail|won.t|can.t|not (?:play|start)|cannot|error|403|doesn.t|unable/i.test(q)&&!/download|offline|lyrics|playlist|backup/i.test(q)){
   include('issues',/^(Search works|HTTP 403|No valid recording)/)
   include('diagnostics',/^Open/)
   include('search',/^Songs —/)
   hints.push('If other songs already work, focus on that recording. Retry once, refine Search → Songs using artist and album, then check Settings → Streaming diagnostics for the short error if unresolved. Do not send online playback problems to Downloads. If many fail compare networks and test a starter track.')
 }
 if(/\b(?:premium|subscriptions?|advertis\w*|ad[- ]free|ads|pricing|paid plan)\b/i.test(q)){
   include('access',/Listening access/)
   hints.push('Limit pricing claims to documented listening access. Distinguish possible external AI costs.')
 }
 if(/\b(?:account|login|log in|sign[ -]?in)\b/i.test(q)&&/password|reset|forgot|register|create account|log in/i.test(q)){
   include('access',/Account sign-in/)
   hints.push('Answer the login question first. Never assume a backup problem. Ask which screen shows the prompt if ambiguous.')
 }
 if(/lyrics?/i.test(q)&&/late|early|timing|offset|delay|behind|ahead/i.test(q)){
   include('lyrics',/^(Player → Lyrics → Timing|Offsets)/)
   hints.push('Give the timing route once with the correct direction and amount, then test the next line. Reset if worse.')
 }
 return {picks,hints}
}

function retrieve(turns,intent={}){
 const q=turns.at(-1),current=new Set(words(q))
 const follow=turns.length>2&&(current.size<3||/\b(it|that|this|those|also|same|then|instead)\b/i.test(q))
 const prior=new Set(follow?words(turns.at(-3)):[])
 const terms=new Set([...current,...prior])
 const {picks,hints}=focus(q)
 const ranked=docs.map(doc=>{
   let score=0
   for(const t of terms){
     if(!doc.all.has(t))continue
     const f=doc.tf.get(t)||0
     const weight=Math.log(1+(docs.length-freq.get(t)+.5)/(freq.get(t)+.5))
     score+=weight*(current.has(t)?1:.42)*(f*2.2/(f+1.2*(.25+.75*doc.tf.size/45))+(doc.labels.has(t)?2:0)+(doc.tags.has(t)?.75:0))
   }
   if(current.has('version')&&doc.id==='compatibility')score+=18
   if(current.has('developers')&&doc.id==='credits')score+=20
   if(current.has('downloads')&&doc.id==='downloads'&&doc.content.includes('For one song'))score+=14
   if(current.has('play')&&current.has('next')&&!current.has('ai')&&doc.id==='options'&&doc.content.includes('Play next'))score+=14
   if(intent.broad&&(doc.id==='wave'||(doc.id==='overview'&&doc.content.startsWith('Ferrous'))))score+=100
   if(current.has('lyrics')&&doc.id==='lyrics'&&/Timing|Offsets/.test(doc.content))score+=6
   if(current.has('backup')&&doc.id==='restore'&&doc.content.includes('Excluded'))score+=7
   if(current.has('ai')&&doc.id==='ai'&&doc.content.includes('Test connection'))score+=7
   if(picks.has(doc))score+=100
   return {doc,score}
 }).filter(x=>x.score>0).sort((a,b)=>b.score-a.score)
 const limit=intent.broad||intent.detailed?4600:2800
 let text='',refs=[]
 for(const {doc,score} of ranked){
   if(refs.length>=6||score<ranked[0].score*.12)break
   if(doc.id==='overview'&&doc.content.startsWith('2.')&&!picks.has(doc))continue
   if(doc.id==='overview'&&refs.some(x=>x.startsWith('overview-')))continue
   if(picks.size&&!picks.has(doc)&&doc.id==='issues'&&/download/i.test(doc.content)&&!/download|offline|lyrics|playlist|backup/i.test(q))continue
   const excerpt='['+doc.ref+'] '+(doc.route||doc.title)+'\n'+doc.content+'\n'
   if(text.length+excerpt.length>limit)continue
   text+=excerpt;refs.push(doc.ref)
 }
 return {text,refs,guidance:hints.join(' ')}
}
module.exports={retrieve,size:docs.length}

