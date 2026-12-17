// Stream format shared with SandboxFiles. No host mount, shell command or project path is accepted.
import fs from 'node:fs'
import path from 'node:path'
import { spawn } from 'node:child_process'

const work = '/job/project'
const cache = '/job/home/cache'
const env = {
  HOME: '/job/home', PATH: '/usr/local/bin:/usr/bin:/bin', LANG: 'C.UTF-8', CI: 'true',
  npm_config_registry: 'https://registry.npmjs.org/', npm_config_offline: 'true',
  npm_config_cache: cache, npm_config_logs_max: '0', npm_config_update_notifier: 'false',
  npm_config_ignore_scripts: 'true', npm_config_audit: 'false', npm_config_fund: 'false',
}
const maxFile = 32 * 1024 * 1024
const maxTotal = 128 * 1024 * 1024
const maxFiles = 5000
const maxLock = 8 * 1024 * 1024
const stop = code => process.exit(code)

// Refuse to process even the manifest when the daemon did not enforce the requested limits.
function verifyIsolation() {
  const read = file => fs.readFileSync(file, 'utf8').trim()
  const status = read('/proc/self/status')
  if (process.getuid() !== 1000 || process.getgid() !== 1000 ||
      !/^NoNewPrivs:\s+1$/m.test(status) || !/^Seccomp:\s+2$/m.test(status) ||
      !/^CapEff:\s+0+$/m.test(status) || fs.existsSync('/var/run/docker.sock')) stop(29)
  const devices = read('/proc/net/dev').split('\n').slice(2).map(row => row.split(':')[0].trim())
  if (devices.length !== 1 || devices[0] !== 'lo') stop(29)
  const mounts = read('/proc/self/mounts').split('\n').map(row => row.split(' '))
  if (!mounts.some(([, dir,, opts]) => dir === '/' && opts.split(',').includes('ro'))) stop(29)
  for (const [dir, mib] of [['/job', 512], ['/tmp', 32]]) {
    const mount = mounts.find(m => m[1] === dir)
    const stat = fs.statfsSync(dir)
    if (!mount || mount[2] !== 'tmpfs' || stat.blocks * stat.bsize > mib * 1024 * 1024 ||
        !['nosuid', 'nodev'].every(opt => mount[3].split(',').includes(opt)) ||
        (dir === '/tmp' && !mount[3].split(',').includes('noexec'))) stop(29)
  }
  // Read the private cgroup namespace, not the host's capacity or a Docker client setting.
  const limit = name => read('/sys/fs/cgroup/' + name)
  const [quota, period] = limit('cpu.max').split(/\s+/).map(Number)
  const memory = Number(limit('memory.max')), pids = Number(limit('pids.max'))
  if (!(quota > 0 && period > 0 && quota / period <= 1.5 && memory > 0 && memory <= 1024 ** 3 &&
        pids > 0 && pids <= 128 && limit('memory.swap.max') === '0')) stop(29)
}

// Length-prefixed UTF-8 names and byte arrays. A zero name length terminates a file set.
function read(size) {
  const data = Buffer.allocUnsafe(size)
  for (let i = 0; i < size;) {
    const n = fs.readSync(0, data, i, size - i)
    if (!n) stop(25)
    i += n
  }
  return data
}

function write(data) {
  for (let i = 0; i < data.length;) i += fs.writeSync(1, data, i, data.length - i)
}

function frame(data) {
  const size = Buffer.alloc(4)
  size.writeUInt32BE(data.length)
  write(size)
  write(data)
}

function importSource() {
  if (read(4).toString() !== 'CGV1') stop(25)
  fs.mkdirSync(work)
  // npm compacts its index even on a cache hit. Only the index is writable per job.
  fs.mkdirSync(cache + '/_cacache/tmp', { recursive: true })
  fs.cpSync('/opt/npm-cache/_cacache/index-v5', cache + '/_cacache/index-v5', { recursive: true })
  fs.symlinkSync('/opt/npm-cache/_cacache/content-v2', cache + '/_cacache/content-v2')
  let count = 0, total = 0
  for (;;) {
    const length = read(4).readUInt32BE()
    if (length === 0) break
    if (length > 1024 || ++count > maxFiles) stop(25)
    const name = read(length).toString('utf8')
    const parts = name.split('/')
    if (parts.length > 32 || parts.some(s => !s || s === '.' || s === '..' || /[:\\\0]/.test(s))) stop(25)
    const size = read(4).readUInt32BE()
    if (size > maxFile || (total += size) > maxTotal) stop(25)
    const file = path.join(work, name)
    fs.mkdirSync(path.dirname(file), { recursive: true })
    fs.writeFileSync(file, read(size), { flag: 'wx', mode: 0o600 })
  }
}

