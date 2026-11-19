// Roda o Vitest a partir do caminho real da pasta, com a letra do disco certa.
//
// No Windows, quando a pasta é aberta como "c:\..." (minúsculo, como o VS Code às vezes faz), o Node carrega
// o Vitest duas vezes ("c:" e "C:") e todo teste falha com "Vitest failed to find the current suite".
// realpathSync.native devolve "C:\...", e o Vitest roda inteiro a partir dele.
//
// Uso: node scripts/testar.mjs [argumentos do vitest]   (é o que "npm test" chama)
import { spawnSync } from 'node:child_process'
import { realpathSync } from 'node:fs'
import { createRequire } from 'node:module'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const pasta = realpathSync.native(join(dirname(fileURLToPath(import.meta.url)), '..'))
const require = createRequire(join(pasta, 'package.json'))
const vitest = realpathSync.native(join(dirname(require.resolve('vitest/package.json')), 'vitest.mjs'))

const { status } = spawnSync(process.execPath, [vitest, ...process.argv.slice(2)], { cwd: pasta, stdio: 'inherit' })
process.exit(status ?? 1)
