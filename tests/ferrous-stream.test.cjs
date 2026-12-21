const assert=require('node:assert/strict')
const handler=require('../api/ferrous-support')
process.env.FERROUS_SUPPORT_KEYS='mock'
function event(text,finishReason){
 return 'data: '+JSON.stringify({candidates:[{finishReason,content:{parts:[{text}]}}]})
}
async function run(last,reason){
 const bytes=new TextEncoder().encode(event('Retry once. Tap the')+'\n\n'+event(last,reason))
 global.fetch=async url=>url.includes('GenerateContent')?new Response(new ReadableStream({
   start(c){for(const byte of bytes)c.enqueue(Uint8Array.of(byte));c.close()}
 })):Response.json({})
 let answer=''
 await handler({method:'POST',headers:{host:'test',origin:'https://test','content-type':'application/json','x-real-ip':'test'},body:{messages:['Only one track fails to play.']}},{
   setHeader(){},write(s){answer+=s},end(){},status(n){throw Error(String(n))}
 })
 return answer
}
;(async()=>{
 assert.equal(await run(' result in Search → Songs.','STOP'),'Retry once. Tap the result in Search → Songs.')
 for(const reason of ['MAX_TOKENS',undefined,'STOP']){
   const result=await run('',reason)
   assert.match(result,/interrupted/)
   assert.doesNotMatch(result,/Tap the/)
 }
})()
