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
      this.limit(this.ctx);
    }
    if (this.ctx.state === 'suspended') this.ctx.resume().catch(() => {});
    return this.ctx;
  },

  /** 전체 소리 크기 (모든 소리에 똑같이 적용) */
  VOLUME: 0.26,

  /** 소리가 겹쳐도 찢어지지 않게 마지막에 한 번 눌러 준다 */
  limit(ctx) {
    const c = ctx.createDynamicsCompressor();
    c.threshold.value = -8;
    c.knee.value = 6;
    c.ratio.value = 12;
    c.attack.value = 0.002;
    c.release.value = 0.12;
    const out = ctx.createGain();
    out.gain.value = this.VOLUME;
    this.master.connect(c).connect(out).connect(ctx.destination);
  },

  /** 가락이 있는 소리는 패 치는 소리에 묻히지 않게 키운다 */
  BOOST: { go: 3, stop: 3, special: 3, nagari: 3, win: 2.4, lose: 2.4, turn: 1.8, match: 1.8, coin: 2, jackpot: 2 },
  boost: 1,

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
    g.gain.exponentialRampToValueAtTime(vol * this.boost, t + attack);
    g.gain.exponentialRampToValueAtTime(0.0001, t + dur);
    o.connect(g).connect(this.master);
    o.start(t);
    o.stop(t + dur + 0.02);
  },

  /** to: 소리가 나는 동안 필터 높이를 옮긴다 (쓸어 담는 소리 등) */
  noise(dur, { vol = 0.3, at = 0, freq = 1800, q = 0.8, type = 'bandpass', to = null } = {}) {
    const a = this.ctx, t = a.currentTime + at;
    const len = Math.max(1, Math.floor(a.sampleRate * dur));
    const buf = a.createBuffer(1, len, a.sampleRate);
    const d = buf.getChannelData(0);
    for (let i = 0; i < len; i++) d[i] = (Math.random() * 2 - 1) * (1 - i / len) ** 3;
    const s = a.createBufferSource(), f = a.createBiquadFilter(), g = a.createGain();
    s.buffer = buf;
    f.type = type;
    f.frequency.setValueAtTime(freq, t);
    if (to) f.frequency.exponentialRampToValueAtTime(to, t + dur);
    f.Q.value = q;
    g.gain.value = vol;
    s.connect(f).connect(g).connect(this.master);
    s.start(t);
  },

  /** 화투패를 매트에 찰지게 내리치는 소리: 짧은 '짝' + 패 몸통 '탁' + 매트가 울리는 '퍽' */
  slap(at = 0, vol = 1) {
    this.noise(0.018, { vol: 1.1 * vol, at, freq: 3600, q: 0.5, type: 'highpass' });
    this.noise(0.06, { vol: 1.0 * vol, at: at + 0.002, freq: 1250, q: 0.9 });
    this.noise(0.1, { vol: 0.7 * vol, at: at + 0.003, freq: 320, q: 0.7, type: 'lowpass' });
    this.tone(190, 0.1, { type: 'sine', vol: 0.55 * vol, at: at + 0.002, to: 62, attack: 0.002 });
  },

  /* ── 소리 목록 ── */

  play(name) {
    if (!this.on) return;
    if (!this.ac()) return;
    this.boost = this.BOOST[name] || 1;
    try {
      switch (name) {
        case 'slap': this.slap(); break;
        case 'take': this.slap(); this.slap(0.1, 0.85); break;
        case 'flip': this.noise(0.05, { vol: 0.32, freq: 3200, q: 0.9 }); break;
        // ── 고스톱 특수 상황: 저마다 다른 소리 ──
        case 'ppeok':        // 뻑: 힘 빠지는 '뿌웅'
          this.slap(0, 1.1);
          this.tone(330, 0.5, { type: 'sawtooth', vol: 0.12, at: 0.09, to: 82 });
          this.tone(336, 0.5, { type: 'square', vol: 0.05, at: 0.09, to: 78 });
          break;
        case 'ppeokeat':     // 뻑 먹기: 세 번 쓸어 치고 올라가는 소리
          [0, 0.09, 0.18].forEach((t, i) => this.slap(t, 0.8 + i * 0.2));
          [440, 587, 880].forEach((f, i) => this.tone(f, 0.18, { type: 'triangle', vol: 0.14, at: 0.2 + i * 0.07 }));
          break;
        case 'jjok':         // 쪽: 입 맞추듯 '쪽'
          this.slap(0, 0.6);
          this.tone(700, 0.09, { vol: 0.28, at: 0.07, to: 2300 });
          this.noise(0.03, { vol: 0.4, at: 0.15, freq: 4200, q: 2 });
          break;
        case 'ttadak':       // 따닥: 짧게 두 번
          this.slap(0, 1.15);
          this.slap(0.085, 1.25);
          this.tone(1200, 0.08, { type: 'square', vol: 0.05, at: 0.1 });
          break;
        case 'sweep':        // 쓸: 바닥을 쓸어 담는 '스윽' + 마무리 '탁'
          this.noise(0.42, { vol: 0.75, freq: 500, to: 5200, q: 0.9 });
          this.slap(0.4, 1.1);
          this.tone(988, 0.2, { vol: 0.1, at: 0.44, to: 1480 });
          break;
        case 'bomb':         // 폭탄: 쿵
          this.slap(0, 1.2);
          this.tone(130, 0.8, { vol: 0.6, to: 28, attack: 0.004 });
          this.tone(420, 0.35, { type: 'triangle', vol: 0.25, to: 90, attack: 0.004 });   // 작은 휴대폰 스피커에서도 들리는 '쾅'
          this.noise(0.75, { vol: 1.1, freq: 900, to: 90, q: 0.4, type: 'lowpass' });
          this.noise(0.4, { vol: 0.8, freq: 650, to: 300, q: 0.6 });
          this.noise(0.2, { vol: 0.4, at: 0.02, freq: 2600, q: 0.5 });
          break;
        case 'shake':        // 흔들기: 차르르
          for (let i = 0; i < 7; i++) this.noise(0.04, { vol: 0.45, at: i * 0.065, freq: i % 2 ? 4200 : 2800, q: 1.4 });
          this.slap(0.5, 0.9);
          break;
        case 'steal':        // 피 뺏기: 휙
          this.noise(0.16, { vol: 0.55, freq: 2600, to: 700, q: 1.1 });
          this.slap(0.13, 0.6);
          break;
        case 'nagari':       // 나가리: 시무룩
          [392, 370, 349, 262].forEach((f, i) => this.tone(f, i === 3 ? 0.7 : 0.26, { type: 'triangle', vol: 0.15, at: i * 0.24 }));
          break;
        case 'chongtong':    // 총통 · 삼뻑: 북을 치고 팡파르
          [0, 0.14, 0.28].forEach(t => this.slap(t, 1.2));
          [523, 659, 784, 1047].forEach((f, i) => this.tone(f, 0.35, { type: 'triangle', vol: 0.16, at: 0.42 + i * 0.1 }));
          break;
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
