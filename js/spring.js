// An interruptible spring, after Apple's model (WWDC 2018 "Designing Fluid Interfaces", SwiftUI Spring):
// a spring is set by a perceptual duration and a bounce, stiffness = (2π/duration)², damping = 4π(1 − bounce)/duration.
// Asking for a new target while it moves keeps the current position and speed, so a gesture or a second
// tap redirects the motion instead of restarting it. scripts/springs.mjs makes the CSS curves in app.css from the same model.

const calm = () => matchMedia('(prefers-reduced-motion: reduce)').matches;

export class Spring {
  constructor(value, apply, options = {}) {
    this.apply = apply
    this.velocity = 0
    this.k = 0
    this.c = 0
    this.frame = 0
    this.last = 0
    this.done = null
    this.value = this.target = value
    this.tune(options)
  }

  tune({ duration = 0.5, bounce = 0 } = {}) {
    this.k = (2 * Math.PI / duration) ** 2
    this.c = (4 * Math.PI * (1 - bounce)) / duration
    return this
  }

  /** Moves to `target`, starting from wherever it is now. `velocity` (units per second) replaces the current speed, for a finger letting go. */
  to(target, velocity) {
    this.target = target
    if (velocity !== undefined) this.velocity = velocity
    this.done?.()
    if (calm()) { this.set(target); this.velocity = 0; return Promise.resolve() }
    return new Promise((resolve) => {
      this.done = resolve
      if (!this.frame) { this.last = performance.now(); this.frame = requestAnimationFrame(this.tick) }
    })
  }

  /** Jumps, as a finger dragging does. Speed is kept by the caller and passed to the next to(). */
  set(value) {
    this.stop()
    this.value = value
    this.apply(value)
  }

  stop() {
    cancelAnimationFrame(this.frame)
    this.frame = 0
  }

  tick = (now) => {
    // Small fixed steps keep the motion the same on 60 and 120 Hz screens.
    let dt = Math.min(0.064, (now - this.last) / 1000)
    this.last = now
    while (dt > 0) {
      const h = Math.min(dt, 1 / 240)
      const force = -this.k * (this.value - this.target) - this.c * this.velocity
      this.velocity += force * h
      this.value += this.velocity * h
      dt -= h
    }
    const range = Math.max(1, Math.abs(this.target))
    if (Math.abs(this.value - this.target) < range * 0.0005 && Math.abs(this.velocity) < range * 0.01) {
      this.value = this.target
      this.velocity = 0
      this.apply(this.value)
      this.frame = 0
      const done = this.done
      this.done = null
      done?.()
      return
    }
    this.apply(this.value)
    this.frame = requestAnimationFrame(this.tick)
  }
}
