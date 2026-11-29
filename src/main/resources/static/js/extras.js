'use strict';
/* 업적 · 칭호 · 순위 */

/* ── 업적 ── */
const Achv = {
  /** 새로 얻은 업적을 화면 위에 띄운다 */
  notify(items) {
    if (!items || !items.length) return;
    Sfx.play('special');
    items.forEach((a, i) => setTimeout(() => {
      const d = document.createElement('div');
      d.className = 'achv-pop';
      d.setAttribute('role', 'status');
      d.innerHTML = `<span class="ai">${a.icon}</span><div><small>업적 달성!</small><b>${esc(a.name)}</b><span>${esc(a.desc)}</span></div>`;
      document.body.append(d);
      setTimeout(() => { d.classList.add('out'); setTimeout(() => d.remove(), 300); }, 3800);
    }, i * 900));
  },

  async open() {
    let r;
    try { r = await API.get('/api/me/achievements'); } catch (e) { UI.toast(e.message); return; }
    const body = document.createElement('div');
    body.className = 'achv';
    const draw = () => {
      const got = r.items.filter(a => a.earned).length;
      body.innerHTML = `<p class="achv-sum"><b>${got}</b> / ${r.items.length}개 달성 · 얻은 업적 하나를 칭호로 달면 게임 자리에 이름과 함께 보입니다.</p>
        <ul class="achv-grid">${r.items.map(a => `
          <li class="${a.earned ? 'got' : ''}${r.title === a.code ? ' worn' : ''}">
            <span class="ai">${a.earned ? a.icon : '🔒'}</span>
            <b>${esc(a.name)}</b>
            <span class="ad">${esc(a.desc)}</span>
            ${a.earned ? `<small>${new Date(a.at).toLocaleDateString('ko-KR')} 달성</small>
              <button type="button" class="btn-ghost small" data-t="${r.title === a.code ? '' : a.code}">${r.title === a.code ? '칭호 떼기' : '칭호로 달기'}</button>` : ''}
          </li>`).join('')}</ul>`;
      body.querySelectorAll('[data-t]').forEach(b => {
        b.onclick = async () => {
          try {
            App.me = await API.put('/api/me/title', { code: b.dataset.t || null });
            r.title = b.dataset.t || null;
            App.updateMe();
            UI.toast(r.title ? '칭호를 달았습니다' : '칭호를 뗐습니다');
            draw();
          } catch (e) { UI.toast(e.message); }
        };
      });
    };
    draw();
    UI.modal({ title: '🏅 업적', body, cls: 'wide achv-modal', buttons: [{ label: '닫기', value: 1, primary: true }] });
  },
};

/* ── 순위 ── */
const Rank = {
  tab: 'money',
  money: [],
  data: null,
  fetchedAt: 0,

  bind() {
    const seg = $('#rk-tabs');
    if (!seg) return;
    seg.querySelectorAll('button').forEach(b => {
      b.onclick = () => {
        seg.querySelectorAll('button').forEach(x => { x.classList.toggle('on', x === b); x.setAttribute('aria-pressed', String(x === b)); });
        this.tab = b.dataset.v;
        this.draw();
      };
    });
  },

  setMoney(list) {
    this.money = list;
    if (this.tab === 'money') this.draw();
  },

  async draw() {
    const box = $('#ranking');
    const note = $('#rk-note');
    if (this.tab !== 'money' && (!this.data || Date.now() - this.fetchedAt > 15000)) {
      try { this.data = await API.get('/api/rankings'); this.fetchedAt = Date.now(); } catch (e) { return; }
    }
    const who = r => `${avHtml(r.avatar, r.frame)}<b>${esc(r.nickname)}</b>${r.title ? `<em class="rk-t">${esc(r.title)}</em>` : ''}`;
    let rows = [], text = '';
    if (this.tab === 'money') {
      rows = this.money.map(r => `${who(r)}<span class="money">${fmt(r.money)}냥</span>`);
      text = '지금 머니가 많은 순서입니다.';
    } else if (this.tab === 'weekly') {
      rows = this.data.weekly.map(r => `${who(r)}<span class="money">+${fmt(r.value)}냥</span>`);
      text = '이번 주 월요일 0시부터 번 머니입니다 (출석 보상 · 충전 제외).';
    } else if (this.tab === 'winrate') {
      rows = this.data.winrate.map(r => `${who(r)}<span class="money">${r.rate}% <small>${fmt(r.games)}판</small></span>`);
      text = `화투(맞고·고스톱·섯다) 합쳐 ${this.data.minGames}판 이상 한 사람의 승률입니다.`;
    } else if (this.tab === 'best') {
      rows = this.data.best.map(r => `${who(r)}<span class="money">+${fmt(r.value)}냥</span>`);
      text = '최근 30일 동안 한 판에 가장 많이 딴 머니입니다.';
    }
    const list = { money: this.money, weekly: this.data && this.data.weekly, winrate: this.data && this.data.winrate, best: this.data && this.data.best }[this.tab] || [];
    box.innerHTML = rows.length ? rows.map((x, i) => `<li class="${list[i] && list[i].id ? 'click' : ''}" data-id="${(list[i] && list[i].id) || ''}">${x}</li>`).join('') : '<li class="rk-empty">아직 순위가 없습니다</li>';
    box.querySelectorAll('li.click').forEach(li => { li.onclick = () => Profile.open(+li.dataset.id); });
    note.textContent = text;
  },
};
