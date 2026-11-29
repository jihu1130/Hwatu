'use strict';
/* 트럼프 존: 카드 그리기와 블랙잭 · 바카라 · 홀덤 화면. 서버가 보낸 상태를 그리고 묻는 것에 답한다 */

/** 트럼프 카드. 번호 0~51: 무늬(♠ ♥ ♦ ♣) × 13 + (A ~ K). 서버 TCard와 순서가 같다 */
const TC = {
  RANKS: ['A', '2', '3', '4', '5', '6', '7', '8', '9', '10', 'J', 'Q', 'K'],
  SUITS: ['♠', '♥', '♦', '♣'],
  SUIT_NAMES: ['스페이드', '하트', '다이아몬드', '클로버'],

  el(id) {
    const d = document.createElement('div');
    if (id == null || id < 0) { d.className = 'tcard back'; d.setAttribute('aria-label', '뒤집힌 카드'); return d; }
    const s = Math.floor(id / 13), r = this.RANKS[id % 13];
    d.className = `tcard ${s === 1 || s === 2 ? 'red' : 'black'}`;
    d.title = `${this.SUIT_NAMES[s]} ${r}`;
    d.setAttribute('aria-label', d.title);
    // ︎: 무늬를 그림 문자로 바꾸지 않게
    d.innerHTML = `<span class="tr">${r}<i>${this.SUITS[s]}︎</i></span><span class="ts">${this.SUITS[s]}︎</span>`;
    return d;
  },

  row(ids, cls = '') {
    const d = document.createElement('div');
    d.className = `tcards ${cls}`;
    ids.forEach(id => d.append(this.el(id)));
    return d;
  },
};

const signed = n => (n > 0 ? '+' : '') + fmt(n);

/** 세 게임이 함께 쓰는 틀: 윗줄 · 다른 사람 · 가운데 · 나 · 누르는 곳 */
class TrumpView {
  constructor(root, info, app) {
    this.root = root;
    this.info = info;
    this.app = app;
    this.s = null;
    this.prompt = null;
    root.innerHTML = `
    <div class="tp tp-${info.game}">
      <div class="topbar">
        <button class="btn-ghost" data-act="exit">← 나가기</button>
        <div class="tb-title">${GAME_TITLES[info.game]}<small>${info.spectator ? '👀 관전 중 · ' : ''}${STAKE_LABEL[info.game]} ${fmt(info.stake)}냥 · ${info.seats.length}인${info.code ? ` · 친구 방 ${esc(info.code)}` : ''}</small></div>
        <div class="tb-right"><div class="tb-mult"></div><span class="tb-tools"></span></div>
      </div>
      <div class="tp-opps"></div>
      <div class="tp-center"></div>
      <div class="sd-msg" aria-live="polite"></div>
      <div class="timer" hidden><i></i></div>
      <div class="tp-me"></div>
      <div class="tp-actions"></div>
    </div>`;
    this.$ = s => root.querySelector(s);
    this.$('[data-act=exit]').onclick = () => app.leaveRoom(true);
    Chat.attach(this);
  }

  onState(s) {
    const prev = this.s;
    this.s = s;
    this.render();
    if (prev) this.sound(prev, s);
  }

  /** 상태가 바뀐 모양을 보고 효과음 */
  sound(a, b) {
    if (!a.over && b.over) {
      const me = b.seats[b.mySeat];
      if (!b.spectator && me.delta) Sfx.play(me.delta > 0 ? 'win' : 'lose');
      return;
    }
    if (this.cardCount(b) > this.cardCount(a)) Sfx.play('flip');
    else if (this.betSum(b) > this.betSum(a)) Sfx.play('chip');
  }

  onFx(m) { Sfx.play('special'); UI.fx(m.text); }
  onResult() { }

  onPrompt(p) {
    this.prompt = p;
    this.startTimer(p.ms);
    Sfx.play('turn');
    this.drawActions(p);
    this.render();
  }

  onPromptEnd(m) {
    if (!this.prompt || this.prompt.pid !== m.pid) return;
    this.endPrompt();
  }

  endPrompt() {
    this.prompt = null;
    this.stopTimer();
    clearTimeout(this.autoSend);
    this.$('.tp-actions').innerHTML = '';
    this.render();
  }

  answer(data) {
    if (!this.prompt) return;
    if (!Net.send(Object.assign({ t: 'act', pid: this.prompt.pid }, data))) return;
    this.endPrompt();
  }

