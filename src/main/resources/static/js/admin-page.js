'use strict';
/* 관리자 페이지: 대시보드 · 사용자 · 방과 매칭 · 공지 */
const FILTER_LABEL = { all: '전체', member: '회원', guest: '손님', banned: '정지', admin: '관리자' };

const Ad = {
  me: null,
  tab: 'dash',
  timer: null,
  u: { q: '', filter: 'all', sort: 'new', page: 0 },

  async init() {
    try {
      this.me = await API.get('/api/me');
    } catch (e) {
      return this.gate('관리자 계정으로 로그인해야 볼 수 있습니다.');
    }
    if (!this.me.admin) return this.gate('이 계정은 관리자가 아닙니다. 관리자 계정으로 로그인해 주세요.');
    $('#ad-app').hidden = false;
    $('#ad-me-name').textContent = `${this.me.avatar} ${this.me.nickname}`;
    this.bind();
    const fromHash = () => {
      const t = (location.hash || '').slice(1);
      return ['dash', 'users', 'rooms', 'notice'].includes(t) ? t : 'dash';
    };
    this.go(fromHash());
    window.addEventListener('hashchange', () => { if (fromHash() !== this.tab) this.go(fromHash()); });
  },

  gate(msg) {
    $('#ad-gate').hidden = false;
    $('#ad-gate-msg').textContent = msg;
  },

  /** API 호출 실패 처리: 로그인이 풀렸거나 권한이 없으면 안내 화면으로 */
  fail(e) {
    if (e.status === 401 || e.status === 403) {
      clearInterval(this.timer);
      $('#ad-app').hidden = true;
      this.gate(e.message);
      return;
    }
    UI.toast(e.message, 3000);
  },

  bind() {
    document.querySelectorAll('.ad-nav button').forEach(b => { b.onclick = () => this.go(b.dataset.tab); });
    document.querySelectorAll('[data-go]').forEach(a => {
      a.onclick = e => {
        e.preventDefault();
        if (a.dataset.sort) { this.u.sort = a.dataset.sort; $('#ad-u-sort').value = a.dataset.sort; this.u.page = 0; }
        this.go(a.dataset.go);
      };
    });
    $('#ad-logout').onclick = async () => {
      await API.post('/api/auth/logout').catch(() => {});
      location.href = './';
    };
    // 사용자
    $('#ad-u-search').onsubmit = e => { e.preventDefault(); this.u.q = $('#ad-u-q').value.trim(); this.u.page = 0; this.loadUsers(); };
    $('#ad-u-filter').querySelectorAll('button').forEach(b => {
      b.onclick = () => {
        $('#ad-u-filter').querySelectorAll('button').forEach(x => { x.classList.toggle('on', x === b); x.setAttribute('aria-pressed', String(x === b)); });
        this.u.filter = b.dataset.v;
        this.u.page = 0;
        this.loadUsers();
      };
    });
    $('#ad-u-sort').onchange = e => { this.u.sort = e.target.value; this.u.page = 0; this.loadUsers(); };
    // 공지
    const ta = $('#ad-notice-text');
    ta.oninput = () => { $('#ad-notice-len').textContent = `${ta.value.length} / 300`; };
    $('#ad-notice-form').onsubmit = e => { e.preventDefault(); this.sendNotice(); };
  },

  go(tab) {
    this.tab = tab;
    history.replaceState(null, '', '#' + tab);
    document.querySelectorAll('.ad-nav button').forEach(b => b.classList.toggle('on', b.dataset.tab === tab));
    document.querySelectorAll('[data-pane]').forEach(p => { p.hidden = p.dataset.pane !== tab; });
    clearInterval(this.timer);
    if (tab === 'dash') { this.loadDash(); this.loadBackups(); this.timer = setInterval(() => this.loadDash(), 5000); }
    if (tab === 'users') this.loadUsers();
    if (tab === 'rooms') { this.loadRooms(); this.timer = setInterval(() => this.loadRooms(), 3000); }
    if (tab === 'notice') $('#ad-notice-text').focus();
  },

  /* ───────── 대시보드 ───────── */
  async loadBackups() {
    try {
      const r = await API.get('/api/admin/backups');
      $('#ad-backup-keep').textContent = r.keep;
      $('#ad-backups').innerHTML = r.items.length
        ? r.items.map(b => `<li><b>${esc(b.name)}</b><span>${(b.bytes / 1048576).toFixed(2)}MB</span><small>${new Date(b.at).toLocaleString('ko-KR')}</small></li>`).join('')
        : '<li class="ad-empty">아직 백업이 없습니다</li>';
    } catch (e) { this.fail(e); }
    const btn = $('#ad-backup-now');
    btn.onclick = async () => {
      btn.disabled = true;
      try {
        const b = await API.post('/api/admin/backups');
        UI.toast(`백업했습니다: ${b.name}`);
        this.loadBackups();
      } catch (e) { this.fail(e); } finally { btn.disabled = false; }
    };
  },

  async loadDash() {
    try {
      const [s, r, rich] = await Promise.all([
        API.get('/api/admin/status'),
        API.get('/api/admin/rooms'),
        API.get('/api/admin/users?sort=money&filter=all&size=5'),
      ]);
      const tile = (label, value, sub = '', tone = '') =>
        `<div class="ad-tile ${tone}"><small>${label}</small><b>${value}</b>${sub ? `<span>${sub}</span>` : ''}</div>`;
      $('#ad-tiles').innerHTML = [
        tile('지금 접속', fmt(s.online), '명', 'hl'),
        tile('게임 중', fmt(s.playing), `방 ${fmt(s.rooms)}개`),
        tile('매칭 대기', fmt(s.waiting), '명'),
        tile('회원', fmt(s.members), `전체 계정 ${fmt(s.accounts)}`),
        tile('오늘 가입', fmt(s.joinedToday), '최근 24시간'),
        tile('정지 계정', fmt(s.banned), '', s.banned ? 'warn' : ''),
        tile('전체 머니', fmtBig(s.totalMoney), '관리자 제외 · 냥'),
        tile('서버 가동', fmtUptime(s.uptimeSec), `메모리 ${fmt(s.memUsedMb)} / ${fmt(s.memMaxMb)}MB`),
      ].join('');
      const box = $('#ad-dash-rooms');
      box.innerHTML = r.rooms.length ? '' : '<p class="ad-empty">진행 중인 방이 없습니다</p>';
      r.rooms.slice(0, 6).forEach(room => {
        const humans = room.seats.filter(x => !x.ai).map(x => esc(x.name)).join(', ');
        const d = document.createElement('div');
        d.className = 'ad-mini';
        d.innerHTML = `<b>${esc(room.game)}</b><span>${fmt(room.stake)}냥</span><span class="ad-mini-who">${humans || '사람 없음'}</span><small>${fmtAgo(r.now - room.createdAt)}</small>`;
        box.append(d);
      });
      if (r.rooms.length > 6) box.insertAdjacentHTML('beforeend', `<p class="ad-more">외 ${r.rooms.length - 6}개</p>`);
      $('#ad-dash-rich').innerHTML = rich.items.map(u =>
        `<li><span class="av">${u.avatar}</span><b>${esc(u.nickname)}</b><small>${esc(u.username)}</small><span class="m">${fmt(u.money)}냥</span></li>`).join('')
        || '<li class="ad-empty">사용자가 없습니다</li>';
    } catch (e) { this.fail(e); }
  },

  /* ───────── 사용자 ───────── */
  async loadUsers() {
    const u = this.u;
    try {
      const qs = new URLSearchParams({ q: u.q, filter: u.filter, sort: u.sort, page: u.page, size: 20 });
      const res = await API.get('/api/admin/users?' + qs);
      $('#ad-u-count').textContent = `${FILTER_LABEL[u.filter]} ${fmt(res.total)}명${u.q ? ` · "${u.q}" 검색` : ''}`;
      const tb = $('#ad-u-rows');
      tb.innerHTML = '';
      if (!res.items.length) tb.innerHTML = '<tr><td colspan="8" class="ad-empty">찾는 사용자가 없습니다</td></tr>';
      res.items.forEach(x => tb.append(this.userRow(x)));
      this.pager(res);
    } catch (e) { this.fail(e); }
  },

  userRow(x) {
    const tr = document.createElement('tr');
    tr.tabIndex = 0;
    tr.title = '눌러서 자세히 보기';
    const rec = s => {
      const t = s.w + s.l;
      return t ? `${s.w}승 ${s.l}패 <small>${Math.round(s.w / t * 100)}%</small>` : '<small>-</small>';
    };
    const trump = ['blackjack', 'baccarat', 'holdem'].reduce((a, k) => ({ w: a.w + x.stats[k].w, l: a.l + x.stats[k].l }), { w: 0, l: 0 });
    tr.innerHTML = `
      <td><div class="ad-user"><span class="av">${x.avatar}</span><div><b>${esc(x.nickname)}</b><small>${esc(x.username)} · #${x.id}</small></div></div></td>
      <td class="r num">${fmt(x.money)}</td>
      <td class="num">${rec(x.stats.matgo)}</td>
      <td class="num">${rec(x.stats.gostop)}</td>
      <td class="num">${rec(x.stats.seotda)}</td>
      <td class="num">${rec(trump)}</td>
      <td>${tagsOf(x) || '<small>-</small>'}</td>
      <td class="num"><small>${fmtDate(x.createdAt)}</small></td>`;
    const open = () => this.openUser(x.id);
    tr.onclick = open;
    tr.onkeydown = e => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); open(); } };
    return tr;
  },

  pager(res) {
    const box = $('#ad-u-pager');
    box.innerHTML = '';
    if (res.pages <= 1) return;
    const btn = (label, page, on = false, dis = false) => {
      const b = document.createElement('button');
      b.className = 'btn-ghost small' + (on ? ' on' : '');
      b.textContent = label;
      b.disabled = dis;
      if (on) b.setAttribute('aria-current', 'page');
      b.onclick = () => { this.u.page = page; this.loadUsers(); };
      box.append(b);
    };
    btn('‹ 이전', res.page - 1, false, res.page === 0);
    const from = Math.max(0, Math.min(res.page - 3, res.pages - 7)), to = Math.min(res.pages, from + 7);
    for (let i = from; i < to; i++) btn(String(i + 1), i, i === res.page);
    btn('다음 ›', res.page + 1, false, res.page >= res.pages - 1);
  },

  /** 사용자 자세히 보기 + 관리 */
  async openUser(id) {
    let x;
    try { x = await API.get('/api/admin/users/' + id); } catch (e) { return this.fail(e); }
    const self = x.id === this.me.id;
    const body = document.createElement('div');
    body.className = 'ad-detail';
    const draw = () => {
      const st = x.stats;
      const line = (k, s) => `<tr><th>${k}</th><td>${s.w}승 ${s.l}패</td><td>${s.w + s.l ? Math.round(s.w / (s.w + s.l) * 100) + '%' : '-'}</td></tr>`;
      body.innerHTML = `
        <div class="ad-d-head">
          <span class="av">${x.avatar}</span>
          <div><b>${esc(x.nickname)}</b><small>${esc(x.username)} · #${x.id} · 가입 ${fmtDate(x.createdAt, true)}</small><div class="ad-tags">${tagsOf(x)}</div></div>
        </div>
        <div class="ad-d-money"><small>머니</small><b>${fmt(x.money)}<span>냥</span></b></div>
        <table class="ad-d-rec">${Object.entries(GAME_TITLES).map(([k, t]) => line(t, st[k])).join('')}</table>
        <div class="ad-d-row"><button class="btn-ghost small" data-h="1">📜 최근 판 기록 보기</button></div>
        ${x.busy ? '<p class="ad-note">지금 게임 중이거나 매칭 중이라 머니와 닉네임은 바꿀 수 없습니다.</p>' : ''}
        <div class="ad-d-group">
          <h4>머니</h4>
          <div class="ad-d-row">
            <button class="btn-ghost small" data-a="give" ${x.busy ? 'disabled' : ''}>지급 · 회수</button>
            <button class="btn-ghost small" data-a="set" ${x.busy ? 'disabled' : ''}>금액 정하기</button>
          </div>
        </div>
        <div class="ad-d-group">
          <h4>계정</h4>
          <div class="ad-d-row">
            <button class="btn-ghost small" data-a="nick" ${x.busy ? 'disabled' : ''}>닉네임 바꾸기</button>
            <button class="btn-ghost small" data-a="stats">전적 초기화</button>
            ${!self && !x.guest ? '<button class="btn-ghost small" data-a="pw">비밀번호 초기화</button>' : ''}
          </div>
        </div>
        <div class="ad-d-group">
          <h4>섯다 패 지정 권한 ${x.dealer ? '<span class="ad-on">켜짐</span>' : ''}</h4>
          <p class="ad-d-note">켜면 이 사람이 있는 섯다 방에서 판마다 각 자리의 패를 직접 고를 수 있습니다. 다른 사람에게는 보이지 않고, ${25}초 안에 고르지 않으면 무작위로 나갑니다.</p>
          <div class="ad-d-row">
            <button class="btn-ghost small" data-a="dealer">${x.dealer ? '권한 빼기' : '권한 주기'}</button>
          </div>
        </div>
        ${self ? '' : `
        <div class="ad-d-group danger">
          <h4>권한</h4>
          <div class="ad-d-row">
            ${x.admin ? '' : `<button class="btn-ghost small ${x.banned ? '' : 'bad'}" data-a="ban">${x.banned ? '정지 풀기' : '계정 정지'}</button>`}
            ${x.guest ? '' : `<button class="btn-ghost small" data-a="admin">${x.admin ? '관리자 해제' : '관리자로 지정'}</button>`}
          </div>
        </div>`}`;
      body.querySelector('[data-h]').onclick = async () => {
        try {
          const h = await API.get(`/api/admin/users/${x.id}/history`);
          UI.modal({ title: `${x.nickname} 님 최근 판 기록`, body: History.html(h), cls: 'wide hist-modal', buttons: [{ label: '닫기', value: 1, primary: true }] });
        } catch (e) { this.fail(e); }
      };
      body.querySelectorAll('[data-a]').forEach(b => {
        b.onclick = async () => {
          const nx = await this.userAction(b.dataset.a, x);
          if (nx) { x = nx; draw(); this.refreshCurrent(); }
        };
      });
    };
    draw();
    UI.modal({ title: '사용자 정보', body, cls: 'ad-modal', buttons: [{ label: '닫기', value: 1, primary: true }] });
  },

  refreshCurrent() {
    if (this.tab === 'users') this.loadUsers();
    if (this.tab === 'dash') this.loadDash();
  },

  async userAction(a, x) {
    const name = x.nickname;
    try {
      if (a === 'give') {
        const v = await ask(`${name} 님 머니 지급 · 회수`, '더할 금액 (빼려면 앞에 - 를 붙이세요)', '100000', 'number');
        if (v == null || !Number(v)) return null;
        const nx = await API.put(`/api/admin/users/${x.id}/money`, { delta: Math.trunc(+v) });
        UI.toast(`${name} 님 머니: ${fmt(x.money)} → ${fmt(nx.money)}냥`);
        return nx;
      }
      if (a === 'set') {
        const v = await ask(`${name} 님 머니 정하기`, '새 머니 (냥)', String(x.money), 'number');
        if (v == null) return null;
        const nx = await API.put(`/api/admin/users/${x.id}/money`, { money: Math.trunc(+v) });
        UI.toast(`${name} 님 머니를 ${fmt(nx.money)}냥으로 정했습니다`);
        return nx;
      }
      if (a === 'nick') {
        const v = await ask(`${name} 님 닉네임 바꾸기`, '새 닉네임 (1~10자)', x.nickname, 'text', 10);
        if (v == null) return null;
        const nx = await API.put(`/api/admin/users/${x.id}/nickname`, { nickname: v });
        UI.toast(`닉네임을 "${nx.nickname}"(으)로 바꿨습니다`);
        return nx;
      }
      if (a === 'stats') {
        if (!await confirmBox(`${name} 님의 전적을 초기화할까요?`, '화투와 트럼프의 모든 게임 승패가 0이 됩니다. 되돌릴 수 없습니다.')) return null;
        const nx = await API.post(`/api/admin/users/${x.id}/reset-stats`);
        UI.toast('전적을 초기화했습니다');
        return nx;
      }
      if (a === 'pw') {
        if (!await confirmBox(`${name} 님의 비밀번호를 초기화할까요?`, '지금 비밀번호는 더 이상 쓸 수 없고, 새 임시 비밀번호가 한 번만 표시됩니다.')) return null;
        const r = await API.post(`/api/admin/users/${x.id}/reset-password`);
        await UI.modal({
          title: '임시 비밀번호',
          body: `<p>${esc(name)} 님(${esc(x.username)})에게 아래 비밀번호를 알려 주세요. 로그인한 뒤 '비밀번호 변경'으로 바꾸라고 안내해 주세요.</p>
                 <p class="ad-pw"><code>${esc(r.password)}</code></p><p class="ad-help">이 창을 닫으면 다시 볼 수 없습니다.</p>`,
          buttons: [{ label: '확인', value: 1, primary: true }],
          onMount: box => {
            const code = box.querySelector('code');
            code.title = '눌러서 복사';
            code.onclick = () => navigator.clipboard && navigator.clipboard.writeText(r.password).then(() => UI.toast('복사했습니다'));
          },
        });
        return null;
      }
      if (a === 'ban') {
        const on = !x.banned;
        if (!await confirmBox(on ? `${name} 님을 정지할까요?` : `${name} 님의 정지를 풀까요?`,
          on ? '바로 접속이 끊기고 다시 로그인할 수 없습니다. 하던 판은 AI가 이어서 둡니다.' : '다시 로그인할 수 있게 됩니다.')) return null;
        const nx = await API.put(`/api/admin/users/${x.id}/banned`, { value: on });
        UI.toast(on ? '계정을 정지했습니다' : '정지를 풀었습니다');
        return nx;
      }
      if (a === 'dealer') {
        const on = !x.dealer;
        if (!await confirmBox(on ? `${name} 님에게 섯다 패 지정 권한을 줄까요?` : `${name} 님의 섯다 패 지정 권한을 뺄까요?`,
          on ? '다음 판부터 이 사람이 있는 섯다 방에서 판마다 패를 고르는 창이 이 사람에게만 뜹니다.' : '다음 판부터는 패가 무작위로 나갑니다.')) return null;
        const nx = await API.put(`/api/admin/users/${x.id}/dealer`, { value: on });
        UI.toast(on ? '패 지정 권한을 줬습니다' : '패 지정 권한을 뺐습니다');
        return nx;
      }
      if (a === 'admin') {
        const on = !x.admin;
        if (!await confirmBox(on ? `${name} 님을 관리자로 지정할까요?` : `${name} 님의 관리자 권한을 뺄까요?`,
          on ? '관리자는 이 페이지에서 다른 사람의 머니를 바꾸고 계정을 정지할 수 있습니다.' : '더 이상 관리자 페이지를 쓸 수 없습니다.')) return null;
        const nx = await API.put(`/api/admin/users/${x.id}/admin`, { value: on });
        UI.toast(on ? '관리자로 지정했습니다' : '관리자 권한을 뺐습니다');
        return nx;
      }
    } catch (e) { this.fail(e); }
    return null;
  },

  /* ───────── 방 · 매칭 ───────── */
  async loadRooms() {
    try {
      const r = await API.get('/api/admin/rooms');
      const q = $('#ad-queues');
      q.innerHTML = r.queues.length ? '' : '<p class="ad-empty">기다리는 사람이 없습니다</p>';
      r.queues.forEach(k => {
        const d = document.createElement('div');
        d.className = 'ad-queue';
        d.innerHTML = `<b>${esc(k.game)}</b>${k.code ? `<span class="tag">친구 방 ${esc(k.code)}</span>` : ''}<span>${fmt(k.stake)}냥 · ${k.size}인</span>
          <span class="ad-q-people">${k.people.map(p => `${esc(p.name)} <small>${p.waited}초</small>`).join(', ')}</span>`;
        q.append(d);
      });
      $('#ad-room-count').textContent = r.rooms.length ? `${r.rooms.length}개` : '';
      const box = $('#ad-rooms');
      box.innerHTML = r.rooms.length ? '' : '<p class="ad-empty">진행 중인 방이 없습니다</p>';
      r.rooms.forEach(room => {
        const d = document.createElement('article');
        d.className = 'ad-room';
        d.innerHTML = `
          <header><b>${esc(room.game)}</b>${room.code ? `<span class="tag">친구 방 ${esc(room.code)}</span>` : ''}<span>${fmt(room.stake)}냥</span><small>방 ${esc(room.id)} · ${fmtAgo(r.now - room.createdAt)} 전 시작</small></header>
          <ul>${room.seats.map(s => `
            <li class="${s.ai ? 'ai' : 'human'}${s.online ? '' : ' away'}">
              <span class="av">${s.avatar}</span>
              <span class="nm">${esc(s.name)}</span>
              <span class="tag ${s.ai ? '' : 't-on'}">${s.ai ? 'AI ' + esc(s.level) : s.left ? '나감 (AI 대신)' : s.online ? '사람' : '연결 끊김'}</span>
              <span class="m">${fmt(s.money)}</span>
            </li>`).join('')}</ul>
          ${room.msg ? `<p class="ad-room-msg">${esc(room.msg)}</p>` : ''}`;
        box.append(d);
      });
      this.drawDeals(r);
    } catch (e) { this.fail(e); }
  },

  /** 섯다 패 지정 기록 (서버 메모리의 최근 100건) */
  drawDeals(r) {
    const box = $('#ad-deals');
    if (!box) return;
    box.innerHTML = r.deals.length ? '' : '<p class="ad-empty">패를 지정한 판이 없습니다</p>';
    r.deals.forEach(dl => {
      const d = document.createElement('div');
      d.className = 'ad-deal';
      d.innerHTML = `<header><b>${esc(dl.dealer)}</b><span>${fmt(dl.stake)}냥 · 방 ${esc(dl.room)}</span><small>${new Date(dl.at).toLocaleString('ko-KR')}</small></header>
        <ul>${dl.seats.map(s => `<li><span class="nm">${esc(s.name)}${s.ai ? ' <small>AI</small>' : ''}</span><span class="cs"></span></li>`).join('')}</ul>`;
      d.querySelectorAll('.cs').forEach((el, i) => {
        el.textContent = dl.seats[i].cards.map(id => cardLabel(id)).join(' + ');
      });
      box.append(d);
    });
  },

  /* ───────── 공지 ───────── */
  async sendNotice() {
    const ta = $('#ad-notice-text');
    const text = ta.value.trim();
    if (!text) { UI.toast('공지 내용을 써 주세요'); return; }
    if (!await confirmBox('공지를 보낼까요?', `지금 접속한 모든 사람에게 보입니다.\n\n${text}`)) return;
    try {
      const r = await API.post('/api/admin/notice', { text });
      UI.toast(`${fmt(r.sent)}명에게 보냈습니다`);
      const log = $('#ad-notice-log');
      log.querySelector('.ad-empty')?.remove();
      const li = document.createElement('li');
      li.innerHTML = `<small>${new Date().toLocaleTimeString('ko-KR')} · ${fmt(r.sent)}명</small><p>${esc(text).replace(/\n/g, '<br>')}</p>`;
      log.prepend(li);
      ta.value = '';
      ta.oninput();
    } catch (e) { this.fail(e); }
  },
};

