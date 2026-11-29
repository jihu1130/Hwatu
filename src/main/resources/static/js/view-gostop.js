'use strict';
/* 고스톱/맞고 화면. 서버가 보낸 상태(state)를 그리고, 서버가 묻는 것(prompt)에 답한다. */
const handKey = c => c.bomb ? 1000 : c.m * 10 + { G: 0, Y: 1, T: 2, P: 3 }[c.t];

class GoStopView {
  constructor(root, info, app) {
    this.root = root;
    this.info = info;
    this.app = app;
    this.s = null;
    this.prompt = null;
    this.title = info.game === 'matgo' ? '맞고' : '고스톱';
    this.build();
  }

  build() {
    this.root.innerHTML = `
    <div class="gs">
      <div class="topbar">
        <button class="btn-ghost" data-act="exit">← 나가기</button>
        <div class="tb-title">${this.title}<small>${this.info.spectator ? '👀 관전 중 · ' : ''}점당 ${fmt(this.info.stake)}냥 · ${this.info.code ? `친구 방 ${esc(this.info.code)}` : '온라인'}</small></div>
        <div class="tb-right"><div class="tb-mult"></div><span class="tb-tools"></span></div>
      </div>
      <div class="opps"></div>
      <div class="mid">
        <div class="deckbox"><div class="deck"></div><span class="deckn"></span></div>
        <div class="floor"></div>
      </div>
      <div class="msg" aria-live="polite"></div>
      <div class="timer" hidden><i></i></div>
      <div class="mine"></div>
      <div class="hand"></div>
    </div>`;
    this.$ = s => this.root.querySelector(s);
    this.$('[data-act=exit]').onclick = () => this.app.leaveRoom(true);
    const hand = this.$('.hand');
    hand.addEventListener('click', e => {
      const cd = e.target.closest('.card');
      if (cd && this.prompt && this.prompt.kind === 'play') this.playCard(+cd.dataset.id);
    });
    hand.addEventListener('keydown', e => {
      const cd = e.target.closest('.card');
      if (cd && (e.key === 'Enter' || e.key === ' ')) { e.preventDefault(); cd.click(); }
    });
    hand.addEventListener('mouseover', e => {
      const cd = e.target.closest('.card');
      this.root.querySelectorAll('.fg.hover').forEach(g => g.classList.remove('hover'));
      if (cd && cd.dataset.m) this.root.querySelectorAll(`.fg[data-m="${cd.dataset.m}"]`).forEach(g => g.classList.add('hover'));
    });
    hand.addEventListener('mouseleave', () => this.root.querySelectorAll('.fg.hover').forEach(g => g.classList.remove('hover')));
    Chat.attach(this);
  }

  get me() { return this.s.seats[this.s.mySeat]; }

  /* ---------- 서버 메시지 ---------- */
  onState(s) {
    const prev = this.s;
    this.s = s;
    this.render();
    if (prev) this.sound(prev, s);
  }

  /** 상태가 바뀐 모양을 보고 효과음: 패를 먹으면 두 번 탁, 바닥만 바뀌면 한 번 탁 */
  sound(a, b) {
    const caught = x => x.seats.reduce((n, p) => n + p.captured.length, 0);
    // 새 판이 시작되면 먹은 패가 모두 비므로, 전체가 줄지 않았을 때만 '피를 뺏겼다'고 본다
    const stolen = caught(b) >= caught(a) && b.seats.some((p, i) => a.seats[i] && p.captured.length < a.seats[i].captured.length);
    if (stolen) Sfx.play('steal');
    if (caught(b) > caught(a)) Sfx.play('take');
    else if (a.floor.join() !== b.floor.join()) Sfx.play('slap');
  }

  /** 연출 글자마다 다른 소리 */
  fxSound(text, cards) {
    if (cards) return 'special';
    if (/^\d+고!$/.test(text)) return 'go';
    if (text === '삼뻑!' || text === '총통!') return 'chongtong';
    if (text === '뻑 먹기!' || text === '자뻑!') return 'ppeokeat';
    if (/뻑!$/.test(text)) return 'ppeok';
    return { '쪽!': 'jjok', '따닥!': 'ttadak', '쓸!': 'sweep', '폭탄!': 'bomb', '흔들기!': 'shake', '스톱!': 'stop', '나가리': 'nagari' }[text] || 'fx';
  }

  onFx(m) {
    const go = /고!$/.test(m.text);
    Sfx.play(this.fxSound(m.text, m.cards));
    UI.fx(m.text, go ? 'go' : '', m.cards);
  }