  startTimer(ms) { GoStopView.prototype.startTimer.call(this, ms); }
  stopTimer() { GoStopView.prototype.stopTimer.call(this); }

  /** 버튼 줄. list: [글자, 작은 글자, 모양, 누르면] */
  buttons(list, cls = '') {
    const box = document.createElement('div');
    box.className = 'tp-btns ' + cls;
    list.forEach(([label, small, look, fn]) => {
      const b = document.createElement('button');
      b.type = 'button';
      b.className = 'bet ' + look;
      b.innerHTML = `<b>${label}</b>${small ? `<small>${small}</small>` : ''}`;
      b.onclick = fn;
      box.append(b);
    });
    return box;
  }

  render() {
    const s = this.s;
    if (!s) return;
    const n = s.seats.length;
    const opps = this.$('.tp-opps');
    opps.innerHTML = '';
    for (let k = 1; k < n; k++) opps.append(this.seatEl((s.mySeat + k) % n, false));
    opps.hidden = n < 2;
    const me = this.$('.tp-me');
    me.innerHTML = '';
    me.append(this.seatEl(s.mySeat, !s.spectator));
    const c = this.$('.tp-center');
    c.innerHTML = '';
    this.drawCenter(c, s);
    this.$('.tb-mult').textContent = s.watchers ? `👀 ${s.watchers}` : '';
    this.$('.sd-msg').textContent = this.prompt ? this.promptText(this.prompt) : s.msg;
  }

  /** 자리 하나: 이름 줄은 같고 나머지는 게임마다 fillSeat 이 채운다 */
  seatEl(seat, mine) {
    const p = this.s.seats[seat];
    const d = document.createElement('div');
    d.dataset.seat = seat;
    d.className = 'seat tp-seat' + (mine ? ' me' : '') + (this.s.turn === seat ? ' turn' : '') + (p.online ? '' : ' away');
    const who = p.ai ? `<span class="lv lv-${p.level}">AI ${p.level}</span>` : `<span class="lv lv-human">${mine ? '나' : '사람'}</span>`;
    d.innerHTML = `
      <div class="pinfo"><span class="av ${frameCls(p.frame)}">${p.avatar}</span>
        <div class="pn"><b>${esc(p.name)} ${who}</b>${p.title ? `<em class="ptitle">${esc(p.title)}</em>` : ''}<small>${fmt(p.money)}냥${p.online ? '' : ' · 자리 비움'}</small></div>
        ${p.delta != null ? `<span class="tp-delta ${p.delta > 0 ? 'up' : p.delta < 0 ? 'down' : ''}">${p.delta === 0 ? '본전' : signed(p.delta)}</span>` : ''}</div>
      <div class="tp-body"></div>`;
    if (p.uid) {
      const pi = d.querySelector('.pinfo');
      pi.classList.add('click');
      pi.title = '프로필 보기';
      pi.onclick = () => Profile.open(p.uid);
    }
    this.fillSeat(d.querySelector('.tp-body'), p, seat, d);
    return d;
  }

  destroy() {
    clearTimeout(this.autoSend);
    this.stopTimer();
    UI.closeAll();
    Chat.detach();
  }
}

/* ---------- 블랙잭 ---------- */
class BlackjackView extends TrumpView {
  sound(a, b) {
    const busts = s => s.seats.reduce((n, p) => n + p.hands.filter(h => h.bust).length, 0);
    if (!b.over && busts(b) > busts(a)) Sfx.play('die');
    else super.sound(a, b);
  }

  cardCount(s) { return s.dealer.filter(x => x >= 0).length + s.seats.reduce((n, p) => n + p.hands.reduce((k, h) => k + h.cards.length, 0), 0); }
  betSum(s) { return s.seats.reduce((n, p) => n + p.insurance + p.hands.reduce((k, h) => k + h.bet, 0), 0); }

  promptText(p) {
    if (p.kind === 'bjbet') return '얼마를 걸까요?';
    if (p.kind === 'insure') return '딜러가 A입니다. 보험을 들까요?';
    return `지금 ${p.total} · 어떻게 할까요?`;
  }

