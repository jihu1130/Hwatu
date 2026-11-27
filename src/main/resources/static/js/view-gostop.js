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
        <div class="tb-title">${this.title}<small>점당 ${fmt(this.info.stake)}냥 · ${this.info.code ? `친구 방 ${esc(this.info.code)}` : '온라인'}</small></div>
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
    if (caught(b) > caught(a)) Sfx.play('take');
    else if (a.floor.join() !== b.floor.join()) Sfx.play('slap');
  }

  onFx(m) {
    const go = /고!$/.test(m.text);
    Sfx.play(go ? 'go' : /스톱/.test(m.text) ? 'stop' : m.cards ? 'special' : 'fx');
    UI.fx(m.text, go ? 'go' : '', m.cards);
  }

  onPrompt(p) {
    this.prompt = p;
    this.startTimer(p.ms);
    Sfx.play('turn');
    if (p.kind === 'play') this.render();
    else if (p.kind === 'choose') this.askChoose(p);
    else if (p.kind === 'go') this.askGo(p);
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
        <p class="note">고: +${next}점${next >= 3 ? `, 점수 ×${2 ** (next - 2)}` : ''}. 그 뒤 상대가 먼저 나면 고박으로 2배를 냅니다.<br>남은 손패 ${p.handLeft}장 · 시간 안에 고르지 않으면 스톱합니다.</p>`,
      buttons: [{ label: '스톱', value: false }, { label: `${next}고`, value: true, primary: true }],
    });
    if (v !== undefined && this.prompt === p) this.answer({ go: v });
  }

  onResult(r) {
    this.stopTimer();
    UI.closeAll();
    if (r.nagari) { UI.toast(`나가리! 다음 판은 ${r.mult}배로 곧 시작합니다`, 3500); return; }
    Sfx.play(r.winner === this.s.mySeat ? 'win' : 'lose');
    const seats = this.s.seats;
    const w = seats[r.winner];
    const mine = r.winner === this.s.mySeat;
    const delta = r.deltas[this.s.mySeat];
    const body = `
      <div class="res-head ${mine ? 'win' : 'lose'}"><span class="av">${w.avatar}</span><div><b>${esc(w.name)}</b> 승리${r.special ? '' : ` · ${r.score}점`}</div></div>
      <table class="res-t">${r.lines.map(([k, v]) => `<tr><td>${esc(k)}</td><td>${v}점</td></tr>`).join('')}<tr class="sum"><td>합계</td><td>${r.base}점</td></tr></table>
      ${r.mults.length ? `<p class="res-m">${r.mults.join(' · ')}</p>` : ''}
      <table class="res-t pays">${r.pays.map(x => `<tr><td>${seats[x.seat].avatar} ${esc(seats[x.seat].name)} ${x.tags.map(t => `<span class="tag">${t}</span>`).join('')}</td><td>-${fmt(x.amount)}냥</td></tr>`).join('')}
      <tr class="sum"><td>${w.avatar} ${esc(w.name)}</td><td>+${fmt(r.gain)}냥</td></tr></table>
      <p class="res-me ${delta >= 0 ? 'up' : 'down'}">내 머니 ${delta >= 0 ? '+' : ''}${fmt(delta)}냥 · 잔액 ${fmt(this.me.money)}냥</p>`;
    setTimeout(async () => {
      const v = await UI.modal({
        title: mine ? '승리!' : '패배', body, cls: 'result',
        buttons: [{ label: '로비로', value: 'lobby' }, { label: this.info.code ? '친구 방에서 한 판 더' : '다시 매칭', value: 'again', primary: true }],
      });
      if (v === 'again') this.app.requeue(); else this.app.leaveRoom(false);
    }, 600);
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
    mine.append(this.seatEl(this.me, s.mySeat, true));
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
    this.$('.tb-mult').textContent = s.nagari > 1 ? `나가리 ×${s.nagari}` : '';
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
        <span class="av">${p.avatar}</span>
        <div class="pn"><b>${esc(p.name)} ${who}</b><small>${fmt(p.money)}냥${p.online ? '' : ' · 자리 비움 (AI 대신)'}</small><em class="wr">${winRateText(p)}</em></div>
        <div class="tags">${tags.map(t => `<span class="tag">${t}</span>`).join('')}</div>
        ${!mine ? `<div class="ohand" title="손패 ${p.hand}장">${'<i></i>'.repeat(p.hand)}</div>` : ''}
        <div class="pscore"><b>${p.score}</b><small>점</small></div>
      </div>
      <div class="cap"></div>`;
    const cap = d.querySelector('.cap');
    const fresh = new Set(this.s.fresh);
    const cards = p.captured.map(HW.byId);
    [['G', '광'], ['Y', '열끗'], ['T', '띠'], ['P', '피']].forEach(([t, lab]) => {
      const cs = cards.filter(c => c.t === t).sort((a, b) => a.m - b.m);
      const g = document.createElement('div');
      g.className = 'cg cg-' + t;
      const count = t === 'P' ? p.piCount : t === 'Y' ? p.yc : cs.length;
      g.innerHTML = `<span class="cgl">${lab} <b>${count}</b></span><div class="cgc"></div>`;
      const box = g.querySelector('.cgc');
      cs.forEach(c => { const e = HW.el(c); if (fresh.has(c.id)) e.classList.add('fresh'); box.append(e); });
      cap.append(g);
    });
    return d;
  }

  destroy() { this.stopTimer(); UI.closeAll(); Chat.detach(); }
}