  onPrompt(p) {
    this.prompt = p;
    this.startTimer(p.ms);
    Sfx.play('turn');
    if (p.kind === 'play') this.render();
    else if (p.kind === 'choose') this.askChoose(p);
    else if (p.kind === 'go') this.askGo(p);
    else if (p.kind === 'gukjin') this.askGukjin(p);
  }

  /** 국진(9월 열끗)을 열끗으로 쓸지 쌍피로 쓸지 */
  async askGukjin(p) {
    const wrap = document.createElement('div');
    wrap.className = 'guk';
    const card = HW.el(HW.byId(p.card));
    const opt = (pi, o) => `<button type="button" class="guk-opt" data-pi="${pi}">
        <b>${pi ? '쌍피로' : '열끗으로'}</b>
        <span>점수 <em>${o.total}점</em></span>
        <small>열끗 ${o.yc}장 · 피 ${o.pi}장</small></button>`;
    wrap.innerHTML = `<div class="guk-card"></div>
      <p>9월 국진을 어떻게 쓸까요? 한 번 정하면 이번 판 끝까지 그대로입니다.</p>
      <div class="guk-opts">${opt(false, p.asY)}${opt(true, p.asP)}</div>
      <p class="note">시간 안에 고르지 않으면 지금 점수가 더 높은 쪽으로 정합니다.</p>`;
    wrap.querySelector('.guk-card').append(card);
    const v = await UI.modal({
      title: '국진 선택', body: wrap,
      onMount: (box, close) => wrap.querySelectorAll('.guk-opt').forEach(b => { b.onclick = () => close(b.dataset.pi === 'true'); }),
    });
    if (v !== undefined && v !== null && this.prompt === p) this.answer({ pi: v });
  }

  onPromptEnd(m) {
    if (!this.prompt || this.prompt.pid !== m.pid) return;
    this.prompt = null;
    this.stopTimer();
    UI.closeAll();
    this.render();
  }

  answer(data) {
    if (!this.prompt) return;
    Net.send(Object.assign({ t: 'act', pid: this.prompt.pid }, data));
    this.prompt = null;
    this.stopTimer();
    this.render();
  }

  startTimer(ms) {
    this.stopTimer();
    const t = this.$('.timer');
    const bar = t.querySelector('i');
    t.hidden = false;
    const end = Date.now() + ms;
    const total = Math.max(ms, 1);
    let lastSec = null;
    const tick = () => {
      const left = Math.max(0, end - Date.now());
      bar.style.width = (left / total * 100) + '%';
      t.classList.toggle('low', left < 5000);
      const sec = Math.ceil(left / 1000);
      t.dataset.sec = sec;
      // 마지막 5초는 초마다 작게 알린다
      if (sec !== lastSec && sec > 0 && sec <= 5 && lastSec !== null) Sfx.play('warn');
      lastSec = sec;
    };
    tick();
    this.timerIv = setInterval(tick, 200);
  }
  stopTimer() { clearInterval(this.timerIv); const t = this.$('.timer'); if (t) t.hidden = true; }

  /* ---------- 입력 ---------- */
  async playCard(id) {
    const s = this.s;
    if (!s.myHand.includes(id)) return;
    const c = HW.byId(id);
    const p = this.prompt;
    if (c.bomb) return this.answer({ card: id });
    const inHand = s.myHand.map(HW.byId).filter(x => !x.bomb && x.m === c.m).length;
    const onFloor = s.floor.map(HW.byId).filter(x => x.m === c.m).length;
    if (inHand === 3 && onFloor === 1) {
      const v = await UI.modal({
        title: '폭탄!',
        body: `${c.m}월 패 3장으로 폭탄을 터뜨릴까요?<br>바닥 패까지 4장을 모두 먹고, 상대 피 1장을 뺏고, 점수가 2배가 됩니다.`,
        buttons: [{ label: '취소', value: 'cancel' }, { label: '한 장만 내기', value: 'one' }, { label: '폭탄', value: 'bomb', primary: true }],
      });
      if (!v || v === 'cancel' || this.prompt !== p) return;
      return this.answer({ card: id, bomb: v === 'bomb' });
    }
    if (inHand === 3 && onFloor === 0 && !(this.shook || new Set()).has(c.m)) {
      const v = await UI.modal({
        title: '흔들기',
        body: `${c.m}월 패가 3장 있습니다. 흔들면 이번 판에서 이겼을 때 점수가 2배가 됩니다.`,
        buttons: [{ label: '취소', value: 'cancel' }, { label: '그냥 내기', value: 'no' }, { label: '흔들기', value: 'yes', primary: true }],
      });
      if (!v || v === 'cancel' || this.prompt !== p) return;
      (this.shook = this.shook || new Set()).add(c.m);
      return this.answer({ card: id, shake: v === 'yes' });
    }
    this.answer({ card: id });
  }

