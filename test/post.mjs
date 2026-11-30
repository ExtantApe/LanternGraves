// The post under the lantern and the sparkles around it (0.4): where they stand, that nothing moves or rides them,
// that tight, flooded, lava-side and mid-air graves keep working, that a grave made by 0.3.1 gains a post, and that
// the sparkles reach only players close enough to see the lantern, and stop when switched off.
// LG_TEST_OLD_JAR: a LanternGraves 0.3.1 jar for the upgrade check. Without it, that check is skipped and says so.
import { existsSync, readFileSync, readdirSync, rmSync, copyFileSync, writeFileSync } from 'node:fs'
import path from 'node:path'
import { Server, newServer, bot, sleep, check, summary, holdings, graveFiles, holdingsTally, graveTally, sameTally, rightClickGrave, respawned, loaded, markers, JAR } from './harness.mjs'
import { kit, calm } from './basic.mjs'

const POST = 'tag=lanterngraves_post'
const LANTERN = 'tag=lanterngraves_lantern'

const near = (g, r = 0.05) => `x=${g.pos[0]},y=${g.pos[1]},z=${g.pos[2]},distance=..${r}`

/** The lantern's height above the grave spot, read from its display transformation. */
async function lift(s, g) {
  const t = await s.data(`@e[${LANTERN},${near(g, 2.5)},limit=1]`, 'transformation.translation')
  return Array.isArray(t) ? Number(String(t[1]).replace(/f$/, '')) : NaN
}

async function postsAt(s, g, r = 0.05) { return s.count(`@e[type=block_display,${POST},${near(g, r)}]`) }

async function waitFor(fn, ms = 4000) {
  const end = Date.now() + ms
  let v
  while (Date.now() < end) { v = await fn(); if (v) return v; await sleep(300) }
  return v
}

async function graveAt(s, b, name, x, y, z, setup = []) {
  const before = new Set(graveFiles(s).map(g => g.file))
  await s.run(...setup, `execute in minecraft:overworld run tp ${name} ${x + 0.5} ${y} ${z + 0.5}`)
  await sleep(900); loaded(b)
  await kit(s, name)
  const k = holdingsTally(await holdings(s, name))
  await s.ask(`kill ${name}`, 1500)
  await respawned(b)
  const g = await waitFor(async () => graveFiles(s).find(g => g.owner === name && !g.pending && !before.has(g.file)), 6000)
  return { g, k }
}

async function collect(s, b, name, g, k, from = [-1.5, 0, 0]) {
  await s.run(`execute in minecraft:overworld run tp ${name} ${g.pos[0] + from[0]} ${g.pos[1] + from[1]} ${g.pos[2] + from[2]}`)
  await sleep(1000); loaded(b); await sleep(3500) // the respawn: wait out the settle time
  await rightClickGrave(b)
  await sleep(600)
  return sameTally(k, holdingsTally(await holdings(s, name))).ok && !graveFiles(s).some(x => x.file === g.file)
}

/** Glow particles a bot receives in a window. */
async function sparkles(b, ms = 3500) {
  const glow = b.registry.particlesByName?.glow?.id
  let n = 0
  const on = p => {
    const id = p.particleId ?? p.particle?.type ?? p.particle?.particleId
    if (id === glow || id === 'glow' || id === 'minecraft:glow') n++
  }
  b._client.on('world_particles', on)
  await sleep(ms)
  b._client.off('world_particles', on)
  return n
}

function setConfig(s, key, value) {
  const f = path.join(s.dir, 'plugins/LanternGraves/config.yml')
  const text = readFileSync(f, 'utf8')
  const re = new RegExp(`^(  ${key}:) .*$`, 'm')
  // A config.yml written by 0.3.1 has no post or sparkle keys (they default to true): add them under marker:.
  writeFileSync(f, re.test(text) ? text.replace(re, `$1 ${value}`) : text.replace(/^marker:\n/m, `marker:\n  ${key}: ${value}\n`))
}

