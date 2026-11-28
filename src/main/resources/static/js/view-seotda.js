'use strict';
/* 섯다 화면 */
const BET_LABEL = { die: '다이', check: '체크', call: '콜', bbing: '삥', ddadang: '따당', quarter: '쿼터', half: '하프' };
const BET_ORDER = ['die', 'check', 'call', 'bbing', 'ddadang', 'quarter', 'half'];

/** 두 장의 섯다 족보 이름 (서버 SeotdaHand 와 같은 규칙. 패 지정 화면 미리보기용) */
function seotdaName(a, b) {
  let x = HW.byId(a), y = HW.byId(b);
  if (x.m > y.m) [x, y] = [y, x];
  const gx = x.t === 'G', gy = y.t === 'G', yx = x.t === 'Y', yy = y.t === 'Y';
  if (gx && gy) {
    if (x.m === 3 && y.m === 8) return '38광땡';
    if (x.m === 1 && y.m === 8) return '18광땡';
    if (x.m === 1 && y.m === 3) return '13광땡';
  }
  if (x.m === y.m) return x.m === 10 ? '장땡' : x.m + '땡';
  if (x.m === 3 && y.m === 7 && gx && yy) return '땡잡이';
  if (x.m === 4 && y.m === 7 && yx && yy) return '암행어사';
  if (x.m === 4 && y.m === 9) return yx && yy ? '멍텅구리구사' : '구사';
  const mid = { 102: '알리', 104: '독사', 109: '구삥', 110: '장삥', 410: '장사', 406: '세륙' }[x.m * 100 + y.m];
  if (mid) return mid;
  const k = (x.m + y.m) % 10;
  return k === 9 ? '갑오' : k === 0 ? '망통' : k + '끗';
}

class SeotdaView {
  constructor(root, info, app) {
    this.root = root;
    this.info = info;
    this.app = app;
    this.s = null;
    this.prompt = null;
    this.build();
  }

  build() {
    this.root.innerHTML = `
    <div class="sd">
      <div class="topbar">
        <button class="btn-ghost" data-act="exit">← 나가기</button>
        <div class="tb-title">섯다<small>${this.info.spectator ? '👀 관전 중 · ' : ''}기본 판돈 ${fmt(this.info.stake)}냥 · ${this.info.seats.length}인 · ${this.info.code ? `친구 방 ${esc(this.info.code)}` : '온라인'}</small></div>
        <div class="tb-right"><div class="tb-mult"></div><span class="tb-tools"></span></div>
      </div>
      <div class="sd-opps"></div>
      <div class="sd-center">
        <div class="pot"><small>판돈</small><b class="potv">0</b><span>냥</span></div>
        <div class="sd-msg" aria-live="polite"></div>
        <div class="timer" hidden><i></i></div>
      </div>
      <div class="sd-me"></div>
      <div class="sd-actions"></div>
    </div>`;
    this.$ = s => this.root.querySelector(s);
    this.$('[data-act=exit]').onclick = () => this.app.leaveRoom(true);
    this.drawActions();
    Chat.attach(this);
  }

  onState(s) {
    const prev = this.s;
    this.s = s;
    this.render();
    if (prev) this.sound(prev, s);
  }

  /** 상태가 바뀐 모양을 보고 효과음: 패 받기 · 베팅 · 공개 · 승패 */
  sound(a, b) {
    const cards = x => x.seats.reduce((n, p) => n + p.cards.length, 0);
    if (!a.over && b.over) {
      if (b.spectator) { Sfx.play('take'); return; }
      const me = b.seats[b.mySeat];
      if (me.won) Sfx.play('win');
      else if (!me.sitout) Sfx.play('lose');
      return;
    }
    if (!a.reveal && b.reveal) { Sfx.play('take'); return; }
    if (cards(b) > cards(a)) { Sfx.play('flip'); return; }
    const acted = b.seats.find((p, i) => p.lastAct && a.seats[i] && p.lastAct !== a.seats[i].lastAct);
    if (acted) Sfx.play(acted.lastAct.startsWith('다이') ? 'die' : 'chip');
  }
  onFx(m) { Sfx.play(m.cards ? 'special' : 'fx'); UI.fx(m.text, '', m.cards); }
  onResult() { }

  onPrompt(p) {
    this.prompt = p;
    this.startTimer(p.ms);
    Sfx.play('turn');
    if (p.kind === 'bet') this.drawActions(p);
    if (p.kind === 'deal') this.openDeal(p);
  }

