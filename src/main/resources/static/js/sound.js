'use strict';
/* 효과음: 파일 없이 브라우저(Web Audio)에서 소리를 만들어 낸다. 켜고 끈 상태는 이 브라우저에 기억한다 */
const Sfx = {
  ctx: null,
  master: null,
  on: localStorage.getItem('hw.sound') !== 'off',

  /** 첫 클릭 뒤에야 소리를 낼 수 있는 브라우저가 많아서, 필요할 때 만든다 */
  ac() {
    if (!this.ctx) {
      const C = window.AudioContext || window.webkitAudioContext;
      if (!C) return null;
      this.ctx = new C();
      this.master = this.ctx.createGain();
      this.master.gain.value = 0.55;
      this.master.connect(this.ctx.destination);
    }
    if (this.ctx.state === 'suspended') this.ctx.resume().catch(() => {});
    return this.ctx;
  },

  toggle() {
    this.on = !this.on;
    localStorage.setItem('hw.sound', this.on ? 'on' : 'off');
    if (this.on) this.play('pop');
    document.querySelectorAll('[data-sound]').forEach(b => this.paint(b));
    return this.on;
  },

  /** 소리 켜기/끄기 버튼 모양 */
  paint(b) {
    b.textContent = this.on ? '🔊' : '🔇';
    b.title = this.on ? '효과음 끄기' : '효과음 켜기';
    b.setAttribute('aria-label', b.title);
    b.setAttribute('aria-pressed', String(this.on));
  },

  /** 소리 켜기/끄기 버튼을 만든다 */
  button(cls = 'btn-ghost small') {
    const b = document.createElement('button');
    b.type = 'button';
    b.className = cls + ' snd-btn';
    b.dataset.sound = '';
    this.paint(b);
    b.onclick = () => this.toggle();
    return b;
  },

  /* ── 소리 재료 ── */

  tone(freq, dur, { type = 'sine', vol = 0.18, at = 0, to = null, attack = 0.005 } = {}) {
    const a = this.ctx, t = a.currentTime + at;
    const o = a.createOscillator(), g = a.createGain();
    o.type = type;
    o.frequency.setValueAtTime(freq, t);
    if (to) o.frequency.exponentialRampToValueAtTime(to, t + dur);
    g.gain.setValueAtTime(0.0001, t);
    g.gain.exponentialRampToValueAtTime(vol, t + attack);
    g.gain.exponentialRampToValueAtTime(0.0001, t + dur);
    o.connect(g).connect(this.master);
    o.start(t);
    o.stop(t + dur + 0.02);
  },

  noise(dur, { vol = 0.3, at = 0, freq = 1800, q = 0.8, type = 'bandpass' } = {}) {
    const a = this.ctx, t = a.currentTime + at;
    const len = Math.max(1, Math.floor(a.sampleRate * dur));
    const buf = a.createBuffer(1, len, a.sampleRate);
    const d = buf.getChannelData(0);
    for (let i = 0; i < len; i++) d[i] = (Math.random() * 2 - 1) * (1 - i / len) ** 3;
    const s = a.createBufferSource(), f = a.createBiquadFilter(), g = a.createGain();
    s.buffer = buf;
    f.type = type;
    f.frequency.value = freq;
    f.Q.value = q;
    g.gain.value = vol;
    s.connect(f).connect(g).connect(this.master);
    s.start(t);
  },

  /** 화투패를 바닥에 탁 내려놓는 소리 */
  slap(at = 0, vol = 1) {
    this.noise(0.07, { vol: 0.55 * vol, at, freq: 2200, q: 0.7 });
    this.tone(150, 0.08, { type: 'triangle', vol: 0.28 * vol, at, to: 70 });
  },

  /* ── 소리 목록 ── */

  play(name) {
    if (!this.on) return;
    if (!this.ac()) return;
    try {
      switch (name) {
        case 'slap': this.slap(); break;
        case 'take': this.slap(); this.slap(0.09, 0.8); break;
        case 'flip': this.noise(0.05, { vol: 0.32, freq: 3200, q: 0.9 }); break;
        case 'turn':
          this.tone(880, 0.16, { vol: 0.12 });
          this.tone(1320, 0.22, { vol: 0.1, at: 0.11 });
          break;
        case 'warn': this.tone(660, 0.09, { type: 'square', vol: 0.05 }); break;
        case 'chip':
          this.tone(2400, 0.04, { type: 'triangle', vol: 0.12 });
          this.tone(3100, 0.05, { type: 'triangle', vol: 0.1, at: 0.05 });
          this.noise(0.04, { vol: 0.15, freq: 5000, at: 0.02 });
          break;
        case 'die': this.tone(300, 0.18, { type: 'triangle', vol: 0.1, to: 180 }); break;
        case 'go':
          [523, 659, 784].forEach((f, i) => this.tone(f, 0.16, { type: 'triangle', vol: 0.16, at: i * 0.08 }));
          break;
        case 'stop': this.tone(784, 0.12, { type: 'triangle', vol: 0.15 }); this.tone(523, 0.25, { type: 'triangle', vol: 0.15, at: 0.1 }); break;
        case 'fx':
          this.slap(0, 1.1);
          this.tone(440, 0.2, { type: 'sawtooth', vol: 0.06, to: 660 });
          break;
        case 'special':
          [784, 988, 1175, 1568].forEach((f, i) => this.tone(f, 0.3, { vol: 0.1, at: i * 0.07 }));
          break;
        case 'win':
          [523, 659, 784, 1047].forEach((f, i) => this.tone(f, 0.28, { type: 'triangle', vol: 0.16, at: i * 0.1 }));
          this.tone(1047, 0.6, { vol: 0.08, at: 0.42 });
          break;
        case 'lose':
          [440, 392, 330].forEach((f, i) => this.tone(f, 0.3, { type: 'triangle', vol: 0.13, at: i * 0.14 }));
          break;
        case 'match':
          this.tone(659, 0.14, { vol: 0.13 });
          this.tone(988, 0.3, { vol: 0.12, at: 0.12 });
          break;
        case 'coin':
          this.tone(988, 0.08, { type: 'square', vol: 0.06 });
          this.tone(1319, 0.35, { type: 'square', vol: 0.06, at: 0.08 });
          break;
        case 'pop': this.tone(600, 0.08, { vol: 0.14, to: 900 }); break;
        case 'tick': this.tone(1500, 0.05, { type: 'triangle', vol: 0.08 }); break;
        case 'stamp':
          this.tone(110, 0.22, { type: 'sine', vol: 0.4, to: 45 });
          this.noise(0.12, { vol: 0.5, freq: 900, q: 0.6 });
          break;
        case 'count': this.tone(2200, 0.03, { type: 'square', vol: 0.025 }); break;
        case 'jackpot':
          [523, 659, 784, 1047, 784, 1047, 1319].forEach((f, i) => this.tone(f, 0.22, { type: 'square', vol: 0.06, at: i * 0.09 }));
          [1047, 1319, 1568].forEach(f => this.tone(f, 0.9, { type: 'triangle', vol: 0.07, at: 0.66 }));
          break;
        default: break;
      }
    } catch (e) { /* 소리는 실패해도 게임에 지장이 없다 */ }
  },
};
