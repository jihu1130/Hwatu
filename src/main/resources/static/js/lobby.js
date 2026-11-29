'use strict';
/* 로비 부가 기능: 출석 보상 · 최근 판 기록 · 친구 방 */
const GAME_TITLES = { matgo: '맞고', gostop: '고스톱', seotda: '섯다', blackjack: '블랙잭', baccarat: '바카라', holdem: '홀덤' };
/** 판돈이 게임마다 뜻하는 것 */
const STAKE_LABEL = { matgo: '점당', gostop: '점당', seotda: '기본 판돈', blackjack: '최소 베팅', baccarat: '최소 베팅', holdem: '빅 블라인드' };
/** 인원을 고르는 게임과 고를 수 있는 인원 */
const GAME_SIZES = { seotda: [2, 3, 4, 5], blackjack: [1, 2, 3, 4, 5], baccarat: [1], holdem: [2, 3, 4, 5, 6] };
const isTrump = g => ['blackjack', 'baccarat', 'holdem'].includes(g);

/* ── 출석 보상 ── */
const Daily = {
  asked: false,

  /** 로비 버튼 모양 */
  paint(me) {
    const b = $('#daily-open');
    if (!b || !me || !me.daily) return;
    const d = me.daily;
    b.classList.toggle('ready', !d.claimed);
    b.textContent = d.claimed ? `🎁 출석 ${d.streak}일째` : '🎁 출석 보상 받기';
    b.title = d.claimed ? '오늘 출석 보상을 받았습니다' : `오늘 ${fmt(d.reward)}냥을 받을 수 있습니다`;
  },

  /** 로그인하고 처음 로비에 들어왔을 때 아직 안 받았으면 한 번 띄운다 */
  maybeAsk(me) {
    if (this.asked || !me || !me.daily || me.daily.claimed) return;
    this.asked = true;
    setTimeout(() => { if (!$('#lobby').hidden && !document.querySelector('.modal-back, .match-back')) this.open(); }, 500);
  },

  body(d) {
    // 받은 날: 오늘 받았으면 1..day, 아니면 1..day-1
    const done = d.claimed ? d.day : d.day - 1;
    const cells = d.rewards.map((r, i) => {
      const n = i + 1;
      const cls = n <= done ? 'got' : (!d.claimed && n === d.day ? 'today' : '');
      return `<li class="${cls}"><span class="dn">${n}일</span><b>${n === 7 ? '🎊' : '💰'}</b><span class="dr">${fmt(r / 10000)}만</span>${n <= done ? '<i aria-label="받음">✔</i>' : ''}</li>`;
    }).join('');
    return `
      <p class="daily-sub">${d.streak > 0 ? `<b>${d.streak}일</b> 연속 출석 중` : '오늘부터 출석을 시작해 보세요'} · 하루라도 빠지면 1일째부터 다시 시작합니다</p>
      <ol class="daily-grid">${cells}</ol>
      <p class="note">한국 시간 자정에 날이 바뀝니다. 7일째를 받으면 다시 1일째부터 이어집니다.</p>`;
  },

  async open() {
    const me = App.me;
    if (!me) return;
    const d = me.daily;
    const v = await UI.modal({
      title: '🎁 출석 보상', body: this.body(d), cls: 'daily-modal',
      buttons: d.claimed
        ? [{ label: '닫기', value: false, primary: true }]
        : [{ label: '나중에', value: false }, { label: `${fmt(d.reward)}냥 받기`, value: true, primary: true }],
    });
    if (!v) return;
    try {
      const r = await API.post('/api/me/daily');
      App.me = r;
      App.updateMe();
      Sfx.play('coin');
      UI.toast(`출석 보상 ${fmt(r.reward)}냥을 받았습니다!`, 2600);
      setTimeout(() => Achv.notify(r.achv), 1200);
    } catch (e) {
      UI.toast(e.message, 3000);
      try { App.me = await API.get('/api/me'); App.updateMe(); } catch (err) { /* 무시 */ }
    }
  },
};