  drawCenter(c, s) {
    c.innerHTML = `<div class="tp-dealer"><span class="tp-lab">딜러${s.dealerTotal != null ? ` <b>${s.dealerTotal}</b>` : ''}</span></div>`;
    const row = s.dealer.length ? TC.row(s.dealer) : TC.row([-1, -1], 'ghost');
    if (s.dealerBust) this.stampBust(row);
    c.firstElementChild.append(row);
  }

  /** 21을 넘은 패: 카드를 어둡게 하고 도장을 찍는다 */
  stampBust(row) {
    row.classList.add('bust');
    row.insertAdjacentHTML('beforeend', '<span class="bust-mark">버스트</span>');
  }

  fillSeat(box, p, seat, d) {
    if (!p.hands.length) {
      box.innerHTML = `<p class="tp-wait">${this.s.over || p.decided ? '이번 판은 쉽니다' : '베팅 중…'}</p>`;
      return;
    }
    const row = document.createElement('div');
    row.className = 'bj-hands';
    p.hands.forEach(h => {
      const e = document.createElement('div');
      e.className = 'bj-hand' + (h.active ? ' active' : '');
      const good = h.result === '승' || h.result === '블랙잭';
      const cards = TC.row(h.cards, 'lap');
      if (h.bust) this.stampBust(cards);
      e.append(cards);
      e.insertAdjacentHTML('beforeend', `<div class="bj-info">${h.total != null ? `<b>${h.natural ? '블랙잭' : h.total}</b>` : ''}<small>${fmt(h.bet)}냥</small>${h.result && !h.bust ? `<span class="tp-res ${good ? 'up' : h.result === '무승부' ? '' : 'down'}">${h.result}</span>` : ''}</div>`);
      row.append(e);
    });
    box.append(row);
    if (p.hands.every(h => h.bust)) d.classList.add('busted');
    if (p.insurance) box.insertAdjacentHTML('beforeend', `<small class="tp-ins">보험 ${fmt(p.insurance)}냥</small>`);
  }

  drawActions(p) {
    const box = this.$('.tp-actions');
    box.innerHTML = '';
    if (p.kind === 'bjbet') {
      box.append(this.buttons([
        ['쉬기', '', 'b-die', () => this.answer({ amount: 0 })],
        ...p.amounts.map(a => [won(a), '냥', '', () => this.answer({ amount: a })]),
      ]));
    } else if (p.kind === 'insure') {
      box.append(this.buttons([
        ['안 들기', '', 'b-die', () => this.answer({ yes: false })],
        ['보험 들기', `${fmt(p.cost)}냥`, 'b-half', () => this.answer({ yes: true })],
      ]));
    } else {
      const L = { hit: ['히트', '한 장 더', ''], stand: ['스탠드', '그만', 'b-die'], double: ['더블', `+${fmt(p.bet)}`, 'b-half'], split: ['스플릿', `+${fmt(p.bet)}`, 'b-half'] };
      box.append(this.buttons(p.opts.map(o => [...L[o], () => this.answer({ act: o })])));
    }
  }
}

/* ---------- 바카라 ---------- */
class BaccaratView extends TrumpView {
  static SPOTS = [['pp', 'P 페어', '11배'], ['p', '플레이어', '1배'], ['t', '타이', '8배'], ['b', '뱅커', '0.95배'], ['bp', 'B 페어', '11배']];

  cardCount(s) { return s.player.length + s.banker.length; }
  betSum(s) { return s.seats.reduce((n, p) => n + Object.values(p.bets).reduce((a, b) => a + b, 0), 0); }
  promptText() { return '칩을 고르고 걸 곳을 누르세요'; }

  drawCenter(c, s) {
    const side = (k, name, ids, total) => {
      const d = document.createElement('div');
      d.className = `bac-side bac-${k}` + (s.winner === k ? ' win' : '');
      d.innerHTML = `<span class="tp-lab">${name}${total != null ? ` <b>${total}</b>` : ''}</span>`;
      // 세 번째 장은 처음 두 장 바깥쪽(플레이어는 왼쪽, 뱅커는 오른쪽)에 눕혀 놓는다
      const third = document.createElement('div');
      third.className = 'bac-third' + (ids.length > 2 ? '' : ' empty');
      if (ids.length > 2) third.append(TC.el(ids[2])); else third.textContent = '추가';
      const cards = document.createElement('div');
      cards.className = 'bac-cards';
      cards.append(ids.length ? TC.row(ids.slice(0, 2)) : TC.row([-1, -1], 'ghost'));
      cards[k === 'p' ? 'prepend' : 'append'](third);
      d.append(cards);
      return d;
    };
    const t = document.createElement('div');
    t.className = 'bac-table';
    t.append(side('p', '플레이어', s.player, s.playerTotal), side('b', '뱅커', s.banker, s.bankerTotal));
    c.append(t);
    if (s.history.length) {
      const NAME = { p: '플레이어', b: '뱅커', t: '타이' };
      const road = document.createElement('div');
      road.className = 'bac-road';
      road.setAttribute('aria-label', '지난 결과');
      // 여섯 칸씩 위에서 아래로, 왼쪽에서 오른쪽으로
      road.innerHTML = s.history.map(h => `<i class="r-${h.w}${h.pp ? ' pp' : ''}${h.bp ? ' bp' : ''}" title="${NAME[h.w]}">${NAME[h.w][0]}</i>`).join('');
      c.append(road);
      road.scrollLeft = road.scrollWidth;
    }
  }