export async function run(s, { upgraded } = {}) {
  let a = await bot('Alder')
  const b = await bot('Birch')
  await calm(s)
  await s.run('gamemode survival Alder', 'gamemode survival Birch', 'fill 0 -61 0 120 -61 40 stone', 'fill 0 -60 0 120 -55 40 air')

  if (upgraded) {
    console.log('\n# A grave made by 0.3.1')
    const g = graveFiles(s).find(x => x.file === upgraded.g.file)
    check('upgrade: the 0.3.1 grave file loads unchanged', g && g.text === upgraded.g.text)
    check('upgrade: the old grave gains a post under its lantern', await waitFor(() => postsAt(s, upgraded.g), 5000) === 1)
    check('upgrade: its lantern is raised onto the post', Math.abs((await lift(s, upgraded.g)) - 0.7) < 0.01, String(await lift(s, upgraded.g)))
    check('upgrade: the owner collects it in full', await collect(s, a, 'Alder', upgraded.g, upgraded.k))
  } else {
    console.log('  no LG_TEST_OLD_JAR: the 0.3.1 upgrade check was skipped')
  }

  // ------------------------------------------------------------ the look
  console.log('\n# The post')
  const { g, k } = await graveAt(s, a, 'Alder', 10, -60, 10)
  check('a grave in the open gets one post', await waitFor(() => postsAt(s, g)) === 1)
  const block = (await s.ask(`data get entity @e[${POST},${near(g)},limit=1]`, 600)).join(' ')
  check('the post is a dark oak fence post', String(block).includes('dark_oak_fence'), String(block))
  check('the post stands exactly under the lantern', (await s.count(`@e[${LANTERN},${near(g)}]`)) === 1)
  check('the lantern sits on top of the post', Math.abs((await lift(s, g)) - 0.7) < 0.01, String(await lift(s, g)))
  const height = await s.data(`@e[${POST},${near(g)},limit=1]`, 'transformation.scale')
  check('the post reaches the lantern', Array.isArray(height) && Number(String(height[1]).replace(/f$/, '')) >= 0.7, JSON.stringify(height))
  const label = await s.count(`@e[type=text_display,x=${g.pos[0]},y=${g.pos[1] + 1.7},z=${g.pos[2]},distance=..0.05]`)
  check('the label floats above the raised lantern', label >= 1, label + ' labels at +1.7')
  await s.run(`execute in minecraft:overworld run tp Birch ${g.pos[0] + 3} ${g.pos[1]} ${g.pos[2]}`)
  await sleep(1200); loaded(b)
  const seen = markers(b, 'block_display').filter(e => e.position.distanceTo(b.entity.position) < 4).length
  check('a stranger sees the lantern and its post, not the owner\'s glowing copy', seen === 2, seen + ' displays')

  // ------------------------------------------------------------ sparkles
  console.log('\n# Sparkles')
  await s.run(`execute in minecraft:overworld run tp Alder ${g.pos[0] + 60} ${g.pos[1]} ${g.pos[2]}`)
  await sleep(1200); loaded(a)
  const [nearSeen, farSeen] = await Promise.all([sparkles(b), sparkles(a)])
  check('a player near the grave sees a few sparkles', nearSeen >= 1 && nearSeen <= 8, nearSeen + ' in 3.5 s')
  check('a player 60 blocks away gets none', farSeen === 0, farSeen + ' in 3.5 s')
  setConfig(s, 'sparkle', 'false')
  await s.ask('lanterngraves reload', 1500)
  check('marker.sparkle: false stops them', (await sparkles(b)) === 0)
  check('with sparkles off the post stays', await waitFor(() => postsAt(s, g)) === 1)
  setConfig(s, 'sparkle', 'true')
  setConfig(s, 'post', 'false')
  await s.ask('lanterngraves reload', 1500)
  await sleep(1500)
  check('marker.post: false takes the post away', (await postsAt(s, g, 2.5)) === 0)
  check('marker.post: false puts the lantern back low, as in 0.3', Math.abs((await lift(s, g)) - 0.15) < 0.01, String(await lift(s, g)))
  check('marker.post: false keeps the sparkles', (await sparkles(b)) >= 1)
  setConfig(s, 'post', 'true')
  await s.ask('lanterngraves reload', 1500)
  check('marker.post: true brings it back', await waitFor(() => postsAt(s, g)) === 1)

  // ------------------------------------------------------------ nothing moves or rides it
  console.log('\n# Nothing rides or moves it')
  await s.run(`summon pig ${g.pos[0] + 1} ${g.pos[1]} ${g.pos[2]} {Tags:["lgpig"],NoAI:1b}`)
  await s.run(`ride @e[tag=lgpig,limit=1] mount @e[${POST},${near(g)},limit=1]`, `ride @e[tag=lgpig,limit=1] mount @e[type=interaction,${near(g)},limit=1]`)
  await sleep(500)
  const riding = await s.ask('execute as @e[tag=lgpig] on vehicle run say riding', 500)
  check('a mob can\'t ride the post or the lantern\'s click box', !riding.some(l => /riding/.test(l)) && (await s.count('@e[tag=lgpig]')) === 1)
  await s.run('kill @e[tag=lgpig]')
  await s.run(`tp @e[${POST},${near(g)}] ${g.pos[0] + 4} ${g.pos[1] + 2} ${g.pos[2]}`)
  check('a post moved by a command goes back under the lantern', await waitFor(() => postsAt(s, g)) === 1)
  await s.run(`kill @e[${POST}]`)
  check('a killed post comes back', await waitFor(() => postsAt(s, g)) === 1)
  for (const [name, cmds] of [
    // A piston at the grave's own level, pushing into the post's block. (A piston head in the blocks above
    // counts as a ceiling, and lowers the lantern, like any other block there.)
    ['a piston pushing into it', [`setblock ${Math.floor(g.pos[0]) - 1} -60 ${Math.floor(g.pos[2])} piston[facing=east]`, `setblock ${Math.floor(g.pos[0]) - 2} -60 ${Math.floor(g.pos[2])} redstone_block`]],
    ['a wind charge', [`summon wind_charge ${g.pos[0]} ${g.pos[1] + 0.8} ${g.pos[2]} {Motion:[0.0,-1.0,0.0]}`]],
    ['flowing water', [`setblock ${Math.floor(g.pos[0]) - 1} -60 ${Math.floor(g.pos[2])} water`]],
  ]) {
    await s.run(...cmds)
    await sleep(2200)
    check(`${name}: the post is still under the lantern`, (await postsAt(s, g)) === 1 && (await s.count(`@e[${LANTERN},${near(g)}]`)) === 1)
    await s.run(`fill ${Math.floor(g.pos[0]) - 3} -60 ${Math.floor(g.pos[2]) - 3} ${Math.floor(g.pos[0]) + 3} -57 ${Math.floor(g.pos[2]) + 3} air`)
    await sleep(1200)
  }
  await s.run(`fill ${Math.floor(g.pos[0]) - 3} -60 ${Math.floor(g.pos[2]) - 3} ${Math.floor(g.pos[0]) + 3} -57 ${Math.floor(g.pos[2]) + 3} air`)

  // ------------------------------------------------------------ tight spots
  console.log('\n# Tight, flooded, lava-side and mid-air')
  const [gx, gz] = [Math.floor(g.pos[0]), Math.floor(g.pos[2])]
  await s.run(`setblock ${gx} -59 ${gz} stone`)
  check('a ceiling built right over it: the post goes and the lantern sits low', await waitFor(async () => (await postsAt(s, g, 2.5)) === 0 && Math.abs((await lift(s, g)) - 0.15) < 0.01))
  await s.run(`setblock ${gx} -59 ${gz} air`)
  check('the ceiling taken away: the post comes back', await waitFor(() => postsAt(s, g)) === 1)
  check('the first grave is still collected in full', await collect(s, a, 'Alder', g, k))

  // A crawl space: one block high.
  const crawl = await graveAt(s, b, 'Birch', 30, -60, 10, ['effect give Birch resistance 30 4 true', 'fill 28 -59 8 32 -59 12 stone'])
  check('crawl space: a grave is made, with everything', crawl.g && sameTally(crawl.k, graveTally([crawl.g])).ok)
  check('crawl space: no post, and the lantern sits low', crawl.g && await waitFor(async () => (await postsAt(s, crawl.g, 2.5)) === 0 && Math.abs((await lift(s, crawl.g)) - 0.15) < 0.01))
  if (crawl.g) check('crawl space: collected in full, from outside it', await collect(s, b, 'Birch', crawl.g, crawl.k, [-3, 0, 0]))
  await s.run('fill 28 -59 8 32 -59 12 air')

  // Flooded: under water from the floor up.
  const wet = await graveAt(s, b, 'Birch', 50, -60, 10, ['effect give Birch water_breathing 120 0 true', 'fill 48 -60 8 52 -57 12 water'])
  check('flooded: the grave has everything', wet.g && sameTally(wet.k, graveTally([wet.g])).ok)
  check('flooded: the post stands in the water under the lantern', wet.g && await waitFor(() => postsAt(s, wet.g)) === 1)
  await sleep(2500)
  check('flooded: the water doesn\'t move it', wet.g && (await postsAt(s, wet.g)) === 1)
  await s.run('fill 48 -60 8 52 -57 12 air')
  if (wet.g) check('flooded: collected in full', await collect(s, b, 'Birch', wet.g, wet.k))

  // Beside lava, then lava poured over it.
  const hot = await graveAt(s, b, 'Birch', 70, -60, 10, ['setblock 71 -60 10 lava', 'fill 72 -60 9 72 -60 11 stone'])
  check('beside lava: the post is up', hot.g && await waitFor(() => postsAt(s, hot.g)) === 1)
  if (hot.g) await s.run(`setblock ${Math.floor(hot.g.pos[0])} -60 ${Math.floor(hot.g.pos[2])} lava`)
  await sleep(2500)
  check('lava over it: the post and lantern stay, nothing burns', hot.g && (await postsAt(s, hot.g)) === 1 && (await s.count(`@e[${LANTERN},${near(hot.g)}]`)) === 1)
  await s.run('fill 66 -60 6 74 -57 14 air replace lava')
  if (hot.g) { await s.run('effect give Birch fire_resistance 60 0 true'); check('beside lava: collected in full', await collect(s, b, 'Birch', hot.g, hot.k)) }

  // Mid-air: the floor taken away under it.
  const air = await graveAt(s, b, 'Birch', 90, -60, 10)
  if (air.g) await s.run(`fill ${Math.floor(air.g.pos[0]) - 1} -64 ${Math.floor(air.g.pos[2]) - 1} ${Math.floor(air.g.pos[0]) + 1} -61 ${Math.floor(air.g.pos[2]) + 1} air`)
  await sleep(2500)
  check('mid-air: the post hangs where it was, nothing falls', air.g && (await postsAt(s, air.g)) === 1)
  check('mid-air: the grave is untouched', air.g && sameTally(air.k, graveTally([graveFiles(s).find(x => x.file === air.g.file)])).ok)
  if (air.g) {
    await s.run(`fill ${Math.floor(air.g.pos[0]) - 1} -61 ${Math.floor(air.g.pos[2]) - 3} ${Math.floor(air.g.pos[0]) + 1} -61 ${Math.floor(air.g.pos[2]) + 1} stone`)
    check('mid-air: collected in full', await collect(s, b, 'Birch', air.g, air.k, [0, 0, -1.5]))
  }

  check('every grave was collected, none left', graveFiles(s).length === 0)
  await sleep(1500)
  check('no post or lantern is left behind', (await s.count(`@e[${POST}]`)) === 0 && (await s.count('@e[type=block_display]')) === 0)
  a.quit(); b.quit()
  await sleep(500)
}

