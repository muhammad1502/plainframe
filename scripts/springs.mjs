// Prints CSS easing curves for Apple's springs (SwiftUI Spring.smooth, .snappy, .bouncy).
// Apple defines a spring by a perceptual duration d and a bounce b: stiffness = (2π/d)², damping = 4π(1−b)/d, mass 1.
// Check against Apple's own example, Spring(duration: 0.5, bounce: 0.3) → stiffness 157.9, damping 17.6.
// node scripts/springs.mjs   (the output is pasted into app.css)

const springs = { smooth: 0, snappy: 0.15, bouncy: 0.3 }
const position = (t, d, b) => {
  const w = (2 * Math.PI) / d, z = 1 - b
  if (z >= 1) return 1 - (1 + w * t) * Math.exp(-w * t)
  const wd = w * Math.sqrt(1 - z * z)
  return 1 - Math.exp(-z * w * t) * (Math.cos(wd * t) + ((z * w) / wd) * Math.sin(wd * t))
}
/** When the spring is within 0.1% of where it is going and stays there. */
function settle(d, b) {
  let last = 0
  for (let t = 0; t < 10 * d; t += 0.001) if (Math.abs(position(t, d, b) - 1) > 0.001) last = t
  return last
}
const k = (2 * Math.PI / 0.5) ** 2, c = (4 * Math.PI * (1 - 0.3)) / 0.5
console.log(`/* check: stiffness ${k.toFixed(1)}, damping ${c.toFixed(1)} */`)
for (const [name, b] of Object.entries(springs)) {
  const end = settle(1, b)
  const points = []
  for (let i = 0; i <= 60; i++) {
    const x = i / 60
    points.push(`${position(x * end, 1, b).toFixed(3).replace(/\.?0+$/, '') || '0'} ${(x * 100).toFixed(1).replace(/\.0$/, '')}%`)
  }
  console.log(`  --${name}: linear(${points.join(', ')});`)
  for (const d of [0.3, 0.5]) console.log(`  /* ${name} at ${d} s settles in ${(settle(d, b)).toFixed(2)} s */`)
}