  onPromptEnd(m) {
    if (!this.prompt || this.prompt.pid !== m.pid) return;
    const wasDeal = this.prompt.kind === 'deal';
    this.prompt = null;
    this.stopTimer();
    this.drawActions();
    if (wasDeal && this.dealClose) this.dealClose(null);
  }

  /** 패 지정: 자리마다 두 장을 고른다. 빈 칸은 서버가 무작위로 채운다 */
  openDeal(p) {
    if (this.dealClose) this.dealClose(null);
    const seats = p.seats;
    const pick = {};                        // seat → [id, id]
    seats.forEach(s => { pick[s.seat] = [null, null]; });
    let active = { seat: seats[0].seat, i: 0 };
    const deadline = Date.now() + p.ms;

    const body = document.createElement('div');
    body.className = 'deal';
    body.innerHTML = `
      <p class="deal-help">칸을 누른 뒤 아래에서 패를 고르세요. 비워 둔 칸은 무작위로 나갑니다. <b class="deal-left"></b></p>
      <div class="deal-seats"></div>
      <div class="deal-grid"></div>
      <div class="modal-foot">
        <button type="button" class="btn-ghost" data-d="clear">모두 비우기</button>
        <button type="button" class="btn-ghost" data-d="random">전부 무작위</button>
        <button type="button" class="btn-primary" data-d="send">이대로 나눠 주기</button>
      </div>`;
    const used = () => new Set(Object.values(pick).flat().filter(x => x != null));
    /** 다음 빈 칸: 방금 채운 자리의 나머지 칸부터, 그다음 자리 순서대로 (끝까지 가면 처음으로) */
    const nextEmpty = (from = null) => {
      const start = from ? Math.max(0, seats.findIndex(s => s.seat === from.seat)) : 0;
      for (let k = 0; k < seats.length; k++) {
        const s = seats[(start + k) % seats.length];
        for (let i = 0; i < 2; i++) if (pick[s.seat][i] == null) return { seat: s.seat, i };
      }
      return null;
    };
    const draw = () => {
      const box = body.querySelector('.deal-seats');
      box.innerHTML = '';
      seats.forEach(s => {
        const row = document.createElement('div');
        row.className = 'deal-seat';
        row.innerHTML = `<span class="deal-name">${s.avatar} ${esc(s.name)}${s.ai ? ' <small>AI</small>' : ''}${s.seat === this.s?.mySeat ? ' <small>나</small>' : ''}</span><span class="deal-slots"></span><span class="deal-hand"></span>`;
        const slots = row.querySelector('.deal-slots');
        [0, 1].forEach(i => {
          const id = pick[s.seat][i];
          const b = document.createElement('button');
          b.type = 'button';
          b.className = 'deal-slot' + (active && active.seat === s.seat && active.i === i ? ' on' : '');
          b.setAttribute('aria-label', `${s.name} ${i + 1}번째 패${id != null ? ': ' + HW.label(HW.byId(id)) : ' (비어 있음)'}`);
          if (id != null) b.append(HW.el(HW.byId(id))); else b.innerHTML = '<span>?</span>';
          b.onclick = () => {
            if (id != null) pick[s.seat][i] = null;
            active = { seat: s.seat, i };
            draw();
          };
          slots.append(b);
        });
        const [a, c] = pick[s.seat];
        if (a != null && c != null) row.querySelector('.deal-hand').textContent = seotdaName(a, c);
        box.append(row);
      });
      const grid = body.querySelector('.deal-grid');
      grid.innerHTML = '';
      const u = used();
      p.cards.forEach(id => {
        const b = document.createElement('button');
        b.type = 'button';
        b.className = 'deal-card' + (u.has(id) ? ' used' : '');
        b.disabled = u.has(id);
        b.title = HW.label(HW.byId(id));
        b.append(HW.el(HW.byId(id)));
        b.onclick = () => {
          if (!active) active = nextEmpty();
          if (!active) return;
          pick[active.seat][active.i] = id;
          active = nextEmpty(active);
          draw();
        };
        grid.append(b);
      });
    };
    const assign = () => {
      const a = {};
      Object.entries(pick).forEach(([seat, ids]) => { const v = ids.filter(x => x != null); if (v.length) a[seat] = v; });
      return a;
    };
    const send = a => {
      if (!this.prompt || this.prompt.pid !== p.pid) return;
      Net.send({ t: 'act', pid: p.pid, assign: a });
    };
    draw();
    const tick = setInterval(() => {
      const left = Math.max(0, Math.ceil((deadline - Date.now()) / 1000));
      const el = body.querySelector('.deal-left');
      if (el) el.textContent = `${left}초 남음`;
    }, 250);

    UI.modal({
      title: '패 나눠 주기', body, cls: 'wide deal-modal',
      onMount: (box, close) => {
        this.dealClose = close;
        body.querySelector('[data-d=clear]').onclick = () => {
          seats.forEach(s => { pick[s.seat] = [null, null]; });
          active = { seat: seats[0].seat, i: 0 };
          draw();
        };
        body.querySelector('[data-d=random]').onclick = () => { send({}); close(null); };
        body.querySelector('[data-d=send]').onclick = () => { send(assign()); close(null); };
      },
    }).then(() => { clearInterval(tick); this.dealClose = null; });
  }