  fillSeat(box, p) {
    const bets = BaccaratView.SPOTS.filter(([k]) => p.bets[k]);
    box.innerHTML = bets.length
      ? `<div class="bac-bets">${bets.map(([k, n]) => `<span class="bac-bet bb-${k}">${n} <b>${won(p.bets[k])}</b></span>`).join('')}</div>`
      : `<p class="tp-wait">${this.s.over || p.decided ? '이번 판은 쉽니다' : '베팅 중…'}</p>`;
  }

  drawActions(p) {
    const box = this.$('.tp-actions');
    box.innerHTML = '';
    const bets = {};
    let chip = p.stake;
    const sum = () => Object.values(bets).reduce((a, b) => a + b, 0);
    const chips = [1, 2, 5, 10].map(u => u * p.stake);
    const wrap = document.createElement('div');
    wrap.className = 'bac-panel';
    wrap.innerHTML = `
      <div class="bac-chips" role="group" aria-label="칩">${chips.map(v => `<button type="button" class="chip" data-v="${v}" aria-pressed="${v === chip}">${won(v)}</button>`).join('')}</div>
      <div class="bac-spots">${BaccaratView.SPOTS.map(([k, n, x]) => `<button type="button" class="spot sp-${k}" data-k="${k}"><b>${n}</b><small>${x}</small><em></em></button>`).join('')}</div>`;
    const draw = () => {
      wrap.querySelectorAll('.chip').forEach(b => { const on = +b.dataset.v === chip; b.classList.toggle('on', on); b.setAttribute('aria-pressed', String(on)); });
      wrap.querySelectorAll('.spot').forEach(b => { b.querySelector('em').textContent = bets[b.dataset.k] ? won(bets[b.dataset.k]) : ''; });
      ok.disabled = !sum();
      ok.querySelector('small').textContent = sum() ? `${fmt(sum())}냥` : '걸 곳을 고르세요';
    };
    wrap.querySelectorAll('.chip').forEach(b => { b.onclick = () => { chip = +b.dataset.v; draw(); }; });
    wrap.querySelectorAll('.spot').forEach(b => {
      b.onclick = () => {
        const k = b.dataset.k;
        // 플레이어와 뱅커에 함께 걸 수는 없다: 나중에 누른 쪽만
        if (k === 'p') delete bets.b;
        if (k === 'b') delete bets.p;
        const room = Math.min(p.max - (bets[k] || 0), p.money - sum());
        const add = Math.min(chip, Math.floor(room / p.stake) * p.stake);
        if (add <= 0) { UI.toast(p.money - sum() < p.stake ? '머니가 모자랍니다' : `한 칸에 ${won(p.max)}냥까지 걸 수 있습니다`); draw(); return; }
        bets[k] = (bets[k] || 0) + add;
        Sfx.play('chip');
        draw();
      };
    });
    const row = this.buttons([
      ['쉬기', '', 'b-die', () => this.answer({ bets: {} })],
      ['지우기', '', '', () => { Object.keys(bets).forEach(k => delete bets[k]); draw(); }],
      ['베팅', '&nbsp;', 'b-half', () => this.answer({ bets })],
    ]);
    const ok = row.lastElementChild;
    wrap.append(row);
    box.append(wrap);
    draw();
    // 시간이 다 되면 올려 둔 칩 그대로 건다
    clearTimeout(this.autoSend);
    this.autoSend = setTimeout(() => { if (this.prompt === p && sum()) this.answer({ bets }); }, Math.max(0, p.ms - 900));
  }
}

