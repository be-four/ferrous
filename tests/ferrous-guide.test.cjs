const assert = require('node:assert/strict')
const {retrieve,size} = require('../lib/ferrous-guide')
const cases = [
 ['app version','version code is 39'],['who developed ferrous','Sujal'],
 ['play next','immediate priority'],['lyrics 500ms late','Earlier by 500 ms'],
 ['लिरिक्स उशिरा','Timing'],['how to download songs','Download song'],
 ['sleep timer','90 minutes'],['restore backup','Excluded'],['HTTP 403','Retry'],
 ['AI recommendations','Test connection'],['clear listening history','liked songs'],
 ['accent colour','Lavender'],['import LRC','64 KB'],['playback speed','1.25'],
 ['how does Ferrous work','Wave Streamer'],['Wi-Fi only','Downloads'],
 ['what is wave streamer','loopback'],['lyrics timing','Reset']
]
let total=0
for(const [q,needle] of cases){
 const broad=q==='how does Ferrous work'
 const result=retrieve([q],{broad})
 assert.ok(result.text.toLowerCase().includes(needle.toLowerCase()),q+' missing '+needle)
 assert.ok(result.refs.length<=6&&result.text.length<=(broad?4600:2800))
 assert.ok(!result.text.includes('<!--'))
 total+=result.text.length
}
assert.match(retrieve(['lyrics timing','OK','how to reset it']).text,/Reset/)
console.log(size,'indexed passages,',cases.length,'questions + follow-up, mean chars',Math.round(total/cases.length))
