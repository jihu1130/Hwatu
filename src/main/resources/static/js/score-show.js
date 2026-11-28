'use strict';
/*
 * 맞고·고스톱 결과: 점수를 한 줄씩 쌓고, 배수 도장을 쾅쾅 찍고, 머니를 세어 올린다.
 * 창을 누르면 연출을 건너뛰고 바로 결과를 보여 준다.
 */
const ScoreShow = {
  reduce: window.matchMedia('(prefers-reduced-motion: reduce)').matches,

  open(r, view) {
    const seats = view.s.seats;
    const me = view.s.mySeat;
    const spec = !!view.s.spectator;
    const w = seats[r.winner];
    const mine = !spec && r.winner === me;
    const delta = r.deltas[me];
    const multTotal = r.mults.reduce((a, m) => a * (+(m.match(/×(\d+)/) || [0, 1])[1]), 1);
    const big = mine && (multTotal >= 4 || r.base >= 10);

    const body = document.createElement('div');
    body.className = 'ss';
    body.innerHTML = `
      <div class="ss-head ${mine ? 'win' : 'lose'}"><span class="av">${w.avatar}</span>
        <div><b>${esc(w.name)}</b> ${r.special ? esc(r.special) + '!' : '승리'}</div></div>
      <ol class="ss-lines">${r.lines.map(([k, v]) => `<li class="rv"><span>${esc(k)}</span><b data-n="${v}">0</b><small>점</small></li>`).join('')}</ol>
      <div class="ss-sum rv"><span>점수</span><b class="ss-base" data-n="${r.base}">0</b><small>점</small></div>
      ${r.mults.length ? `<div class="ss-mults">${r.mults.map(m => `<span class="stamp rv">${esc(m)}</span>`).join('')}</div>` : ''}
      <div class="ss-calc rv">${r.base}점${multTotal > 1 ? ` × ${multTotal}` : ''} × 점당 ${fmt(view.info.stake)}냥</div>
      <ul class="ss-pays">${r.pays.map(x => `<li class="rv">
          <span class="nm">${seats[x.seat].avatar} ${esc(seats[x.seat].name)}</span>
          <span class="tags">${x.tags.map(t => `<span class="stamp sm">${esc(t)}</span>`).join('')}</span>
          <b class="neg" data-n="${x.amount}">0</b></li>`).join('')}</ul>
      <div class="ss-me rv ${delta >= 0 ? 'up' : 'down'}" ${spec ? 'hidden' : ''}>
        <small>내 머니</small><b data-n="${Math.abs(delta)}" data-sign="${delta >= 0 ? '+' : '-'}">0</b><span>냥</span>
        <em>잔액 ${fmt(view.me.money)}냥</em></div>
      ${big ? '<div class="ss-big rv">대박!</div>' : ''}
      <div class="modal-foot ss-foot">
        ${spec ? '' : `<label class="ss-auto"><input type="checkbox" ${this.auto() ? 'checked' : ''}> 다음 판 자동 시작</label>`}
        <button type="button" class="btn-ghost" data-v="lobby">로비로</button>
        ${spec ? '' : `<button type="button" class="btn-primary" data-v="again">${view.info.code ? '친구 방에서 한 판 더' : '다시 매칭'}</button>`}
      </div>`;

    let skip = this.reduce;
    let closeFn = null;
    const done = v => {
      clearInterval(this.cd);
      if (closeFn) closeFn(v);
    };
    UI.modal({
      title: spec ? `${w.name} 승리` : mine ? '승리!' : '패배', body, cls: 'result ss-modal' + (mine ? ' ss-win' : ''),
      onMount: (box, close) => {
        closeFn = close;
        box.addEventListener('click', e => { if (!e.target.closest('button, label')) skip = true; });
        body.querySelectorAll('.ss-foot button').forEach(b => { b.onclick = () => done(b.dataset.v); });
        const auto = body.querySelector('.ss-auto input');
        if (auto) auto.onchange = e => {
          localStorage.setItem('hw.autoNext', e.target.checked ? '1' : '0');
          if (e.target.checked) this.countdown(body, done); else this.stopCountdown(body, view);
        };
      },
    }).then(v => {
      clearInterval(this.cd);
      if (v === 'again') view.app.requeue();
      else if (v === 'lobby') view.app.leaveRoom(false);
    });

    const wait = ms => (skip ? Promise.resolve() : sleep(ms));
    const show = el => { if (el) el.classList.add('in'); };
    const count = (el, ms = 600) => this.countUp(el, ms, () => skip);

    (async () => {
      for (const li of body.querySelectorAll('.ss-lines li')) {
        show(li);
        if (!skip) Sfx.play('tick');
        count(li.querySelector('b'), 300);
        await wait(260);
      }
      show(body.querySelector('.ss-sum'));
      await count(body.querySelector('.ss-base'), 500);
      await wait(250);
      for (const st of body.querySelectorAll('.ss-mults .stamp')) {
        show(st);
        if (!skip) Sfx.play('stamp');
        await wait(420);
      }
      show(body.querySelector('.ss-calc'));
      await wait(300);
      for (const li of body.querySelectorAll('.ss-pays li')) {
        show(li);
        for (const t of li.querySelectorAll('.stamp')) { t.classList.add('in'); if (!skip) Sfx.play('stamp'); await wait(300); }
        await count(li.querySelector('b'), 500);
        await wait(150);
      }
      const meEl = body.querySelector('.ss-me');
      show(meEl);
      await count(meEl.querySelector('b'), 900);
      const bigEl = body.querySelector('.ss-big');
      if (bigEl) { show(bigEl); if (!skip) Sfx.play('jackpot'); }
      if (mine && !this.reduce) this.confetti(big ? 90 : 45);
      body.classList.add('done');
      if (!spec && this.auto()) this.countdown(body, done);
    })();
  },

  auto() { return localStorage.getItem('hw.autoNext') === '1'; },

  /** 다음 판까지 10초 세고 자동으로 '다시 매칭' */
  countdown(body, done) {
    if (!body.classList.contains('done')) return;
    clearInterval(this.cd);
    const b = body.querySelector('[data-v=again]');
    if (!b.dataset.label) b.dataset.label = b.textContent;
    let left = 10;
    const paint = () => { b.textContent = `${b.dataset.label} (${left})`; };
    paint();
    this.cd = setInterval(() => {
      left--;
      if (left <= 0) { clearInterval(this.cd); done('again'); } else paint();
    }, 1000);
  },

  stopCountdown(body) {
    clearInterval(this.cd);
    const b = body.querySelector('[data-v=again]');
    if (b.dataset.label) b.textContent = b.dataset.label;
  },

  /** 숫자를 0부터 세어 올린다. skip()이 참이면 바로 끝 */
  countUp(el, ms, skip) {
    if (!el) return Promise.resolve();
    const to = +el.dataset.n || 0;
    const sign = el.dataset.sign || (el.classList.contains('neg') ? '-' : '');
    const put = v => { el.textContent = sign + fmt(v); };
    if (skip() || to === 0) { put(to); return Promise.resolve(); }
    // requestAnimationFrame은 화면이 안 보이면 멈추므로 타이머로 센다 (안 보여도 끝까지 간다)
    return new Promise(res => {
      const t0 = Date.now();
      let lastTick = 0;
      const iv = setInterval(() => {
        const now = Date.now();
        const k = skip() ? 1 : Math.min(1, (now - t0) / ms);
        const e = 1 - (1 - k) ** 3;
        put(Math.round(to * e));
        if (now - lastTick > 70 && k < 1) { Sfx.play('count'); lastTick = now; }
        if (k >= 1) { clearInterval(iv); res(); }
      }, 30);
    });
  },

  /** 화투 색 꽃가루 */
  confetti(n) {
    const box = document.createElement('div');
    box.className = 'confetti';
    const colors = ['#e6bb4c', '#c8352b', '#f4ecd8', '#3f8a4f', '#3b5a8a'];
    for (let i = 0; i < n; i++) {
      const p = document.createElement('i');
      p.style.left = Math.random() * 100 + 'vw';
      p.style.background = colors[i % colors.length];
      p.style.animationDelay = Math.random() * 0.6 + 's';
      p.style.animationDuration = 1.6 + Math.random() * 1.4 + 's';
      p.style.setProperty('--dx', (Math.random() * 160 - 80) + 'px');
      p.style.setProperty('--rot', (Math.random() * 720 - 360) + 'deg');
      box.append(p);
    }
    document.body.append(box);
    setTimeout(() => box.remove(), 3500);
  },
};
