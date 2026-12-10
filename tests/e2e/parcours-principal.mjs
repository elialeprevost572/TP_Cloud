import puppeteer from 'puppeteer-core'

const BASE = process.env.LUM_URL ?? 'http://localhost:5173'
import { mkdirSync } from 'node:fs'
mkdirSync('./captures', { recursive: true })
const browser = await puppeteer.launch({
  executablePath: process.env.CHROME_PATH ?? '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
  headless: 'new', defaultViewport: { width: 1440, height: 1000 },
})
const page = await browser.newPage()
const errors = []
page.on('pageerror', (e) => errors.push('pageerror: ' + e.message))
page.on('console', (m) => { if (m.type() === 'error') errors.push('console: ' + m.text()) })
const shot = (n) => page.screenshot({ path: `./captures/${n}.png`, fullPage: false })
const wait = (ms) => new Promise((r) => setTimeout(r, ms))

// 1. Connexion
await page.goto(BASE + '/login')
await page.type('input[type=password]', 'demo-lum-2026')
await page.click('button.btn')
await page.waitForFunction(() => location.pathname === '/')
await wait(800)
await shot('1-bibliotheque')
console.log('Bibliothèque :', await page.$eval('main', (m) => m.innerText.slice(0, 300).replace(/\n+/g, ' | ')))

// 2. Livre (Tome 2) puis chapitre
const tome2 = await page.$$eval('a[href^="/books/"]', (as) => as.find((a) => a.innerText.includes('Tome 2'))?.getAttribute('href'))
await page.goto(BASE + tome2)
await page.waitForSelector('a[href^="/chapters/"]')
await shot('2-livre')
const ch = await page.$eval('a[href^="/chapters/"]', (a) => a.getAttribute('href'))
await page.goto(BASE + ch)
await page.waitForSelector('article [id^=block-]')
await wait(1000)
await shot('3-lecteur')
console.log('Lecteur, panneau :', await page.$eval('aside:last-of-type', (a) => a.innerText.replace(/\n+/g, ' | ').slice(0, 300)))

// 3. Confirmer les non ambiguës, puis survol d'un nom confirmé
const confirmBtn = await page.$$('aside button.btn')
if (confirmBtn.length) { await confirmBtn[0].click(); await wait(1500) }
const names = await page.$$('article span.relative > span')
console.log('Noms confirmés dans le texte :', names.length)
if (names.length) {
  await names[0].hover()
  await wait(1200)
  await shot('4-infobulle')
  console.log('Infobulle :', await page.$eval('article span.absolute', (s) => s.innerText.replace(/\n+/g, ' | ')).catch(() => 'aucune'))
}
// 4. Occurrence ambiguë « Alatir »
const amb = await page.$('article span.bg-orange-100')
if (amb) {
  await amb.click()
  await wait(500)
  await shot('5-ambigu')
  console.log('Ambigu :', await page.$eval('aside:last-of-type .card', (c) => c.innerText.replace(/\n+/g, ' | ')))
}

// 5. Abécédaire puis Edith : mode auteur et 2005
await page.goto(BASE + '/characters')
await page.waitForSelector('section')
await shot('6-abecedaire')
const edith = await page.$$eval('a[href^="/characters/"]', (as) => as.find((a) => a.innerText.includes('Edith'))?.getAttribute('href'))
await page.goto(BASE + edith)
await page.waitForSelector('ol li')
await wait(500)
await shot('7-edith-auteur')
const armesAuteur = await page.$eval('main', (m) => m.innerText.includes('Theos Kynigos'))
const resp2005 = page.waitForResponse((r) => r.url().includes('as_of=2005&') && r.ok())
await page.type('input[placeholder="année"]', '2005')
await resp2005
await page.waitForFunction(() => document.querySelector('main')?.innerText.includes('Mode chronologique'))
await wait(300)
await shot('8-edith-2005')
const text2005 = await page.$eval('main', (m) => m.innerText)
console.log('Edith auteur : Theos Kynigos =', armesAuteur, '| 2005 : Theos =', text2005.includes('Theos Kynigos'), ', Achille =', text2005.includes('Achille'), ', rang =', /Rang (\S+)/.exec(text2005)?.[1])
await page.goto(BASE + edith + '?tab=stats')
await wait(1500)
await shot('9-edith-stats')

// 6. Réglages
await page.goto(BASE + '/settings')
await wait(800)
await shot('10-rangs')
console.log('Rangs :', await page.$eval('ol', (o) => o.innerText.replace(/×/g, '').replace(/\s+/g, ' ')))

console.log('Erreurs navigateur :', errors.length ? errors : 'aucune')
await browser.close()
