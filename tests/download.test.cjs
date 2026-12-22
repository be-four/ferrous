const test = require('node:test')
const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')

test('website links and script agree with the documented Android release', () => {
  const read = name => fs.readFileSync(path.resolve(__dirname, '..', name), 'utf8')
  const html = read('index.html')
  const release = html.match(/const RELEASE=\{apkUrl:'([^']+)'/)[1]
  const version = release.match(/^https:\/\/pub-b4e24f88af5a4beea6c636971c684724\.r2\.dev\/Ferrous-(\d+\.\d+\.\d+)-arm64\.apk$/)
  assert.ok(version)
  const buttons = html.match(/<a\b[^>]*\bdata-apk\b[^>]*>/g)
  assert.equal(buttons.length, 3)
  for (const button of buttons) assert.ok(button.includes('href="' + release + '"'))
  assert.ok(html.includes("setAttribute('download','Ferrous-" + version[1] + "-arm64.apk')"))
  assert.ok(html.includes('Version ' + version[1]))
  assert.ok(read('README.md').includes(release))
  assert.equal(new Set(html.match(/https:\/\/[^'"<>\s]+\.apk/g)).size, 1)
})

test('README media exists and is nonempty', () => {
  const root = path.resolve(__dirname, '..')
  const md = fs.readFileSync(path.join(root, 'README.md'), 'utf8')
  const media = new Set(md.match(/docs\/media\/[\w-]+\.(?:svg|webp)/g))
  assert.ok(media.size >= 10)
  for (const item of media) assert.ok(fs.statSync(path.join(root, item)).size > 0, item)
})