/* ───────── 도우미 ───────── */
/** 카드 번호 → "3월 광" 같은 이름 (cards.js 를 불러오지 않는 페이지라 여기서 직접) */
function cardLabel(id) {
  const m = Math.floor(id / 4) + 1, k = id % 4;
  const kinds = {
    1: ['광', '띠', '피', '피'], 2: ['열끗', '띠', '피', '피'], 3: ['광', '띠', '피', '피'], 4: ['열끗', '띠', '피', '피'],
    5: ['열끗', '띠', '피', '피'], 6: ['열끗', '띠', '피', '피'], 7: ['열끗', '띠', '피', '피'], 8: ['광', '열끗', '피', '피'],
    9: ['열끗', '띠', '피', '피'], 10: ['열끗', '띠', '피', '피'],
  };
  return `${m}월 ${(kinds[m] || [])[k] || ''}`.trim();
}

function tagsOf(x) {
  return [
    x.admin ? '<span class="tag t-admin">관리자</span>' : '',
    x.dealer ? '<span class="tag t-admin">패 지정</span>' : '',
    x.guest ? '<span class="tag">손님</span>' : '',
    x.banned ? '<span class="tag t-ban">정지</span>' : '',
    x.busy ? '<span class="tag t-on">게임 중</span>' : x.online ? '<span class="tag t-on">접속</span>' : '',
  ].join('');
}