  startTimer(ms) { GoStopView.prototype.startTimer.call(this, ms); }
  stopTimer() { GoStopView.prototype.stopTimer.call(this); }

  drawActions(p = null) {
    const box = this.$('.sd-actions');
    box.innerHTML = '';
    BET_ORDER.forEach(a => {
      const b = document.createElement('button');
      b.className = 'bet b-' + a;
      b.id = 'bet-' + a;
      const ok = !!p && p.opts.includes(a);
      const amt = ok && p.amounts[a] ? p.amounts[a] : 0;
      b.innerHTML = `<b>${BET_LABEL[a]}</b><small>${amt ? fmt(amt) : '&nbsp;'}</small>`;
      b.disabled = !ok;
      if (ok) b.onclick = () => {
        Net.send({ t: 'act', pid: p.pid, bet: a });
        this.prompt = null;
        this.stopTimer();
        this.drawActions();
      };
      box.append(b);
    });
  }

  render() {
    const s = this.s;
    if (!s) return;
    const n = s.seats.length;
    const opp = this.$('.sd-opps');
    opp.innerHTML = '';
    for (let k = 1; k < n; k++) opp.append(this.seatEl(s.seats[(s.mySeat + k) % n], (s.mySeat + k) % n));
    const me = this.$('.sd-me');
    me.innerHTML = '';
    me.append(this.seatEl(s.seats[s.mySeat], s.mySeat, !s.spectator));
    this.$('.sd-actions').hidden = !!s.spectator;
    this.$('.tb-mult').textContent = s.watchers ? `👀 ${s.watchers}` : '';
    this.$('.potv').textContent = fmt(s.pot);
    let msg = s.msg;
    if (s.over && s.myDelta != null && !s.spectator) msg += ` · 내 머니 ${s.myDelta >= 0 ? '+' : ''}${fmt(s.myDelta)}냥`;
    if (this.prompt) msg = '베팅하세요' + (this.prompt.callAmt ? ` · 콜하려면 ${fmt(this.prompt.callAmt)}냥` : '');
    this.$('.sd-msg').textContent = msg;
  }

  seatEl(p, seat, mine) {
    const d = document.createElement('div');
    d.dataset.seat = seat;
    d.className = 'seat sd-seat' + (mine ? ' me' : '') + (this.s.turn === seat ? ' turn' : '')
      + (p.folded && !p.sitout ? ' folded' : '') + (p.sitout ? ' out' : '') + (p.won ? ' won' : '') + (p.online ? '' : ' away');
    const who = p.ai ? `<span class="lv lv-${p.level}">AI ${p.level}</span>` : `<span class="lv lv-human">${mine ? '나' : '사람'}</span>`;
    d.innerHTML = `
      ${p.lastAct ? `<span class="bubble${p.lastAct.startsWith('다이') ? ' die' : ''}">${esc(p.lastAct)}</span>` : ''}
      ${p.won ? '<span class="wonmark">승</span>' : ''}
      <div class="pinfo"><span class="av ${frameCls(p.frame)}">${p.avatar}</span>
        <div class="pn"><b>${esc(p.name)} ${who}</b>${p.title ? `<em class="ptitle">${esc(p.title)}</em>` : ''}<small>${fmt(p.money)}냥${p.online ? '' : ' · 자리 비움'}</small><em class="wr">${winRateText(p)}</em></div></div>
      <div class="sd-cards"></div>
      <div class="hname">${p.hand ? esc(p.hand) : (p.folded && !p.sitout ? '다이' : '&nbsp;')}</div>`;
    if (p.uid) {
      const pi = d.querySelector('.pinfo');
      pi.classList.add('click');
      pi.title = '프로필 보기';
      pi.onclick = () => Profile.open(p.uid);
    }
    const cs = d.querySelector('.sd-cards');
    p.cards.forEach(id => cs.append(id < 0 ? HW.el(null, { back: true }) : HW.el(HW.byId(id))));
    return d;
  }

  destroy() { this.stopTimer(); UI.closeAll(); Chat.detach(); }
}