  async askChoose(p) {
    const wrap = document.createElement('div');
    wrap.className = 'pick2';
    p.options.forEach(id => { const e = HW.el(HW.byId(id)); e.tabIndex = 0; wrap.append(e); });
    const id = await UI.modal({
      title: '가져올 패를 고르세요',
      body: wrap,
      onMount: (box, close) => wrap.querySelectorAll('.card').forEach((e, i) => {
        e.onclick = () => close(p.options[i]);
        e.onkeydown = ev => { if (ev.key === 'Enter' || ev.key === ' ') close(p.options[i]); };
      }),
    });
    if (id !== undefined && this.prompt === p) this.answer({ card: id });
  }

  async askGo(p) {
    const lines = p.lines.map(([k, v]) => `<tr><td>${esc(k)}</td><td>${v}점</td></tr>`).join('');
    const next = p.goCount + 1;
    const o = p.odds;
    const odds = o ? `<div class="odds">
        <div class="odds-bar" aria-hidden="true"><i class="ow" style="width:${o.win}%"></i><i class="on" style="width:${o.nagari}%"></i><i class="ol" style="width:${o.lose}%"></i></div>
        <p class="odds-t">고 하면 <b class="ow">이길 확률 ${o.win}%</b> · <b class="ol">질 확률 ${o.lose}%</b>${o.nagari ? ` · 나가리 ${o.nagari}%` : ''}</p>
        <p class="note">스톱하면 지금 ${p.score}점으로 바로 이깁니다. 확률은 남은 판을 ${o.runs}번 미리 돌려 본 예상이라 실제와 다를 수 있습니다 (상대 패는 모르는 채로 계산).</p>
      </div>` : '';
    const v = await UI.modal({
      title: `${p.score}점! 고 할까요?`,
      body: `<table class="res-t">${lines}</table>${odds}
        <p class="note">고: +${next}점${next >= 3 ? `, 점수 ×${2 ** (next - 2)}` : ''}. ${p.gobak === false ? '이 방은 고박이 없습니다.' : '그 뒤 상대가 먼저 나면 고박으로 2배를 냅니다.'}<br>남은 손패 ${p.handLeft}장 · 시간 안에 고르지 않으면 스톱합니다.</p>`,
      buttons: [{ label: '스톱', value: false }, { label: `${next}고`, value: true, primary: true }],
    });
    if (v !== undefined && this.prompt === p) this.answer({ go: v });
  }

  onResult(r) {
    this.stopTimer();
    UI.closeAll();
    if (r.nagari) { UI.toast(`나가리! 다음 판은 ${r.mult}배로 곧 시작합니다`, 3500); return; }
    const mine = !this.s.spectator && r.winner === this.s.mySeat;
    const w = this.s.seats[r.winner];
    Sfx.play(mine || this.s.spectator ? 'win' : 'lose');
    UI.fx(mine ? '승리!' : `${w.name} 승리`, mine ? 'go' : '');
    setTimeout(() => ScoreShow.open(r, this), 900);
  }

  /* ---------- 그리기 ---------- */
  render() {
    const s = this.s;
    if (!s) return;
    const n = s.seats.length;
    const opps = this.$('.opps');
    opps.innerHTML = '';
    for (let k = 1; k < n; k++) opps.append(this.seatEl(s.seats[(s.mySeat + k) % n], (s.mySeat + k) % n));
    const mine = this.$('.mine');
    mine.innerHTML = '';
    mine.append(this.seatEl(this.me, s.mySeat, !s.spectator));
    const deck = this.$('.deck');
    deck.innerHTML = '';
    for (let i = 0; i < Math.min(3, s.deck); i++) deck.append(HW.el(null, { back: true }));
    this.$('.deckn').textContent = `더미 ${s.deck}장`;
    const picking = !!(this.prompt && this.prompt.kind === 'play');
    const fresh = new Set(s.fresh);
    const fl = this.$('.floor');
    fl.innerHTML = '';
    const groups = {};
    s.floor.map(HW.byId).forEach(c => (groups[c.m] = groups[c.m] || []).push(c));
    const handCards = s.myHand.map(HW.byId);
    const myMonths = new Set(handCards.filter(c => !c.bomb).map(c => c.m));
    const ppeok = new Set(s.ppeok);
    Object.keys(groups).sort((a, b) => a - b).forEach(m => {
      const g = document.createElement('div');
      g.className = 'fg' + (picking && myMonths.has(+m) ? ' hit' : '') + (ppeok.has(+m) ? ' ppeok' : '');
      g.dataset.m = m;
      groups[m].forEach(c => { const e = HW.el(c); if (fresh.has(c.id)) e.classList.add('fresh'); g.append(e); });
      fl.append(g);
    });
    const h = this.$('.hand');
    h.innerHTML = '';
    h.classList.toggle('active', picking);
    const fm = new Set(s.floor.map(id => HW.byId(id).m));
    handCards.sort((a, b) => handKey(a) - handKey(b) || a.id - b.id).forEach(c => {
      const e = HW.el(c);
      if (!c.bomb && fm.has(c.m)) e.classList.add('can');
      if (picking) { e.tabIndex = 0; e.setAttribute('role', 'button'); }
      h.append(e);
    });
    this.$('.msg').textContent = picking ? '낼 패를 고르세요' : s.msg;
    h.hidden = !!s.spectator;
    this.$('.tb-mult').textContent = [s.nagari > 1 ? `나가리 ×${s.nagari}` : '', s.watchers ? `👀 ${s.watchers}` : ''].filter(Boolean).join(' · ');
    const sub = this.$('.tb-title small');
    if (sub && s.rules && !sub.dataset.rules) { sub.dataset.rules = 1; sub.append(` · ${s.rules}`); }
  }