function fmtBig(n) {
  if (n >= 1e12) return (n / 1e12).toFixed(1).replace(/\.0$/, '') + '조';
  if (n >= 1e8) return (n / 1e8).toFixed(1).replace(/\.0$/, '') + '억';
  if (n >= 1e4) return Math.round(n / 1e4).toLocaleString('ko-KR') + '만';
  return fmt(n);
}

function fmtUptime(s) {
  const d = Math.floor(s / 86400), h = Math.floor(s % 86400 / 3600), m = Math.floor(s % 3600 / 60);
  return d ? `${d}일 ${h}시간` : h ? `${h}시간 ${m}분` : `${m}분`;
}

function fmtAgo(ms) {
  const s = Math.max(0, Math.round(ms / 1000));
  return s < 60 ? `${s}초` : s < 3600 ? `${Math.floor(s / 60)}분` : `${Math.floor(s / 3600)}시간 ${Math.floor(s % 3600 / 60)}분`;
}

function fmtDate(iso, long = false) {
  if (!iso) return '-';
  const d = new Date(iso);
  return long ? d.toLocaleString('ko-KR', { dateStyle: 'medium', timeStyle: 'short' }) : d.toLocaleDateString('ko-KR', { year: '2-digit', month: '2-digit', day: '2-digit' });
}

function confirmBox(title, text) {
  return UI.modal({
    title, body: esc(text).replace(/\n/g, '<br>'),
    buttons: [{ label: '취소', value: false }, { label: '확인', value: true, primary: true }],
  });
}

/** 입력 한 칸짜리 창. 취소하면 null */
function ask(title, label, value = '', type = 'text', max = 0) {
  const f = document.createElement('form');
  f.className = 'adm-form';
  f.innerHTML = `<label>${esc(label)}<input type="${type}" value="${esc(value)}" ${type === 'number' ? 'step="1"' : ''} ${max ? `maxlength="${max}"` : ''}></label>`;
  return UI.modal({
    title, body: f, buttons: [{ label: '취소', value: null }, { label: '저장', value: 'ok', primary: true }],
    onMount: (box, close) => {
      const inp = f.querySelector('input');
      f.onsubmit = e => { e.preventDefault(); close('ok'); };
      setTimeout(() => { inp.focus(); inp.select(); }, 0);
    },
  }).then(v => (v === 'ok' ? f.querySelector('input').value : null));
}

document.addEventListener('DOMContentLoaded', () => Ad.init());