/* ── 최근 판 기록 ── */
const History = {
  /** 기록 목록 HTML (관리자 페이지에서도 쓴다) */
  html(h) {
    const t = h.today;
    const sign = n => (n > 0 ? '+' : '') + fmt(n);
    const head = `<div class="hist-today">
        <span>오늘 <b>${fmt(t.games)}</b>판</span>
        <span><b>${fmt(t.wins)}</b>승 <b>${fmt(t.games - t.wins)}</b>패</span>
        <span class="${t.delta >= 0 ? 'up' : 'down'}">머니 <b>${sign(t.delta)}</b>냥</span>
      </div>`;
    if (!h.items.length) return head + '<p class="hist-empty">아직 기록이 없습니다. 한 판 해 보세요!</p>';
    const rows = h.items.map(r => {
      const d = new Date(r.at);
      const when = `${d.getMonth() + 1}/${d.getDate()} ${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`;
      return `<li class="${r.win ? 'w' : 'l'}">
        <span class="hr-res">${r.win ? '승' : '패'}</span>
        <div class="hr-main">
          <div class="hr-top"><b>${GAME_TITLES[r.game] || esc(r.game)}</b><span>${fmt(r.stake)}냥</span>${r.friend ? '<span class="hr-tag">친구 방</span>' : ''}<time>${when}</time></div>
          ${r.note ? `<div class="hr-note">${esc(r.note)}</div>` : ''}
          ${r.others ? `<div class="hr-with">함께: ${esc(r.others)}</div>` : ''}
        </div>
        <div class="hr-money"><b class="${r.delta >= 0 ? 'up' : 'down'}">${sign(r.delta)}</b><small>잔액 ${fmt(r.money)}</small></div>
      </li>`;
    }).join('');
    return `${head}<ol class="hist-list">${rows}</ol><p class="note">최근 50판까지 보이고, ${h.keepDays}일이 지난 기록은 지워집니다.</p>`;
  },

  async open() {
    let h;
    try { h = await API.get('/api/me/history'); } catch (e) { UI.toast(e.message); return; }
    UI.modal({ title: '📜 최근 판 기록', body: this.html(h), cls: 'wide hist-modal', buttons: [{ label: '닫기', value: 1, primary: true }] });
  },
};

