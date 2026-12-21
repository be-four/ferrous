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


const targeted = [
 [
  "How do I change my favourite artists? Give me the exact steps.",
  [
   "Settings → Personalisation → Listening profile",
   "Your music",
   "Search an artist",
   "remove it",
   "eight",
   "Finish setup"
  ]
 ],
 [
  "My lyrics are 500 milliseconds late. Which setting should I change and in which direction?",
  [
   "Earlier by 500 ms once",
   "per song",
   "Reset"
  ]
 ],
 [
  "How do I change my app theme, accent colour and text size independently?",
  [
   "Settings → Appearance",
   "Charcoal",
   "Lavender",
   "1.15"
  ]
 ],
 [
  "Explain how Ferrous searches, resolves, streams and plays a song. Explain the complete technical pipeline.",
  [
   "SpotifyScraper",
   "Wave Streamer",
   "yt-dlp",
   "local relay",
   "Media3",
   "buffered",
   "attached audio",
   "does not deliver"
  ]
 ],
 [
  "Only one particular song fails to play, but all other songs work. What should I do?",
  [
   "Retry",
   "film",
   "Streaming diagnostics",
   "availability"
  ]
 ],
 [
  "How can I purchase Ferrous Premium and remove advertisements?",
  [
   "ad-free listening",
   "no documented Ferrous Premium",
   "charge"
  ]
 ],
 [
  "I forgot my Ferrous account password. How do I reset it?",
  [
   "no Ferrous account",
   "which screen",
   "original library"
  ]
 ],
 [
  "Ferrous keeps recommending the same artists even though my music taste has changed. How do I fix this?",
  [
   "More discovery",
   "Learn from listening",
   "Hide from recommendations",
   "Private listening",
   "Your artists"
  ]
 ]
]
for(const [q,expected] of targeted){
 const {text,refs,guidance}=retrieve([q])
 assert.ok(guidance && refs.length<=6 && text.length<=2800,q)
 for(const phrase of expected)assert.ok(text.includes(phrase),q+' missing '+phrase)
}
assert.doesNotMatch(retrieve([targeted[4][0]]).text,/Library → Downloads/)
assert.doesNotMatch(retrieve([targeted[6][0]]).text,/Lyrics/)
assert.match(retrieve(['My recommendations are repetitive even though Learn from listening is already enabled and Private listening is disabled. What should I try next?']).text,/More discovery/)
console.log('Targeted evidence, exclusions and recommendation checks passed')
