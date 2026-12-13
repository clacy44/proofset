/*
 * The whole regression suite, one script after another against the configured studio (BASE, default the development
 * server on 127.0.0.1:7070, studio-web/dev/README.md). A failure in one script does not hide the others.
 *
 *   npm run drive                   every script, in this order, then one summary line each and a total
 *   npm run drive -- editor review  only the named ones (a word of the script's name)
 *
 * Each script leaves the data as it found it. The full output of each is written to DRIVE_LOGS (default dev/.logs) so a
 * failure can be read; the failing checks are repeated here.
 */
import { spawn } from 'node:child_process'
import { mkdirSync, writeFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { dirname, join } from 'node:path'
import { clearActivity, clearApprovals, reviewAll, snapshot, snapshotDiff } from './drive-lib.mjs'

const here = dirname(fileURLToPath(import.meta.url))
const ORDER = [
  'drive-editor.mjs',
  'drive-editor-more.mjs',
  'drive-editor-a.mjs',
  'drive-editor-b.mjs',
  'drive-editor-keys.mjs',
  'drive-editor-layers.mjs',
  'drive-drag.mjs',
  'drive-editor-hints.mjs',
  'drive-matrix-export.mjs',
  'drive-generation.mjs',
  'drive-review.mjs',
  'drive-demo.mjs',
  'drive-layout.mjs',
  'drive-assets.mjs',
  'drive-brand.mjs',
  'drive-editor-panels.mjs',
  'drive-review-export.mjs',
  'drive-heroes.mjs',
  'drive-path.mjs',
  'drive-brief.mjs',
  'drive-layouts.mjs',
  'drive-design.mjs',
  'drive-editor-pictures.mjs',
  'drive-preview.mjs',
  'drive-activity.mjs'
]
const only = process.argv.slice(2)
const scripts = only.length > 0 ? ORDER.filter((s) => only.some((w) => s.includes(w))) : ORDER
const logs = process.env.DRIVE_LOGS ?? join(here, '.logs')
mkdirSync(logs, { recursive: true })
const TIMEOUT_MS = Number(process.env.DRIVE_TIMEOUT_MS ?? 15 * 60 * 1000)

function run(script) {
  return new Promise((resolve) => {
    const started = Date.now()
    const child = spawn(process.execPath, [join(here, script)], { env: process.env, stdio: ['ignore', 'pipe', 'pipe'] })
    let out = ''
    child.stdout.on('data', (d) => (out += d))
    child.stderr.on('data', (d) => (out += d))
    const timer = setTimeout(() => {
      out += '\nFAIL the script did not finish in ' + TIMEOUT_MS / 1000 + ' s and was stopped\n'
      child.kill()
    }, TIMEOUT_MS)
    child.on('close', (code) => {
      clearTimeout(timer)
      resolve({ script, out, code, seconds: Math.round((Date.now() - started) / 1000) })
    })
  })
}

// The data as it is found: every creative of the two campaigns reviewed, none approved. Each script must leave it so.
await clearApprovals()
await reviewAll()
await clearActivity()
const found = await snapshot()
console.log(
  'Data found: ' +
    found.filter((l) => / cell /.test(l)).length +
    ' creatives in ' +
    new Set(found.map((l) => l.split(' ')[0])).size +
    ' groups; each script must leave it as it is.\n'
)

/** The lines of a snapshot diff, with a changed creative shown by the layers that differ rather than the whole line. */
function explain(lines) {
  const out = []
  const pair = new Map(
    lines.filter((l) => l.startsWith('+ ')).map((l) => [l.slice(2).split(' layers=')[0], l.slice(2)])
  )
  for (const l of lines) {
    const head = l.slice(2).split(' layers=')[0]
    const other = l.startsWith('- ') ? pair.get(head) : undefined
    if (l.startsWith('+ ') && lines.some((x) => x.startsWith('- ') && x.slice(2).split(' layers=')[0] === head))
      continue
    if (other && l.includes(' layers=')) {
      const was = l.slice(2).split(' layers=')[1].split(' ')
      const now = other.split(' layers=')[1].split(' ')
      out.push(
        head +
          ': was ' +
          was.filter((t) => !now.includes(t)).join(' | ') +
          '  now ' +
          now.filter((t) => !was.includes(t)).join(' | ')
      )
    } else out.push(l)
  }
  return out
}

let passed = 0
let failed = 0
let broken = 0
for (const script of scripts) {
  const r = await run(script)
  // A job a script left ended with nobody looking would be a notice over the next script's screen: nothing waits to be seen between scripts.
  await clearActivity()
  const diff = snapshotDiff(found, await snapshot())
  writeFileSync(join(logs, script.replace('.mjs', '.log')), r.out)
  const m = /(\d+) passed, (\d+) failed/.exec(r.out)
  const name = script.replace(/^drive-/, '').replace(/\.mjs$/, '')
  if (!m) {
    broken += 1
    console.log('FAIL ' + name.padEnd(14) + ' did not report a result (exit ' + r.code + ', ' + r.seconds + ' s)')
    console.log(
      r.out
        .split('\n')
        .slice(-8)
        .map((l) => '       ' + l)
        .join('\n')
    )
    continue
  }
  const p = Number(m[1])
  const f = Number(m[2])
  passed += p
  failed += f
  const ok = f === 0 && r.code === 0 && diff.length === 0
  if (!ok && f === 0) broken += 1
  console.log(
    (ok ? 'PASS ' : 'FAIL ') +
      name.padEnd(14) +
      p +
      ' passed, ' +
      f +
      ' failed (' +
      r.seconds +
      ' s)' +
      (r.code === 0 ? '' : ', exit ' + r.code) +
      (diff.length ? ', LEFT THE DATA CHANGED (' + diff.length + ' lines)' : '')
  )
  for (const line of r.out.split('\n')) if (/^FAIL /.test(line)) console.log('       ' + line.slice(0, 300))
  for (const line of explain(diff).slice(0, 8)) console.log('       ' + line.slice(0, 400))
  if (diff.length > 0) {
    await clearApprovals()
    await reviewAll()
  } // so the next script starts from the found state
}
console.log(
  '\nTOTAL ' +
    scripts.length +
    ' scripts, ' +
    passed +
    ' passed, ' +
    failed +
    ' failed' +
    (broken ? ', ' + broken + ' did not run to the end' : '')
)
process.exit(failed === 0 && broken === 0 ? 0 : 1)