/* ── 친구 방 ── */
const Friend = {
  game: 'matgo',

  link(code) { return `${location.origin}${location.pathname}?room=${encodeURIComponent(code)}`; },

  async copy(text, done) {
    try {
      await navigator.clipboard.writeText(text);
      UI.toast(done);
    } catch (e) {
      window.prompt('아래 내용을 복사해 친구에게 보내 주세요', text);
    }
  },

  /** 방 만들기 · 코드로 들어가기 창 */
  open() {
    const body = document.createElement('div');
    body.className = 'friend';
    const stakes = App.openStakes();
    body.innerHTML = `
      <h4>새 방 만들기</h4>
      <div class="fr-row"><span class="fr-l">게임</span>
        <div class="seg fr-games" data-f="game" role="group" aria-label="게임">${Object.entries(GAME_TITLES).filter(([k]) => k !== 'baccarat').map(([k, t]) =>
          `<button type="button" data-v="${k}" class="${k === this.game ? 'on' : ''}" aria-pressed="${k === this.game}">${t}</button>`).join('')}</div></div>
      <div class="fr-row"><span class="fr-l">판돈</span>
        <div class="seg" data-f="stake" role="group" aria-label="판돈">${stakes.map(s =>
          `<button type="button" data-v="${s}" class="${s === App.stake ? 'on' : ''}" aria-pressed="${s === App.stake}">${won(s)}</button>`).join('')}</div></div>
      <div class="fr-row fr-size"><span class="fr-l">인원</span>
        <div class="seg" data-f="size" role="group" aria-label="인원"></div></div>
      <div class="fr-row fr-gs"><span class="fr-l">나기</span>
        <div class="seg" data-f="win" role="group" aria-label="나는 점수"></div></div>
      <div class="fr-row fr-gs"><span class="fr-l">규칙</span>
        <label class="fr-chk"><input type="checkbox" data-f="bak" checked> 피박·광박·멍박</label>
        <label class="fr-chk"><input type="checkbox" data-f="gobak" checked> 고박</label></div>
      <div class="fr-row"><span class="fr-l">AI</span>
        <div class="seg" data-f="ai" role="group" aria-label="빈자리 AI 실력">${[['', '섞어서'], ['초보', '초보'], ['중수', '중수'], ['고수', '고수']].map(([v, t]) =>
          `<button type="button" data-v="${v}" class="${v === App.aiLevel ? 'on' : ''}" aria-pressed="${v === App.aiLevel}">${t}</button>`).join('')}</div></div>
      <p class="note">방을 만들면 코드가 나옵니다. 친구가 코드나 초대 링크로 들어오면 함께 하고, 빈자리는 방장이 시작할 때 AI가 채웁니다.</p>
      <div class="fr-act"><button type="button" class="btn-primary" data-f="create">방 만들기</button></div>
      <h4>코드로 들어가기</h4>
      <form class="fr-join">
        <label class="sr" for="fr-code">방 코드</label>
        <input id="fr-code" maxlength="5" autocomplete="off" autocapitalize="characters" spellcheck="false" placeholder="예) K7Q2M">
        <button type="submit" class="btn-primary">들어가기</button>
        <button type="button" class="btn-ghost" data-f="watch">관전하기</button>
      </form>
      <p class="note">관전은 이미 시작한 친구 방을 구경만 하는 것입니다. 손패는 보이지 않습니다.</p>`;
    const pick = { game: this.game, stake: App.stake, size: null, ai: App.aiLevel, win: null };
    /** 나는 점수 버튼: 맞고 7·5점, 고스톱 3·5점 */
    const drawWin = () => {
      const opts = pick.game === 'matgo' ? [7, 5] : [3, 5];
      if (!opts.includes(pick.win)) pick.win = opts[0];
      const seg = body.querySelector('[data-f=win]');
      seg.innerHTML = opts.map(w => `<button type="button" data-v="${w}" class="${w === pick.win ? 'on' : ''}" aria-pressed="${w === pick.win}">${w}점${w === opts[0] ? ' (기본)' : ''}</button>`).join('');
      seg.querySelectorAll('button').forEach(b => { b.onclick = () => { pick.win = +b.dataset.v; drawWin(); }; });
    };
    /** 인원 버튼: 게임마다 다르고, 친구 방은 둘 이상 */
    const drawSize = () => {
      const opts = GAME_SIZES[pick.game].filter(n => n >= 2);
      if (!opts.includes(pick.size)) pick.size = opts.includes(App.counts[pick.game]) ? App.counts[pick.game] : opts[0];
      const seg = body.querySelector('[data-f=size]');
      seg.innerHTML = opts.map(n => `<button type="button" data-v="${n}" class="${n === pick.size ? 'on' : ''}" aria-pressed="${n === pick.size}">${n}</button>`).join('');
      seg.querySelectorAll('button').forEach(b => { b.onclick = () => { pick.size = +b.dataset.v; drawSize(); }; });
    };
    const showSize = () => {
      const gs = pick.game === 'matgo' || pick.game === 'gostop';
      body.querySelector('.fr-size').hidden = gs;
      body.querySelectorAll('.fr-gs').forEach(r => { r.hidden = !gs; });
      if (gs) drawWin(); else drawSize();
    };
    body.querySelectorAll('.seg[data-f]:not([data-f=win]):not([data-f=size])').forEach(seg => seg.querySelectorAll('button').forEach(b => {
      b.onclick = () => {
        seg.querySelectorAll('button').forEach(x => { x.classList.toggle('on', x === b); x.setAttribute('aria-pressed', String(x === b)); });
        const f = seg.dataset.f;
        pick[f] = f === 'game' || f === 'ai' ? b.dataset.v : +b.dataset.v;
        showSize();
      };
    }));
    showSize();
    UI.modal({
      title: '👥 친구와 하기', body, cls: 'friend-modal',
      onMount: (box, close) => {
        body.querySelector('[data-f=create]').onclick = () => {
          this.game = pick.game;
          const gs = pick.game === 'matgo' || pick.game === 'gostop';
          const msg = {
            t: 'friendCreate', game: pick.game, stake: pick.stake, size: gs ? 2 : pick.size, ai: pick.ai || null,
            win: gs ? pick.win : null,
            bak: gs ? body.querySelector('[data-f=bak]').checked : null,
            gobak: gs ? body.querySelector('[data-f=gobak]').checked : null,
          };
          if (Net.send(msg)) close(null);
        };
        const input = body.querySelector('#fr-code');
        input.addEventListener('input', () => { input.value = input.value.toUpperCase().replace(/[^A-Z0-9]/g, ''); });
        body.querySelector('.fr-join').addEventListener('submit', e => {
          e.preventDefault();
          const code = input.value.trim();
          if (code.length !== 5) { UI.toast('방 코드 5자리를 넣어 주세요'); input.focus(); return; }
          if (this.join(code)) close(null);
        });
        body.querySelector('[data-f=watch]').onclick = () => {
          const code = input.value.trim();
          if (code.length !== 5) { UI.toast('방 코드 5자리를 넣어 주세요'); input.focus(); return; }
          if (Net.send({ t: 'watch', code })) close(null);
        };
        const foot = document.createElement('div');
        foot.className = 'modal-foot';
        const x = document.createElement('button');
        x.className = 'btn-ghost';
        x.textContent = '닫기';
        x.onclick = () => close(null);
        foot.append(x);
        box.append(foot);
      },
    });
  },

  join(code) {
    return Net.send({ t: 'friendJoin', code });
  },

  /** 서버가 보낸 친구 방 대기실 상태 */
  show(m) {
    App.lastQueue = { code: m.code, game: m.game };
    let el = Match.el;
    if (!el || !el.classList.contains('friend-mode')) {
      Match.close();
      el = document.createElement('div');
      el.className = 'match-back friend-mode';
      el.innerHTML = `<div class="match" role="dialog" aria-label="친구 방">
        <h3 class="mtitle"></h3>
        <p class="fr-sub"></p>
        <div class="fr-code" aria-label="방 코드"></div>
        <div class="fr-copy">
          <button type="button" class="btn-ghost small" data-c="code">코드 복사</button>
          <button type="button" class="btn-ghost small" data-c="link">초대 링크 복사</button>
        </div>
        <div class="mslots"></div>
        <p class="mnote"></p>
        <div class="fr-invite"></div>
        <button type="button" class="btn-primary fr-start" hidden>지금 시작</button>
        <button type="button" class="btn-ghost mcancel">방에서 나가기</button></div>`;
      document.body.append(el);
      Match.el = el;
      el.querySelector('.mcancel').onclick = () => { Net.send({ t: 'cancel' }); Match.close(); };
      el.querySelector('.fr-start').onclick = () => Net.send({ t: 'friendStart' });
      Friends.invitePanel(el.querySelector('.fr-invite'));
    }
    Match.size = m.size;
    el.querySelector('.mtitle').textContent = `친구 방 · ${GAME_TITLES[m.game]}`;
    el.querySelector('.fr-sub').textContent = [`${STAKE_LABEL[m.game]} ${fmt(m.stake)}냥`, `${m.size}인`,
      m.rules, `AI ${m.ai || '섞어서'}`].filter(Boolean).join(' · ');
    el.querySelector('.fr-code').textContent = m.code;
    el.querySelector('[data-c=code]').onclick = () => this.copy(m.code, '방 코드를 복사했습니다');
    el.querySelector('[data-c=link]').onclick = () => this.copy(this.link(m.code), '초대 링크를 복사했습니다');
    const box = el.querySelector('.mslots');
    box.innerHTML = '';
    for (let i = 0; i < m.size; i++) {
      const p = m.people[i];
      const d = document.createElement('div');
      if (p) {
        d.className = 'mslot found';
        d.innerHTML = `<span class="av">${p.avatar}</span><div class="pn"><b>${esc(p.name)}</b><small>${fmt(p.money)}냥</small></div>
          <span class="meta">${p.host ? '👑 방장' : ''}</span>`;
      } else {
        d.className = 'mslot wait';
        d.innerHTML = '<span class="av">?</span><div class="pn"><b>친구를 기다리는 중…</b></div>';
      }
      box.append(d);
    }
    const left = m.size - m.people.length;
    const start = el.querySelector('.fr-start');
    start.hidden = !m.host;
    start.textContent = left > 0 ? `지금 시작 (빈자리 ${left}개는 AI)` : '시작';
    el.querySelector('.mnote').textContent = m.host
      ? '친구에게 코드나 초대 링크를 보내 주세요. 자리가 다 차면 바로 시작합니다.'
      : '방장이 시작하기를 기다리는 중입니다. 자리가 다 차면 바로 시작합니다.';
  },
};