/** Makes one grave with LanternGraves 0.3.1, then swaps in this build and restarts. */
async function upgrade(s, old) {
  const plugins = path.join(s.dir, 'plugins')
  const ours = readdirSync(plugins).find(f => /^LanternGraves-[\d.]+\.jar$/.test(f))
  rmSync(path.join(plugins, ours))
  copyFileSync(old, path.join(plugins, 'LanternGraves-0.3.1.jar'))
  await s.start()
  const a = await bot('Alder')
  await calm(s)
  await s.run('gamemode survival Alder', 'fill 0 -61 0 120 -61 40 stone')
  const made = await graveAt(s, a, 'Alder', 110, -60, 30)
  check('upgrade: 0.3.1 made a grave with no post', made.g && (await s.count(`@e[${POST}]`)) === 0)
  a.quit(); await sleep(500)
  await s.stop()
  rmSync(path.join(plugins, 'LanternGraves-0.3.1.jar'))
  copyFileSync(JAR, path.join(plugins, path.basename(JAR)))
  return made
}

if (import.meta.url === `file://${process.argv[1]}`) {
  const s = new Server(newServer('post'))
  const old = process.env.LG_TEST_OLD_JAR
  try {
    const upgraded = old && existsSync(old) ? await upgrade(s, old) : undefined
    await s.start()
    await run(s, { upgraded })
  } finally {
    if (s.proc && s.proc.exitCode === null) { check('no LanternGraves errors in the log', s.errors().length === 0, s.errors()[0]?.slice(0, 300)); await s.stop() }
    s.discard()
  }
  summary()
  process.exit(process.exitCode ?? 0) // the bots' sockets can keep node alive after the server is gone
}
