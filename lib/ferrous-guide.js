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
 if(id==='overview'){add(body);continue}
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
function retrieve(turns,intent={}){
 const q=turns.at(-1),current=new Set(words(q))
 const follow=turns.length>2&&(current.size<3||/\b(it|that|this|those|also|same|then|instead)\b/i.test(q))
 const prior=new Set(follow?words(turns.at(-3)):[])
 const terms=new Set([...current,...prior])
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
   if(intent.broad&&['overview','wave'].includes(doc.id))score+=100
   if(current.has('lyrics')&&doc.id==='lyrics'&&/Timing|Offsets/.test(doc.content))score+=6
   if(current.has('backup')&&doc.id==='restore'&&doc.content.includes('Excluded'))score+=7
   if(current.has('ai')&&doc.id==='ai'&&doc.content.includes('Test connection'))score+=7
   return {doc,score}
 }).filter(x=>x.score>0).sort((a,b)=>b.score-a.score)
 const limit=intent.broad||intent.detailed?4600:2800
 let text='',refs=[]
 for(const {doc,score} of ranked){
   if(refs.length>=6||score<ranked[0].score*.12)break
   const excerpt='['+doc.ref+'] '+(doc.route||doc.title)+'\n'+doc.content+'\n'
   if(text.length+excerpt.length>limit)continue
   text+=excerpt;refs.push(doc.ref)
 }
 return {text,refs}
}
module.exports={retrieve,size:docs.length}