function verifyManifest() {
  const manifest = JSON.parse(fs.readFileSync('package.json', 'utf8'))
  if (typeof manifest?.scripts?.build !== 'string' || !manifest.scripts.build.trim()) stop(22)
  if (manifest.workspaces || manifest.overrides || fs.existsSync('npm-shrinkwrap.json')) stop(26)
  for (const field of ['dependencies', 'devDependencies', 'optionalDependencies', 'peerDependencies']) {
    for (const [name, spec] of Object.entries(manifest[field] ?? {})) {
      if (!/^(?:@[a-z0-9._-]+\/)?[a-z0-9][a-z0-9._-]*$/i.test(name) ||
          typeof spec !== 'string' || !/^[a-z0-9.*+~^<>=| -]{1,128}$/i.test(spec)) stop(26)
    }
  }
  if (fs.existsSync('package-lock.json')) {
    if (fs.statSync('package-lock.json').size > maxLock) stop(26)
    const lock = JSON.parse(fs.readFileSync('package-lock.json', 'utf8'))
    if (![2, 3].includes(lock.lockfileVersion) || !lock.packages) stop(26)
    for (const [name, pkg] of Object.entries(lock.packages)) {
      if (name.includes('..') || name.startsWith('/') || /[:\\]/.test(name) || pkg.link ||
          (pkg.resolved && !pkg.resolved.startsWith('https://registry.npmjs.org/'))) stop(26)
    }
  }
}

// Drain logs continuously. Only a short prefix reaches stderr, never the binary stdout stream.
async function npm(args, seconds, failure) {
  const child = spawn('/usr/local/bin/npm', args, { env, cwd: work, stdio: ['ignore', 'pipe', 'pipe'] })
  const deadline = setTimeout(() => stop(24), seconds * 1000)
  let remaining = 16384
  const drain = chunk => {
    if (!remaining) return
    const part = chunk.subarray(0, remaining)
    remaining -= part.length
    process.stderr.write(part)
  }
  child.stdout.on('data', drain)
  child.stderr.on('data', drain)
  const code = await new Promise(resolve => {
    child.on('error', () => stop(27))
    child.on('close', resolve)
  })
  clearTimeout(deadline)
  if (code !== 0) stop(code === 137 || code === null ? 27 : failure)
}

function exportDist() {
  let total = 0, count = 0, directories = 0
  function walk(dir, depth) {
    if (++directories > maxFiles || depth > 32 || !fs.lstatSync(dir).isDirectory()) stop(28)
    for (const name of fs.readdirSync(dir)) {
      const file = dir + '/' + name
      if (depth >= 32 || Buffer.byteLength(file) > 1024) stop(28)
      const stat = fs.lstatSync(file)
      if (stat.isDirectory()) {
        walk(file, depth + 1)
        continue
      }
      if (!stat.isFile() || stat.nlink !== 1 || ++count > maxFiles ||
          stat.size > maxFile || (total += stat.size) > maxTotal) stop(28)
      const fd = fs.openSync(file, fs.constants.O_RDONLY | fs.constants.O_NOFOLLOW | fs.constants.O_NONBLOCK)
      try {
        const current = fs.fstatSync(fd)
        if (current.dev !== stat.dev || current.ino !== stat.ino || current.nlink !== 1 || !current.isFile() || current.size !== stat.size) stop(28)
        const bytes = Buffer.alloc(stat.size)
        let offset = 0
        while (offset < bytes.length) {
          const n = fs.readSync(fd, bytes, offset, bytes.length - offset)
          if (!n) stop(28)
          offset += n
        }
        frame(Buffer.from(file))
        frame(bytes)
      } finally {
        fs.closeSync(fd)
      }
    }
  }
  if (!fs.existsSync('dist/index.html')) stop(23)
  walk('dist', 1)
  frame(Buffer.alloc(0))
}

try {
  verifyIsolation()
} catch {
  stop(29)
}
try {
  importSource()
  process.chdir(work)
} catch {
  stop(25)
}
try {
  verifyManifest()
} catch {
  stop(26)
}
await npm(['install', '--offline', '--ignore-scripts', '--lockfile-version=3'], 300, 20)
// Return the installer's lock before running any user scripts. Never read it back from the build.
try {
  const lock = fs.readFileSync('package-lock.json')
  if (lock.length > maxLock) stop(26)
  write(Buffer.from('CGV1'))
  frame(Buffer.from('package-lock.json'))
  frame(lock)
} catch {
  stop(27)
}
await npm(['--offline', '--ignore-scripts', 'run', 'build'], 180, 21)
try {
  exportDist()
} catch {
  stop(28)
}
