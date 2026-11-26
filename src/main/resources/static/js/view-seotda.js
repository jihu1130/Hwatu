'use strict';
/* 섯다 화면 */
const BET_LABEL = { die: '다이', check: '체크', call: '콜', bbing: '삥', ddadang: '따당', quarter: '쿼터', half: '하프' };
const BET_ORDER = ['die', 'check', 'call', 'bbing', 'ddadang', 'quarter', 'half'];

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
        <div class="tb-title">섯다<small>기본 판돈 ${fmt(this.info.stake)}냥 · ${this.info.seats.length}인 · 온라인</small></div>
        <div class="tb-mult"></div>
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
  }

  onState(s) { this.s = s; this.render(); }
  onFx(m) { UI.fx(m.text, '', m.cards); }
  onResult() { }

  onPrompt(p) {
    this.prompt = p;
    this.startTimer(p.ms);
    if (p.kind === 'bet') this.drawActions(p);
  }

  onPromptEnd(m) {
    if (!this.prompt || this.prompt.pid !== m.pid) return;
    this.prompt = null;
    this.stopTimer();
    this.drawActions();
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
    me.append(this.seatEl(s.seats[s.mySeat], s.mySeat, true));
    this.$('.potv').textContent = fmt(s.pot);
    let msg = s.msg;
    if (s.over && s.myDelta != null) msg += ` · 내 머니 ${s.myDelta >= 0 ? '+' : ''}${fmt(s.myDelta)}냥`;
    if (this.prompt) msg = '베팅하세요' + (this.prompt.callAmt ? ` · 콜하려면 ${fmt(this.prompt.callAmt)}냥` : '');
    this.$('.sd-msg').textContent = msg;
  }

  seatEl(p, seat, mine) {
    const d = document.createElement('div');
    d.className = 'seat sd-seat' + (mine ? ' me' : '') + (this.s.turn === seat ? ' turn' : '')
      + (p.folded && !p.sitout ? ' folded' : '') + (p.sitout ? ' out' : '') + (p.won ? ' won' : '') + (p.online ? '' : ' away');
    const who = p.ai ? `<span class="lv lv-${p.level}">AI ${p.level}</span>` : `<span class="lv lv-human">${mine ? '나' : '사람'}</span>`;
    d.innerHTML = `
      ${p.lastAct ? `<span class="bubble${p.lastAct.startsWith('다이') ? ' die' : ''}">${esc(p.lastAct)}</span>` : ''}
      ${p.won ? '<span class="wonmark">승</span>' : ''}
      <div class="pinfo"><span class="av">${p.avatar}</span>
        <div class="pn"><b>${esc(p.name)} ${who}</b><small>${fmt(p.money)}냥${p.online ? '' : ' · 자리 비움'}</small></div></div>
      <div class="sd-cards"></div>
      <div class="hname">${p.hand ? esc(p.hand) : (p.folded && !p.sitout ? '다이' : '&nbsp;')}</div>`;
    const cs = d.querySelector('.sd-cards');
    p.cards.forEach(id => cs.append(id < 0 ? HW.el(null, { back: true }) : HW.el(HW.byId(id))));
    return d;
  }

  destroy() { this.stopTimer(); UI.closeAll(); }
}