/* ---------- 홀덤 ---------- */
class HoldemView extends TrumpView {
  cardCount(s) { return s.board.length + s.seats.reduce((n, p) => n + p.cards.filter(c => c >= 0).length, 0); }
  betSum(s) { return s.pot; }
  promptText(p) { return p.call ? `콜하려면 ${fmt(p.call)}냥` : '체크하거나 걸 수 있습니다'; }

  sound(a, b) {
    const acted = b.seats.some((p, i) => p.folded && a.seats[i] && !a.seats[i].folded);
    if (acted && !b.over) Sfx.play('die');
    else super.sound(a, b);
  }

  drawCenter(c, s) {
    const ids = s.board.slice();
    c.innerHTML = `<div class="pot"><small>${s.phase || '팟'}</small><b class="potv">${fmt(s.pot)}</b><span>냥</span></div>`;
    const row = TC.row(ids, 'board');
    for (let i = ids.length; i < 5; i++) { const e = document.createElement('div'); e.className = 'tcard slot'; row.append(e); }
    c.append(row);
  }

  fillSeat(box, p, seat, d) {
    if (p.folded) d.classList.add('folded');
    if (p.won) d.classList.add('won');
    box.append(TC.row(p.cards));
    const tag = this.s.over && !p.folded ? '' : p.lastAct || (p.allin ? '올인' : '');
    if (tag) d.insertAdjacentHTML('beforeend', `<span class="bubble${p.folded ? ' die' : ''}">${esc(tag)}</span>`);
    if (this.s.button === seat) d.insertAdjacentHTML('beforeend', '<span class="hd-btn" title="딜러 버튼">D</span>');
    box.insertAdjacentHTML('beforeend', `<div class="hd-line">
      <span class="hd-stack" title="이번 판에 더 걸 수 있는 돈"><i>칩 </i>${fmt(p.stack)}</span>${p.bet ? `<span class="hd-bet">${fmt(p.bet)}</span>` : ''}</div>
      ${p.hand ? `<div class="hd-hand">${esc(p.hand)}</div>` : ''}`);
  }

  drawActions(p) {
    const box = this.$('.tp-actions');
    box.innerHTML = '';
    let to = p.min;
    const wrap = document.createElement('div');
    wrap.className = 'hd-panel';
    const main = [];
    if (p.call) main.push(['폴드', '', 'b-die', () => this.answer({ act: 'fold' })]);
    main.push(p.call ? ['콜', `${fmt(p.call)}냥`, '', () => this.answer({ act: 'call' })] : ['체크', '', '', () => this.answer({ act: 'call' })]);
    if (p.canRaise) main.push([p.cur ? '레이즈' : '벳', '&nbsp;', 'b-half', () => this.answer({ act: 'raise', to })]);
    const row = this.buttons(main);
    if (p.canRaise) {
      const btn = row.lastElementChild;
      const potTo = f => Math.round(p.cur + (p.pot + p.call) * f);
      const clamp = v => Math.max(p.min, Math.min(p.max, Math.round(v)));
      const set = v => {
        to = clamp(v);
        range.value = to;
        btn.querySelector('b').textContent = to === p.max ? '올인' : p.cur ? '레이즈' : '벳';
        btn.querySelector('small').textContent = `${fmt(to)}냥`;
      };
      const quick = document.createElement('div');
      quick.className = 'hd-quick';
      [['최소', p.min], ['½ 팟', potTo(0.5)], ['팟', potTo(1)], ['올인', p.max]].forEach(([t, v]) => {
        const b = document.createElement('button');
        b.type = 'button';
        b.className = 'btn-ghost small';
        b.textContent = t;
        b.onclick = () => set(v);
        quick.append(b);
      });
      const range = document.createElement('input');
      range.type = 'range';
      range.className = 'hd-range';
      range.min = p.min;
      range.max = p.max;
      range.step = 'any';
      range.setAttribute('aria-label', '올릴 금액');
      // 끝까지 밀면 올인, 그 밖에는 빅 블라인드의 절반 단위로
      range.oninput = () => { const v = +range.value, u = p.stake / 2; set(p.max - v < u ? p.max : Math.round(v / u) * u); };
      quick.append(range);
      wrap.append(quick);
      set(p.min);
    }
    wrap.append(row);
    box.append(wrap);
  }
}
