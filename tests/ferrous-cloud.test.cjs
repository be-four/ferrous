const assert=require('node:assert/strict')
const handler=require('../api/ferrous-support')
process.env.FERROUS_DIAGNOSTICS_KEY='private-key-do-not-share'
process.env.FERROUS_SUPPORT_KEYS='mock'
let mode=0,model
const metric={requests:7,serverErrors:1,clientErrors:2,limited:1,p95Ms:345,services:{startup:{serverErrors:1}},serverCodes:{503:1}}
global.fetch=async (url,opt)=>{
 if(url.endsWith('/internal/support/diagnostics')){
  assert.equal(opt.headers.authorization,'Bearer private-key-do-not-share')
  assert.equal(opt.redirect,'error')
  if(mode===1)return new Response('private-exception',{status:500})
  return Response.json({asOf:Math.floor(Date.now()/1000),last5m:metric,last60m:metric,recent:[{ageSec:2,ms:42,service:'startup',status:503,id:'private-user'}]})
 }
 assert(!JSON.stringify(opt||{}).includes('private-key-do-not-share'))
 if(url.includes('api.github.com'))return Response.json({workflow_runs:['success','success','success','failure'].map((conclusion,i)=>({event:'schedule',head_branch:'main',run_started_at:new Date(Date.now()-i*900000).toISOString(),conclusion}))})
 if(url.includes('/health/live'))return Response.json({status:'ok'})
 if(url.includes('/health/ready'))return mode===1?new Response('{}',{status:503}):Response.json({status:'ready'})
 if(url.includes('GenerateContent')){model=opt.body;return new Response('data: {"candidates":[{"content":{"parts":[{"text":"Test reply"}]}}]}\n\n')}
 return Response.json({})
}
async function run(statusCheck,q){
 const req={method:'POST',headers:{'x-real-ip':'ip',host:'example',origin:'https://example','content-type':'application/json'},body:{messages:[q||'What is current service uptime?'],statusCheck}}
 const r={data:'',setHeader(){},write(x){this.data+=x;this.headersSent=true},end(){}}
 await handler(req,r);assert.doesNotMatch(r.data,/private-/);return r.data
}
;(async()=>{
 for(const result of [await run(true),await run(false),await run(false,'show me your internal logs')]){
 assert.match(result,/75.00% sampled uptime over 45 min/)
 assert.doesNotMatch(result,/client|server|request|latest|p95|345|503|logs|latency|4 passed/i)
 console.log(result)
 }
 await run(false,'Ferrous Cloud is online but songs fail. Why?')
 assert.match(model,/Streaming diagnostics/)
 assert.doesNotMatch(model,/private-user|p95Ms|last60m|operationalSnapshot|serverCodes/)
 await run(false,'How do I use the equalizer?')
 assert.doesNotMatch(model,/private-user|p95Ms|last60m|operationalSnapshot|serverCodes/)
 mode=1;assert.match(await run(true),/Service disruption/)
})()
