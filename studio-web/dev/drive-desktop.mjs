/*
 * The check of the desktop application through its real window (Windows only). Run by hand, never by Gradle or CI:
 *
 *   cd studio-web && npm run drive:desktop [path\to\Proofset.exe]
 *
 * It starts the packaged application (default: build/desktop/image/Proofset/Proofset.exe, made by ".\gradlew.bat desktopImage") on a fresh
 * data folder that holds a .env with an obviously synthetic GEMINI_API_KEY, and connects Playwright to the window's WebView2 over the
 * DevTools protocol (this script sets WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS itself; the application never does). The synthetic key is only
 * ever read for "is a key configured": no step presses a control that starts a job. The productions of steps 5 and 9 are asked of the studio's API from
 * inside the window's page with the placeholder provider named, and followed on the matrix in that page.
 *
 * THIS OPENS ONE REAL TAB in the person's default browser (step 7: the application hands an outside address to it). Nothing else leaves
 * the machine. The application's window is shown while it runs (a hidden or minimised start does not keep it off the screen: see "start()"); the script never
 * moves the pointer, types or brings a window to the front. It never touches %LOCALAPPDATA%\Proofset: the data folder is always a new one.
 *
 * Steps (each prints PASS or FAIL; the last line is "DESKTOP <n> passed, <m> failed", and the exit code is 0 only when none failed):
 *   1 the page is there within 180 s     2 /api/health      3 the request guard     4 the synthetic key is shown nowhere
 *   5 a production run (placeholder)     6 a download       7 outside addresses     8 a second start     9 closing
 *  10 a second run on the same data does not seed again, shows what step 5 made, and closes
 * Environment: DESKTOP_EXE (the exe), DESKTOP_DATA (the data folder: must be new or empty), DESKTOP_SKIP (steps to skip,
 * "7,8"; a run that skips a step is not the full check), DRIVE_SUITE=1 (also runs drive-all.mjs, the whole browser suite, against a second keyless
 * instance of the application, before step 9). "--capture <file.png>" starts the application once with its window shown, saves a picture of
 * that window and closes it again.
 */
import { spawn, spawnSync } from 'node:child_process'
import { existsSync, mkdirSync, mkdtempSync, readdirSync, readFileSync, statSync, writeFileSync } from 'node:fs'
import { connect, createServer } from 'node:net'
import { request } from 'node:http'
import { tmpdir } from 'node:os'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { chromium } from 'playwright'

const here = dirname(fileURLToPath(import.meta.url))
const argv = process.argv.slice(2)
const captureAt = argv.includes('--capture') ? resolve(argv[argv.indexOf('--capture') + 1]) : null
const positional = argv.filter((a, i) => !a.startsWith('--') && argv[i - 1] !== '--capture')
const exe = resolve(
  process.env.DESKTOP_EXE ??
    positional[0] ??
    join(here, '..', '..', 'build', 'desktop', 'image', 'Proofset', 'Proofset.exe')
)
const skip = new Set((process.env.DESKTOP_SKIP ?? '').split(',').filter(Boolean).map(Number))
const SYNTHETIC_KEY = 'synthetic-desktop-check-key-0f3a9c51d7e2'
const CAMPAIGN = 'summer-refresh'