  /** 직전보다 점수가 올랐으면 +N 표시 (한 번만) */
  scoreUp(seat, score) {
    this.lastScore = this.lastScore || {};
    const was = this.lastScore[seat];
    this.lastScore[seat] = score;
    return was !== undefined && score > was ? `<i class="pup">+${score - was}</i>` : '';
  }

  seatEl(p, seat, mine) {
    const d = document.createElement('div');
    d.dataset.seat = seat;
    d.className = 'seat' + (this.s.turn === seat && !this.s.over ? ' turn' : '') + (mine ? ' me' : '') + (p.online ? '' : ' away');
    const tags = [];
    if (p.go) tags.push(`${p.go}고`);
    if (p.shakes) tags.push(`흔들 ${p.shakes}`);
    if (p.bombs) tags.push(`폭탄 ${p.bombs}`);
    if (p.ppeok) tags.push(`뻑 ${p.ppeok}`);
    const who = p.ai ? `<span class="lv lv-${p.level}">AI ${p.level}</span>` : `<span class="lv lv-human">${mine ? '나' : '사람'}</span>`;
    d.innerHTML = `
      <div class="pinfo">
        <span class="av ${frameCls(p.frame)}">${p.avatar}</span>
        <div class="pn"><b>${esc(p.name)} ${who}</b>${p.title ? `<em class="ptitle">${esc(p.title)}</em>` : ''}<small>${fmt(p.money)}냥${p.online ? '' : ' · 자리 비움 (AI 대신)'}</small><em class="wr">${winRateText(p)}</em></div>
        <div class="tags">${tags.map(t => `<span class="tag">${t}</span>`).join('')}</div>
        ${!mine ? `<div class="ohand" title="손패 ${p.hand}장">${'<i></i>'.repeat(p.hand)}</div>` : ''}
        <div class="pscore"><b>${p.score}</b><small>점</small>${this.scoreUp(seat, p.score)}</div>
      </div>
      <div class="cap"></div>`;
    if (p.uid) {
      const pi = d.querySelector('.pinfo');
      pi.classList.add('click');
      pi.title = '프로필 보기';
      pi.onclick = () => Profile.open(p.uid);
    }
    const cap = d.querySelector('.cap');
    const fresh = new Set(this.s.fresh);
    const cards = p.captured.map(HW.byId);
    [['G', '광'], ['Y', '열끗'], ['T', '띠'], ['P', '피']].forEach(([t, lab]) => {
      const asPi = c => p.gukPi && c.m === 9 && c.t === 'Y';
      const cs = cards.filter(c => (t === 'P' ? c.t === 'P' || asPi(c) : t === 'Y' ? c.t === 'Y' && !asPi(c) : c.t === t)).sort((a, b) => a.m - b.m);
      const g = document.createElement('div');
      g.className = 'cg cg-' + t;
      const count = t === 'P' ? p.piCount : t === 'Y' ? p.yc : cs.length;
      g.innerHTML = `<span class="cgl">${lab} <b>${count}</b></span><div class="cgc"></div>`;
      const box = g.querySelector('.cgc');
      cs.forEach(c => {
        const e = HW.el(c);
        if (fresh.has(c.id)) e.classList.add('fresh');
        if (asPi(c)) { e.classList.add('guk-pi'); e.title = '국진 (쌍피로 씀)'; }
        box.append(e);
      });
      cap.append(g);
    });
    return d;
  }

  destroy() { this.stopTimer(); UI.closeAll(); Chat.detach(); }
}
