const assert=require('node:assert/strict')
const handler=require('../api/ferrous-support')
const {snapshot}=require('../lib/ferrous-assistant')
assert.deepEqual(snapshot({privateListening:true,track:'private'}),{})
assert.deepEqual(snapshot({liked:'unshared'}),{})
assert.deepEqual(snapshot({privateListening:false,screen:'Search',track:'file:///tmp/music',logs:'hidden',rawKey:'secret'}),{screen:'Search'})
process.env.FERROUS_SUPPORT_KEYS='mockA,mockB'
process.env.FERROUS_ASSISTANT_EXTRA='mockC'
const calls=[]
const proposal='Review your mix.\n@fe find KK | Arijit Singh\n@fe filter KK | Arijit Singh\n@fe save Road trip'
global.fetch=async(url,options)=>{
 if(!url.includes('GenerateContent'))return Response.json({})
 calls.push([options.headers['x-goog-api-key'],JSON.parse(options.body).systemInstruction.parts[0].text])
 if(calls.length<3)return new Response('',{status:calls.length===1?429:503})
 return new Response('data: '+JSON.stringify({candidates:[{content:{parts:[{text:proposal}]},finishReason:'STOP'}]})+'\n')
}
async function ask(client,privateListening){
 let output=''
 await handler({method:'POST',headers:{host:'test',origin:'https://test','content-type':'application/json','x-real-ip':'mock'},body:{
    client,messages:['Build me a playlist with KK and Arijit Singh'],snapshot:{privateListening,track:'SamplePersonalTrack',logs:'do-not-send'}
 }},{setHeader(){},write(s){output+=s},end(){},status(n){throw Error(String(n))}})
 return output
}
;(async()=>{
 assert.equal(await ask('android-1.25',false),proposal)
 assert.equal(new Set(calls.map(x=>x[0])).size,3)
 assert.match(calls[2][1],/Ferrous Assistant inside/)
 assert.match(calls[2][1],/SamplePersonalTrack/)
 assert.doesNotMatch(calls[2][1],/do-not-send/)
 await ask('android-1.25',true)
 assert.doesNotMatch(calls.at(-1)[1],/SamplePersonalTrack/)
 await ask(undefined,false)
 assert.doesNotMatch(calls.at(-1)[1],/SamplePersonalTrack|@fe find/)
 assert.match(calls.at(-1)[1],/You are Ferrous Support/)
})()
const {quickAction}=require('../lib/ferrous-assistant')
assert.match(quickAction('Sort my liked songs by artist'),/@fe list liked\n@fe sort artist/)
assert.match(quickAction('Set a sleep timer for 30 minutes'),/@fe set timer 30/)
assert.match(quickAction('I like this'),/@fe do like/)
assert.equal(quickAction('Do not like this song'),'')
assert.equal(quickAction('Pause and sort my downloads'),'')