let passed = 0
let failed = 0
function check(name, ok, detail = '') {
  if (ok) passed += 1
  else failed += 1
  console.log((ok ? 'PASS ' : 'FAIL ') + name + (detail ? '  [' + detail + ']' : ''))
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
async function until(fn, ms, every = 100) {
  const end = Date.now() + ms
  for (;;) {
    const v = await fn()
    if (v) return v
    if (Date.now() > end) return null
    await sleep(every)
  }
}
const quote = (s) => "'" + s.replace(/'/g, "''") + "'"

// ---- the operating system: windows, processes and locks (PowerShell; nothing is changed except one WM_CLOSE) ------------------------
const HELPERS = String.raw`
Add-Type -ReferencedAssemblies System.Drawing -TypeDefinition @"
using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;
using System.Text;
public static class Win {
  delegate bool EnumProc(IntPtr h, IntPtr l);
  [DllImport("user32.dll")] static extern bool EnumWindows(EnumProc p, IntPtr l);
  [DllImport("user32.dll")] static extern bool EnumChildWindows(IntPtr parent, EnumProc p, IntPtr l);
  [DllImport("user32.dll")] static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
  [DllImport("user32.dll")] static extern bool IsWindowVisible(IntPtr h);
  [DllImport("user32.dll")] static extern bool IsIconic(IntPtr h);
  [DllImport("user32.dll")] static extern IntPtr GetForegroundWindow();
  [DllImport("user32.dll", CharSet = CharSet.Unicode)] static extern int GetWindowText(IntPtr h, StringBuilder s, int n);
  [DllImport("user32.dll", CharSet = CharSet.Unicode)] static extern int GetClassName(IntPtr h, StringBuilder s, int n);
  [DllImport("user32.dll")] static extern bool GetWindowRect(IntPtr h, out RECT r);
  [DllImport("user32.dll")] public static extern bool PostMessage(IntPtr h, uint m, IntPtr w, IntPtr l);
  [DllImport("user32.dll")] static extern bool PrintWindow(IntPtr h, IntPtr hdc, uint flags);
  [StructLayout(LayoutKind.Sequential)] struct RECT { public int Left, Top, Right, Bottom; }
  static string Text(IntPtr h) { var s = new StringBuilder(512); GetWindowText(h, s, s.Capacity); return s.ToString(); }
  static string Cls(IntPtr h) { var s = new StringBuilder(256); GetClassName(h, s, s.Capacity); return s.ToString(); }
  public static uint ForegroundPid() { uint pid; GetWindowThreadProcessId(GetForegroundWindow(), out pid); return pid; }
  // One line per top-level window of the given processes: hwnd, pid, class, visible, iconic, left, top, right, bottom, title, text of the child controls.
  public static List<string> Windows(HashSet<uint> pids) {
    var lines = new List<string>();
    EnumWindows((h, l) => {
      uint pid; GetWindowThreadProcessId(h, out pid);
      if (!pids.Contains(pid)) return true;
      RECT r; GetWindowRect(h, out r);
      var kids = new List<string>();
      EnumChildWindows(h, (c, l2) => { var t = Text(c); if (t.Length > 0) kids.Add(t); return true; }, IntPtr.Zero);
      lines.Add(string.Join("\t", new string[] { h.ToInt64().ToString(), pid.ToString(), Cls(h), IsWindowVisible(h) ? "1" : "0", IsIconic(h) ? "1" : "0",
        r.Left.ToString(), r.Top.ToString(), r.Right.ToString(), r.Bottom.ToString(), Text(h), string.Join(" / ", kids) }));
      return true;
    }, IntPtr.Zero);
    return lines;
  }
  public static void Capture(IntPtr h, string path) {
    RECT r; GetWindowRect(h, out r);
    using (var bmp = new System.Drawing.Bitmap(r.Right - r.Left, r.Bottom - r.Top))
    using (var g = System.Drawing.Graphics.FromImage(bmp)) {
      IntPtr dc = g.GetHdc();
      try { PrintWindow(h, dc, 2); } finally { g.ReleaseHdc(dc); }
      bmp.Save(path, System.Drawing.Imaging.ImageFormat.Png);
    }
  }
}
"@
function Tree([int]$root) {
  $all = Get-CimInstance Win32_Process | Select-Object ProcessId, ParentProcessId
  $set = New-Object System.Collections.Generic.List[int]
  $set.Add($root)
  for ($i = 0; $i -lt $set.Count; $i++) { foreach ($p in $all) { if ($p.ParentProcessId -eq $set[$i] -and -not $set.Contains([int]$p.ProcessId)) { $set.Add([int]$p.ProcessId) } } }
  return $set
}
`
function powershell(body) {
  const r = spawnSync(
    'powershell.exe',
    ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-Command', '-'],
    { input: HELPERS + '\n' + body, encoding: 'utf8', windowsHide: true, timeout: 60000 }
  )
  if (r.status !== 0) throw new Error('powershell failed: ' + (r.stderr || r.stdout).slice(0, 400))
  return r.stdout.trim()
}
const lines = (text) => text.split(/\r?\n/).filter(Boolean)
/** The top-level windows of a process and of everything it started. */
function windowsOf(pid) {
  const out = powershell(
    '$pids = New-Object "System.Collections.Generic.HashSet[uint32]"; Tree ' +
      pid +
      ' | ForEach-Object { [void]$pids.Add([uint32]$_) }; [Win]::Windows($pids) | ForEach-Object { $_ }'
  )
  return lines(out).map((line) => {
    const [hwnd, wpid, cls, visible, iconic, left, top, right, bottom, title, kids] = line.split('\t')
    return {
      hwnd,
      pid: Number(wpid),
      cls,
      visible: visible === '1',
      iconic: iconic === '1',
      rect: [left, top, right, bottom].map(Number),
      title,
      kids: kids ?? ''
    }
  })
}
/** The application's window (SWT also makes a hidden message window of the same class, which has a different title and is never shown). */
const shellWindows = (pid) =>
  windowsOf(pid).filter((w) => w.cls.startsWith('SWT_Window') && w.visible && w.title !== '')
const treeOf = (pid) => lines(powershell('Tree ' + pid + ' | ForEach-Object { $_ }')).map(Number)
const closeWindow = (hwnd) =>
  powershell('[void][Win]::PostMessage([IntPtr]' + hwnd + ', 0x10, [IntPtr]::Zero, [IntPtr]::Zero)')
const foregroundPid = () => Number(powershell('[Win]::ForegroundPid()'))
const capture = (hwnd, file) => powershell('[Win]::Capture([IntPtr]' + hwnd + ', ' + quote(file) + ')')
const webViewProcesses = (data) =>
  Number(
    powershell(
      '(Get-CimInstance Win32_Process -Filter "Name = \'msedgewebview2.exe\'" | Where-Object { $_.CommandLine -and $_.CommandLine.ToLower().Contains(' +
        quote(data.toLowerCase()) +
        ') } | Measure-Object).Count'
    )
  )
/** HELD while a process holds the instance lock, FREE when the lock can be taken. */
const lockState = (file) =>
  powershell(
    '$fs = [IO.File]::Open(' +
      quote(file) +
      ', "OpenOrCreate", "ReadWrite", "ReadWrite"); try { $fs.Lock(0, 1); $fs.Unlock(0, 1); "FREE" } catch [IO.IOException] { "HELD" } finally { $fs.Dispose() }'
  )

// ---- the application ------------------------------------------------------------------------------------------------------------------
const freePort = () =>
  new Promise((ok, no) => {
    const s = createServer()
    s.on('error', no)
    s.listen(0, '127.0.0.1', () => {
      const p = s.address().port
      s.close(() => ok(p))
    })
  })
const refuses = (port) =>
  new Promise((ok) => {
    const s = connect(port, '127.0.0.1')
    s.on('connect', () => {
      s.destroy()
      ok(false)
    })
    s.on('error', () => ok(true))
  })

const dataFolder = resolve(process.env.DESKTOP_DATA ?? mkdtempSync(join(tmpdir(), 'proofset-desktop-')))
const localAppData = process.env.LOCALAPPDATA ? resolve(process.env.LOCALAPPDATA, 'Proofset').toLowerCase() : null
if (dataFolder.toLowerCase() === localAppData) throw new Error('refusing to run on the real data folder ' + dataFolder)
mkdirSync(dataFolder, { recursive: true })
if (readdirSync(dataFolder).length > 0 && !process.env.DESKTOP_REUSE)
  throw new Error('the data folder ' + dataFolder + ' is not empty: the check needs a fresh one')
if (!existsSync(exe)) throw new Error('no application at ' + exe + ' (build it with: .\\gradlew.bat desktopImage)')
if (!existsSync(join(dataFolder, '.env')))
  writeFileSync(join(dataFolder, '.env'), 'GEMINI_API_KEY=' + SYNTHETIC_KEY + '\n')
const logFile = join(dataFolder, 'logs', 'studio.log')
const readLog = () => (existsSync(logFile) ? readFileSync(logFile, 'utf8') : '')
const everything = []

/** Starts the exe on the data folder; the run says when it began, how it ended and where its DevTools port is. */
async function start({ label = 'run' } = {}) {
  const cdp = await freePort()
  const env = { ...process.env, WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS: '--remote-debugging-port=' + cdp }
  delete env.GEMINI_API_KEY
  delete env.OPENAI_API_KEY
  // Measured on this machine: neither Node's windowsHide nor a minimised start (Start-Process -WindowStyle Minimized) keeps the window off the
  // screen (the shell was visible and not minimised in both runs; presumably SWT's own ShowWindow call overrides the start style). So it is started plainly.
  const child = spawn(exe, ['--data', dataFolder], { env, stdio: 'ignore', windowsHide: true })
  const pid = child.pid
  const run = { label, child, cdp, pid, started: Date.now(), exited: false, code: undefined, endedAt: 0 }
  child.on('exit', (code) => {
    run.exited = true
    run.code = code
    run.endedAt = Date.now()
  })
  everything.push(run)
  return run
}
const targets = async (port) => {
  try {
    return await (await fetch('http://127.0.0.1:' + port + '/json/list')).json()
  } catch {
    return null
  }
}
/** Waits until the window shows the studio's page; resolves {origin, ms} or null. */
async function waitForPage(run, ms) {
  const found = await until(async () => {
    if (run.exited) return { gone: true }
    const list = await targets(run.cdp)
    const page = list?.find((t) => t.type === 'page' && /^http:\/\/127\.0\.0\.1:\d+\//.test(t.url))
    return page ? { origin: new URL(page.url).origin, ms: Date.now() - run.started } : null
  }, ms)
  return found && !found.gone ? found : null
}
async function attach(run) {
  const browser = await chromium.connectOverCDP('http://127.0.0.1:' + run.cdp)
  const page = await until(
    () =>
      browser
        .contexts()
        .flatMap((c) => c.pages())
        .find((p) => /^http:\/\/127\.0\.0\.1:\d+\//.test(p.url())),
    20000
  )
  if (!page)
    throw new Error(
      'Playwright found no page of the application among ' +
        browser
          .contexts()
          .flatMap((c) => c.pages())
          .map((p) => p.url())
          .join(', ')
    )
  return { browser, page }
}
async function closeAndWait(run, ms) {
  const shell = shellWindows(run.pid)[0]
  if (shell) closeWindow(shell.hwnd)
  await until(() => run.exited, ms)
}
function stopAll() {
  for (const run of everything)
    if (!run.exited) spawnSync('taskkill', ['/PID', String(run.pid), '/T', '/F'], { windowsHide: true })
}
process.on('exit', stopAll)

/** A request made from Node (not from the page), with a Host header of its own choosing. */
function send(origin, method, path, headers = {}, body) {
  return new Promise((ok, no) => {
    const url = new URL(origin)
    const req = request({ host: url.hostname, port: url.port, method, path, headers }, (res) => {
      const chunks = []
      res.on('data', (c) => chunks.push(c))
      res.on('end', () => ok({ status: res.statusCode, body: Buffer.concat(chunks).toString('utf8') }))
    })
    req.on('error', no)
    if (body) req.write(body)
    req.end()
  })
}

/**
 * Asks the studio to produce a campaign from inside the window's page (the request and the progress both pass through the WebView), with the
 * placeholder provider named. The page must already show a page of the studio. Resolves {status, json, text}.
 */
function produceWithPlaceholder(page, campaignId) {
  return page.evaluate(async (id) => {
    const res = await fetch('/api/campaigns/' + id + '/produce', {
      method: 'POST',
      headers: { 'X-Studio-Request': '1', 'Content-Type': 'application/json' },
      body: JSON.stringify({ provider: 'placeholder', design: 'keep' })
    })
    const text = await res.text()
    let json = null
    try {
      json = JSON.parse(text)
    } catch {
      json = null
    }
    return { status: res.status, json, text: text.slice(0, 160) }
  }, campaignId)
}

async function main() {
  console.log(
    'Application: ' +
      exe +
      '\nData folder: ' +
      dataFolder +
      '\nWindow: ' +
      (captureAt ? 'one start, for one picture' : 'shown while it runs')
  )

  if (captureAt) {
    const run = await start({ label: 'capture' })
    const ready = await waitForPage(run, 180000)
    if (!ready) throw new Error('the page did not appear')
    await sleep(1500)
    const shell = shellWindows(run.pid)[0]
    if (!shell) throw new Error('no window found')
    capture(shell.hwnd, captureAt)
    console.log(
      'Window: "' +
        shell.title +
        '" visible=' +
        shell.visible +
        ' rect=' +
        shell.rect.join(',') +
        ' picture=' +
        captureAt
    )
    await closeAndWait(run, 15000)
    console.log('Closed, exit code ' + run.code)
    return
  }

  // ---- 1 ----
  const first = await start({ label: 'first start' })
  const foregroundBefore = foregroundPid()
  const ready = await waitForPage(first, 180000)
  check(
    'step 1: the page is there within 180 s, at an address on 127.0.0.1',
    !!ready,
    ready ? ready.origin + ' after ' + ready.ms + ' ms' : 'no page; exit code ' + first.code
  )
  if (!ready) return
  const origin = ready.origin
  const port = Number(new URL(origin).port)
  const firstStartMs = ready.ms
  const { browser, page } = await attach(first)
  await page
    .waitForFunction(
      () => /Golden Mornings/.test(document.body.innerText) && /Summer Refresh/.test(document.body.innerText),
      null,
      { timeout: 60000 }
    )
    .catch(() => {})
  const title = await page.title()
  const listed = await page.evaluate(() => document.body.innerText)
  check(
    'step 1: the title ends in "Proofset" and two campaigns are listed',
    title.endsWith('Proofset') && /Golden Mornings/.test(listed) && /Summer Refresh/.test(listed),
    title
  )
  const shellNow = shellWindows(first.pid)[0]
  check(
    'step 1: the window title follows the page and is not an address',
    !!shellNow && shellNow.title.endsWith('Proofset') && !/^https?:|127\.0\.0\.1/.test(shellNow.title),
    shellNow?.title ?? 'no window'
  )
  console.log(
    'INFO window visible=' +
      (shellNow?.visible ?? 'n/a') +
      ' iconic=' +
      (shellNow?.iconic ?? 'n/a') +
      ' rect=' +
      (shellNow?.rect.join(',') ?? 'n/a') +
      '; foreground window belongs to the application: ' +
      treeOf(first.pid).includes(foregroundPid()) +
      ' (before the start: ' +
      treeOf(first.pid).includes(foregroundBefore) +
      ')'
  )
  console.log('INFO the first start (seeding) showed the page after ' + firstStartMs + ' ms')
  console.log(
    'INFO top-level windows of the application: ' +
      windowsOf(first.pid)
        .map((w) => w.cls + ' "' + w.title + '" visible=' + w.visible)
        .join('; ')
  )

  // ---- 2 ----
  if (!skip.has(2)) {
    const health = await send(origin, 'GET', '/api/health')
    check('step 2: /api/health answers ok', health.status === 200 && JSON.parse(health.body).ok === true, health.body)
  }

  // ---- 3 ----
  if (!skip.has(3)) {
    const noHeader = await send(origin, 'POST', '/api/campaigns/' + CAMPAIGN + '/archive', { 'Content-Length': '0' })
    check(
      'step 3: a POST without X-Studio-Request is answered 403',
      noHeader.status === 403,
      noHeader.status + ' ' + noHeader.body.slice(0, 80)
    )
    const otherHost = await send(origin, 'GET', '/api/health', { Host: 'other.example:' + port })
    check(
      'step 3: a request naming another Host is answered 403',
      otherHost.status === 403,
      otherHost.status + ' ' + otherHost.body.slice(0, 80)
    )
    const stillThere = await send(origin, 'GET', '/api/campaigns/' + CAMPAIGN)
    check(
      'step 3: the refused POST changed nothing',
      stillThere.status === 200 && !/"archived":true/.test(stillThere.body)
    )
  }

  // ---- 4 ----
  if (!skip.has(4)) {
    const providers = await send(origin, 'GET', '/api/providers')
    const list = JSON.parse(providers.body)
    const gemini = list.find((p) => p.id === 'gemini')
    check(
      'step 4: /api/providers reports Gemini available',
      providers.status === 200 && gemini?.available === true,
      JSON.stringify(gemini)
    )
    const bodies = [
      providers.body,
      (await send(origin, 'GET', '/api/health')).body,
      (await send(origin, 'GET', '/api/campaigns')).body,
      (await send(origin, 'GET', '/api/campaigns/' + CAMPAIGN)).body
    ]
    check(
      'step 4: the synthetic key is in no response body',
      bodies.every((b) => !b.includes(SYNTHETIC_KEY))
    )
    const inPage = await page.evaluate(
      (key) =>
        document.documentElement.outerHTML.includes(key) ||
        JSON.stringify(localStorage).includes(key) ||
        JSON.stringify(sessionStorage).includes(key) ||
        document.title.includes(key),
      SYNTHETIC_KEY
    )
    check('step 4: the synthetic key is nowhere in the page', !inPage)
    check(
      'step 4: the log names only whether each key is set',
      /GEMINI_API_KEY set/.test(readLog()) &&
        /OPENAI_API_KEY not set/.test(readLog()) &&
        !readLog().includes(SYNTHETIC_KEY)
    )
  }

  // ---- 5 ----
  // The production is asked of the studio's API from inside the window's page, with the placeholder named, and followed on the matrix in that
  // page. No control that starts a job is pressed: the instance holds a (synthetic) provider key, so a job started from the screen could name
  // a real provider and the key would be sent to that provider's address.
  let producedJob = null
  if (!skip.has(5)) {
    await page.goto(origin + '/campaigns')
    const taken = await produceWithPlaceholder(page, CAMPAIGN)
    const jobId = typeof taken.json?.jobId === 'string' ? taken.json.jobId : null
    if (!jobId) {
      check(
        'step 5: the studio took a production that names the placeholder provider, and made no call to any other',
        false,
        'status ' + taken.status + ' ' + taken.text
      )
      check('step 5: the production run completes with the placeholder provider', false, 'no job was taken')
      check('step 5: its progress arrived in the page, stage by stage', false, 'no job was taken')
    } else {
      await page.goto(origin + '/campaigns/' + CAMPAIGN + '/matrix')
      const run = page.locator('.mx-production .jp') // titled "Creating creatives" while it runs, "Creatives created" once it succeeded
      await run.waitFor({ timeout: 30000 })
      // Every distinct look of the card, in the order it was seen: its phase, the state of each stage and its accessible name (its heading).
      const snaps = []
      const began = Date.now()
      const done = await until(
        async () => {
          const now = await run
            .evaluate(
              (el) => ({
                phase: el.getAttribute('data-phase') ?? '',
                states: [...el.querySelectorAll('.jp-stage')].map((e) => e.getAttribute('data-state') ?? ''),
                name: el.getAttribute('aria-label') ?? ''
              }),
              undefined,
              { timeout: 5000 }
            )
            .catch(() => null)
          if (!now) return null
          const last = snaps[snaps.length - 1]
          if (
            !last ||
            last.phase !== now.phase ||
            last.name !== now.name ||
            last.states.join(',') !== now.states.join(',')
          )
            snaps.push(now)
          return ['succeeded', 'failed', 'cancelled'].includes(now.phase) ? now.phase : null
        },
        240000,
        120
      )
      // The card reads the campaign again before it words the result, so its heading changes a moment after its phase does.
      await run
        .locator('.jp-outs')
        .waitFor({ timeout: 20000 })
        .catch(() => {})
      const endName = await run.getAttribute('aria-label', { timeout: 5000 }).catch(() => null)
      const followed = await run.getAttribute('data-job', { timeout: 5000 }).catch(() => null)
      const stages = await run.locator('.jp-stage').evaluateAll((els) => els.map((e) => e.getAttribute('data-state')))
      const jobs = JSON.parse((await send(origin, 'GET', '/api/campaigns/' + CAMPAIGN + '/jobs')).body)
      const listed = jobs.find((j) => j.id === jobId) ?? null
      const detail = JSON.parse((await send(origin, 'GET', '/api/jobs/' + jobId)).body)
      // What the server holds of the job: the request it was accepted with, and the provider calls it made (the placeholder's calls say so themselves).
      const calls = (detail.events ?? []).filter((e) => e.type === 'providerCall')
      check(
        'step 5: the studio took a production that names the placeholder provider, and made no call to any other',
        taken.status === 202 &&
          listed?.kind === 'produce' &&
          listed.request?.provider === 'placeholder' &&
          calls.every((e) => e.data?.provider === 'placeholder' && e.data?.placeholder === true),
        'status ' +
          taken.status +
          ', request ' +
          JSON.stringify(listed?.request) +
          ', ' +
          calls.length +
          ' provider calls, providers ' +
          [...new Set(calls.map((e) => e.data?.provider))].join(',')
      )
      check(
        'step 5: the production run completes with the placeholder provider',
        done === 'succeeded' && listed?.status === 'succeeded' && listed.result?.built > 0,
        'phase ' +
          done +
          ', job ' +
          listed?.status +
          ', ' +
          JSON.stringify(listed?.result) +
          ', ' +
          Math.round((Date.now() - began) / 1000) +
          ' s'
      )
      // The live run reached the page: a snapshot in phase "running" with a stage not yet done, under the heading "Creating creatives"; the card ends as "Creatives created".
      const sawRunning = snaps.some(
        (s) => s.phase === 'running' && s.states.some((x) => x !== 'done') && s.name === 'Creating creatives'
      )
      const phases = snaps.map((s) => s.phase).filter((p, i, all) => all.indexOf(p) === i)
      const mostDone = Math.max(
        0,
        ...snaps.filter((s) => s.phase === 'running').map((s) => s.states.filter((x) => x === 'done').length)
      )
      check(
        'step 5: its progress arrived in the page, stage by stage',
        followed === jobId &&
          sawRunning &&
          stages.length >= 3 &&
          stages.every((s) => s === 'done') &&
          endName === 'Creatives created',
        'card of job ' +
          followed +
          ', phases ' +
          phases.join('>') +
          ', ' +
          mostDone +
          ' of ' +
          stages.length +
          ' stages done at most while running, ' +
          snaps.length +
          ' distinct looks, ended as "' +
          endName +
          '"'
      )
      producedJob = listed?.status === 'succeeded' ? listed : null
    }
  }

  // ---- 6 ----
  if (!skip.has(6)) {
    const downloads = mkdtempSync(join(tmpdir(), 'proofset-downloads-'))
    const session = await browser.newBrowserCDPSession()
    await session.send('Browser.setDownloadBehavior', {
      behavior: 'allow',
      downloadPath: downloads,
      eventsEnabled: true
    })
    await page.goto(origin + '/campaigns/' + CAMPAIGN)
    await page.getByText('Campaign file', { exact: true }).first().click()
    await page.locator('details.cf-tech summary').click()
    await page.getByRole('link', { name: 'Download the campaign file' }).click()
    const file = await until(
      () => readdirSync(downloads).find((f) => !f.endsWith('.crdownload') && !f.endsWith('.tmp')),
      30000,
      200
    )
    const size = file ? statSync(join(downloads, file)).size : 0
    let parsed = false
    try {
      parsed = JSON.parse(readFileSync(join(downloads, file), 'utf8')).id === CAMPAIGN
    } catch {
      parsed = false
    }
    check(
      'step 6: a download started from the page completes',
      !!file && size > 100 && parsed,
      file ? file + ', ' + size + ' bytes in ' + downloads : 'no file arrived in ' + downloads
    )
  }

  // ---- 7 ----
  if (!skip.has(7)) {
    const pagesBefore = browser
      .contexts()
      .flatMap((c) => c.pages())
      .filter((p) => !p.url().startsWith('about:')).length
    await page.goto(origin + '/campaigns')
    await page.evaluate(() => {
      window.location.href = 'https://example.com/'
    })
    await until(() => readLog().includes('Handed to the default browser: https://example.com/'), 15000, 200)
    await sleep(1500)
    check('step 7: an outside address leaves the window on the app', page.url().startsWith(origin), page.url())
    check(
      'step 7: the log has the hand-off line',
      readLog().includes('Handed to the default browser: https://example.com/')
    )
    await page.evaluate(() => {
      const a = document.createElement('a')
      a.id = 'desktop-check-popup'
      a.href = 'file:///C:/Windows/win.ini'
      a.target = '_blank'
      a.textContent = 'popup'
      document.body.append(a)
    })
    await page.locator('#desktop-check-popup').click()
    await sleep(2500)
    const pagesAfter = browser
      .contexts()
      .flatMap((c) => c.pages())
      .filter((p) => !p.url().startsWith('about:')).length
    check(
      'step 7: a file: address in a new window adds no page',
      pagesAfter <= pagesBefore,
      pagesBefore + ' pages before, ' + pagesAfter + ' after'
    )
    // Edge itself blocks a file: address that an http page asks for, before SWT is told, so for this address there is no refusal line to find
    // (measured: nothing is logged and no page appears). The refusal path of the window is exercised by a data: address, which Edge does hand over.
    console.log('INFO the log has a refusal line for the file: address: ' + /Refused to open file:/.test(readLog()))
    await page.evaluate(() => {
      const a = document.createElement('a')
      a.id = 'desktop-check-popup-data'
      a.href = 'data:text/plain,refused'
      a.target = '_blank'
      a.textContent = 'popup'
      document.body.append(a)
    })
    await page.locator('#desktop-check-popup-data').click()
    await until(() => /Refused to open data:/.test(readLog()), 15000, 200)
    const pagesData = browser
      .contexts()
      .flatMap((c) => c.pages())
      .filter((p) => !p.url().startsWith('about:')).length
    check(
      'step 7: a data: address in a new window adds no page and the log has the refusal line',
      pagesData <= pagesBefore && /Refused to open data:/.test(readLog()),
      pagesBefore + ' pages before, ' + pagesData + ' after'
    )

    // A window that the page opened asks for a window of its own: the request must be cancelled, not shown as a free WebView2 popup that route() never sees.
    const visibleBefore = new Set(
      windowsOf(first.pid)
        .filter((w) => w.visible)
        .map((w) => w.hwnd)
    )
    const clicked = await page.evaluate(() => {
      const w = window.open('')
      if (!w) return false
      w.document.body.innerHTML = '<a id=n target=_blank href="https://example.com/nested">n</a>'
      w.document.getElementById('n').click()
      return true
    })
    check('step 7: the page could open a window and click a target=_blank link written into it', clicked === true)
    await sleep(3000)
    const listing = (await targets(first.cdp)) ?? []
    const nestedPage = listing.find((t) => t.url.includes('/nested'))
    const newWindows = windowsOf(first.pid).filter((w) => w.visible && !visibleBefore.has(w.hwnd))
    check(
      'step 7: a window opened by an opened window is cancelled: no page of /nested exists',
      !nestedPage,
      nestedPage ? nestedPage.url : listing.length + ' targets listed'
    )
    check(
      'step 7: it adds no visible top-level window',
      newWindows.length === 0,
      newWindows.map((w) => w.cls + ' "' + w.title + '"').join('; ')
    )
    check(
      'step 7: the log has no hand-off line for /nested',
      !/Handed to the default browser: [^\n]*\/nested/.test(readLog())
    )
  }

  // ---- 8 ----
  if (!skip.has(8)) {
    const held = lockState(join(dataFolder, 'proofset.lock'))
    check('step 8: the instance lock is held while the application runs', held === 'HELD', held)
    const second = await start({ label: 'second start' })
    // The box is there before its text is: wait for the box that holds the sentence, and fall back to any box so that it is reported and closed.
    const boxOf = () => windowsOf(second.pid).find((w) => w.cls === '#32770')
    const box =
      (await until(
        () => {
          const w = boxOf()
          return w && /already running/.test(w.kids) ? w : null
        },
        60000,
        300
      )) ?? boxOf()
    check(
      'step 8: a second start on the same data folder shows its box',
      !!box && /already running/.test(box.kids),
      box ? '"' + box.title + '": ' + box.kids : 'no box; exit code ' + second.code
    )
    if (box) closeWindow(box.hwnd)
    await until(() => second.exited, 20000)
    check(
      'step 8: once the box is closed the second start exits 0',
      second.exited && second.code === 0,
      'exit code ' + second.code
    )
    const shells = shellWindows(first.pid)
    check('step 8: one window remains', shells.length === 1 && !first.exited, shells.length + ' windows')
  }

  // ---- the whole drive suite, against the packaged runtime's server ----
  // The suite expects a studio with no provider key (drive-generation asserts "only the placeholder is available"), and step 4 needs a key, so the
  // suite runs against a second instance of the application on its own new data folder with no .env. It starts on the fallback port.
  if (process.env.DRIVE_SUITE === '1') {
    const keyless = dataFolder + '-suite'
    mkdirSync(keyless, { recursive: true })
    const env = {
      ...process.env,
      WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS: '--remote-debugging-port=' + (await freePort())
    }
    delete env.GEMINI_API_KEY
    delete env.OPENAI_API_KEY
    const child = spawn(exe, ['--data', keyless], { env, stdio: 'ignore', windowsHide: true })
    const other = {
      pid: child.pid,
      started: Date.now(),
      exited: false,
      code: undefined,
      cdp: Number(env.WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS.split('=')[1])
    }
    child.on('exit', (code) => {
      other.exited = true
      other.code = code
    })
    everything.push(other)
    const there = await waitForPage(other, 180000)
    check(
      'the drive suite: a second, keyless instance shows its page',
      !!there,
      there ? there.origin + ' after ' + there.ms + ' ms (the first instance holds 7077)' : 'no page'
    )
    if (there) {
      const logs = mkdtempSync(join(tmpdir(), 'proofset-suite-'))
      const suite = spawnSync(process.execPath, [join(here, 'drive-all.mjs')], {
        env: { ...process.env, BASE: there.origin, DRIVE_LOGS: logs, SHOTS: logs },
        encoding: 'utf8',
        windowsHide: true,
        maxBuffer: 64 * 1024 * 1024,
        timeout: 40 * 60 * 1000
      })
      const out = (suite.stdout ?? '') + (suite.stderr ?? '')
      const total =
        lines(out)
          .filter((l) => l.startsWith('TOTAL'))
          .pop() ?? '(no TOTAL line)'
      console.log(
        'INFO the drive suite against the application: exit ' + suite.status + ', ' + total + ' (logs in ' + logs + ')'
      )
      if (suite.status !== 0)
        console.log(
          lines(out)
            .filter((l) => /^FAIL|MISMATCH/.test(l))
            .slice(0, 20)
            .join('\n')
        )
      check("the drive suite passes against the application's own server", suite.status === 0, total)
    }
    const shell = shellWindows(other.pid)[0]
    if (shell) closeWindow(shell.hwnd)
    await until(() => other.exited, 20000)
    check(
      'the drive suite: the second instance closes with exit 0',
      other.exited && other.code === 0,
      'exit ' + other.code
    )
  }

  // ---- 9 ----
  if (!skip.has(9)) {
    // The host asks before it closes a page with unsaved changes (the page is made to hold some) and while a job runs; Cancel (WM_CLOSE on the box) keeps the window.
    await page.goto(origin + '/campaigns')
    await page.evaluate(() => {
      window.desktopCheckGuard = (e) => e.preventDefault()
      window.addEventListener('beforeunload', window.desktopCheckGuard)
    })
    closeWindow(shellWindows(first.pid)[0].hwnd)
    const unsavedBox = await until(() => windowsOf(first.pid).find((w) => w.cls === '#32770'), 20000, 200)
    check(
      'step 9: closing a page that holds unsaved changes asks first',
      !!unsavedBox && /not saved/.test(unsavedBox.kids),
      unsavedBox ? unsavedBox.kids : 'no box'
    )
    if (unsavedBox) closeWindow(unsavedBox.hwnd)
    await sleep(1500)
    check('step 9: Cancel keeps the window open', !first.exited && shellWindows(first.pid).length === 1)
    await page.evaluate(() => window.removeEventListener('beforeunload', window.desktopCheckGuard))
    // The second production is asked of the studio the same way as in step 5 (from the page, the placeholder named, no control pressed) and followed on the matrix.
    const second = await produceWithPlaceholder(page, 'migasol-golden-mornings')
    const secondId = typeof second.json?.jobId === 'string' ? second.json.jobId : null
    if (!secondId) {
      check(
        'step 9: closing while a job runs asks first',
        false,
        'the studio took no production: status ' + second.status + ' ' + second.text
      )
    } else {
      await page.goto(origin + '/campaigns/migasol-golden-mornings/matrix')
      const card = page.locator('.mx-production .jp[data-job="' + secondId + '"]')
      // The card of the second job must be seen running, under the heading "Creating creatives", before the window is closed.
      let running = false
      try {
        await page
          .locator('.mx-production .jp[data-job="' + secondId + '"][data-phase="running"]')
          .waitFor({ timeout: 30000 })
        running = (await card.getAttribute('aria-label', { timeout: 5000 })) === 'Creating creatives'
      } catch {
        running = false
      }
      if (!running) {
        const phaseNow = await card.getAttribute('data-phase', { timeout: 2000 }).catch(() => null)
        check(
          'step 9: closing while a job runs asks first',
          false,
          'the card of job ' + secondId + ' was not seen running (phase ' + (phaseNow ?? 'none') + ')'
        )
      } else {
        closeWindow(shellWindows(first.pid)[0].hwnd)
        const jobBox = await until(() => windowsOf(first.pid).find((w) => w.cls === '#32770'), 20000, 200)
        check(
          'step 9: closing while a job runs asks first',
          !!jobBox && /job/.test(jobBox.kids),
          jobBox ? jobBox.kids : 'no box (the run may have ended first)'
        )
        if (jobBox) closeWindow(jobBox.hwnd)
        await until(
          async () =>
            ['succeeded', 'failed', 'cancelled'].includes(
              (await card.getAttribute('data-phase', { timeout: 5000 }).catch(() => null)) ?? ''
            ),
          180000,
          300
        )
      }
    }
  }
  await browser.close().catch(() => {})
  if (!skip.has(9)) {
    // Positive control for the "none remains" line below: while the application runs, the match on the data folder does find its WebView2 processes.
    const whileRunning = webViewProcesses(dataFolder)
    check(
      'step 9: the WebView2 processes of the data folder are found while it runs',
      whileRunning > 0,
      whileRunning + ' found'
    )
    const shell = shellWindows(first.pid)[0]
    if (shell) closeWindow(shell.hwnd)
    const closedAt = Date.now()
    await until(() => first.exited, 15000)
    check(
      'step 9: closing the window ends the launcher with exit code 0 within 15 s',
      first.exited && first.code === 0,
      first.exited ? 'exit ' + first.code + ' after ' + (first.endedAt - closedAt) + ' ms' : 'still running'
    )
    check('step 9: the port refuses connections', await refuses(port))
    await sleep(500)
    check(
      'step 9: no msedgewebview2.exe of the data folder remains',
      webViewProcesses(dataFolder) === 0,
      webViewProcesses(dataFolder) + ' left'
    )
    const free = lockState(join(dataFolder, 'proofset.lock'))
    check('step 9: the lock can be taken', free === 'FREE', free)
  } else {
    const shell = shellWindows(first.pid)[0]
    if (shell) closeWindow(shell.hwnd)
    await until(() => first.exited, 15000)
  }

  // ---- 10 ----
  if (!skip.has(10)) {
    const workspaceBefore = readFileSync(join(dataFolder, 'workspace', 'workspace.json'), 'utf8')
    const again = await start({ label: 'next start' })
    const next = await waitForPage(again, 180000)
    check('step 10: the next start shows the page', !!next, next ? next.ms + ' ms' : 'no page; exit code ' + again.code)
    if (next) {
      console.log('INFO the next start showed the page after ' + next.ms + ' ms')
      const workspaceAfter = readFileSync(join(dataFolder, 'workspace', 'workspace.json'), 'utf8')
      check('step 10: it did not seed again', workspaceAfter === workspaceBefore, workspaceAfter.slice(0, 80))
      const attached = await attach(again)
      await attached.page.goto(next.origin + '/campaigns/' + CAMPAIGN)
      await attached.page.getByText('Campaign file', { exact: true }).first().click()
      // The history of the campaign file names a production by what it made ("30 creatives created") with the state of the job ("Finished"); its row is the job's.
      const row = attached.page
        .locator(producedJob ? '.cf-list li[data-job="' + producedJob.id + '"]' : '.cf-list')
        .first()
      const history = await row.innerText({ timeout: 30000 }).catch(() => '')
      const rowStatus = producedJob ? await row.getAttribute('data-status', { timeout: 5000 }).catch(() => null) : null
      const jobs = JSON.parse((await send(next.origin, 'GET', '/api/campaigns/' + CAMPAIGN + '/jobs')).body)
      const built = producedJob?.result?.built
      const wanted =
        built === 0 ? 'No creatives created' : built + (built === 1 ? ' creative' : ' creatives') + ' created'
      check(
        'step 10: it shows what step 5 made',
        skip.has(5) ||
          (producedJob !== null &&
            jobs.some((j) => j.id === producedJob.id && j.status === 'succeeded') &&
            rowStatus === 'succeeded' &&
            history.includes(wanted) &&
            history.includes('Finished')),
        jobs.length + ' jobs listed; page: ' + history.replace(/\s+/g, ' ').slice(0, 80) + '; wanted "' + wanted + '"'
      )
      await attached.browser.close().catch(() => {})
      const shell = shellWindows(again.pid)[0]
      if (shell) closeWindow(shell.hwnd)
      await until(() => again.exited, 15000)
      check('step 10: it closes with exit 0', again.exited && again.code === 0, 'exit ' + again.code)
    }
  }

  // ---- 11 (not in the contract's list): closing while the first start is still seeding hides the window, lets the seed finish, then exits 0 ----
  if (!skip.has(11)) {
    const fresh = dataFolder + '-seeding'
    mkdirSync(fresh, { recursive: true })
    const env = {
      ...process.env,
      WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS: '--remote-debugging-port=' + (await freePort())
    }
    delete env.GEMINI_API_KEY
    delete env.OPENAI_API_KEY
    const child = spawn(exe, ['--data', fresh], { env, stdio: 'ignore', windowsHide: true })
    const seeding = { pid: child.pid, exited: false, code: undefined }
    child.on('exit', (code) => {
      seeding.exited = true
      seeding.code = code
    })
    everything.push(seeding)
    const shell = await until(() => shellWindows(seeding.pid)[0], 60000, 100)
    const seedFile = join(fresh, 'workspace', 'workspace.json')
    const seededAtClose = existsSync(seedFile)
    if (shell) closeWindow(shell.hwnd)
    const gone = await until(() => shellWindows(seeding.pid).length === 0, 5000, 100)
    await sleep(3000)
    const aliveLater = !seeding.exited
    check(
      'step 11: the close came while seeding (workspace.json did not exist yet), the window went away and the process was still alive 3 s later',
      !!shell && !seededAtClose && !!gone && aliveLater,
      'workspace.json at the close: ' + seededAtClose + ', window gone: ' + !!gone + ', alive after 3 s: ' + aliveLater
    )
    await until(() => seeding.exited, 90000, 300)
    check(
      'step 11: the seed finishes and the application then exits 0',
      seeding.exited && seeding.code === 0 && existsSync(join(fresh, 'workspace', 'workspace.json')),
      'exit ' + seeding.code + ', workspace.json ' + existsSync(join(fresh, 'workspace', 'workspace.json'))
    )
  }
}

try {
  await main()
} catch (e) {
  check(
    'the check ran to its end',
    false,
    String(e?.stack ?? e)
      .split('\n')
      .slice(0, 4)
      .join(' | ')
  )
}
stopAll()
if (!captureAt) console.log('DESKTOP ' + passed + ' passed, ' + failed + ' failed')
process.exit(captureAt ? 0 : failed === 0 && passed > 0 ? 0 : 1)
