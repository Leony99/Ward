// Runs Vitest from the folder's real path, with the right drive letter.
//
// On Windows, when the folder is opened as "c:\..." (lowercase, as VS Code sometimes does), Node loads Vitest twice
// ("c:" and "C:") and every test fails with "Vitest failed to find the current suite".
// realpathSync.native returns "C:\...", and Vitest runs entirely from it.
//
// Usage: node scripts/test.mjs [vitest arguments]   (it is what "npm test" calls)
import { spawnSync } from 'node:child_process'
import { realpathSync } from 'node:fs'
import { createRequire } from 'node:module'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const folder = realpathSync.native(join(dirname(fileURLToPath(import.meta.url)), '..'))
const require = createRequire(join(folder, 'package.json'))
const vitest = realpathSync.native(join(dirname(require.resolve('vitest/package.json')), 'vitest.mjs'))

const { status } = spawnSync(process.execPath, [vitest, ...process.argv.slice(2)], { cwd: folder, stdio: 'inherit' })
process.exit(status ?? 1)
