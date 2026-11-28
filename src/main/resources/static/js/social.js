'use strict';
/* 프로필 꾸미기 · 프로필 카드 · 친구 목록 · 초대 */

/** 아바타 테두리 클래스 */
const frameCls = f => (f ? 'fr-' + f : '');
/** 테두리를 두른 아바타 HTML */
const avHtml = (avatar, frame, extra = '') => `<span class="av ${frameCls(frame)} ${extra}">${avatar}</span>`;
const STATUS = { off: '오프라인', lobby: '로비', wait: '매칭 중', game: '게임 중' };

/* ── 프로필 ── */
const Profile = {
  /** 내 프로필 꾸미기 */
  async edit() {
    let o;
    try { o = await API.get('/api/profile/options'); } catch (e) { UI.toast(e.message); return; }
    const me = App.me;
    const pick = { avatar: me.avatar, frame: me.frame || 'none', bio: me.bio || '' };
    const body = document.createElement('div');
    body.className = 'pf-edit';
    body.innerHTML = `
      <div class="pf-preview"></div>
      <h4>아바타</h4>
      <div class="pf-avatars"></div>
      <h4>테두리</h4>
      <div class="pf-frames"></div>
      <h4>소개 한마디</h4>
      <div class="pf-bio"><input maxlength="${o.bioMax}" placeholder="예) 고스톱은 쓰리고부터!" autocomplete="off"><small></small></div>
      <p class="note">🔒 잠긴 아바타·테두리는 업적을 얻으면 열립니다. 바꾼 모습은 다음 판부터 게임 자리에 보입니다.</p>`;
    const input = body.querySelector('.pf-bio input');
    input.value = pick.bio;
    const draw = () => {
      body.querySelector('.pf-preview').innerHTML = `${avHtml(pick.avatar, pick.frame === 'none' ? null : pick.frame, 'big')}
        <div><b>${esc(me.nickname)}</b>${me.title ? `<em class="my-title">${me.title.icon} ${esc(me.title.name)}</em>` : ''}<p>${esc(pick.bio) || '<span class="muted">소개가 없습니다</span>'}</p></div>`;
      body.querySelector('.pf-avatars').innerHTML = o.avatars.map(a => `<button type="button" class="pf-av ${a.v === pick.avatar ? 'on' : ''} ${a.open ? '' : 'lock'}"
          data-v="${a.v}" ${a.open ? '' : 'disabled'} title="${a.open ? '' : `업적 '${esc(a.need)}' 필요`}" aria-label="${a.open ? a.v : `잠김: 업적 ${esc(a.need)} 필요`}">${a.v}${a.open ? '' : '<i>🔒</i>'}</button>`).join('');
      body.querySelector('.pf-frames').innerHTML = o.frames.map(f => `<button type="button" class="pf-fr ${f.v === pick.frame ? 'on' : ''}" data-v="${f.v}"
          ${f.open ? '' : 'disabled'} title="${f.open ? '' : `업적 '${esc(f.need)}' 필요`}">${avHtml(pick.avatar, f.v === 'none' ? null : f.v)}<span>${esc(f.name)}${f.open ? '' : ' 🔒'}</span></button>`).join('');
      body.querySelector('.pf-bio small').textContent = `${[...input.value].length} / ${o.bioMax}`;
      body.querySelectorAll('.pf-av:not(.lock)').forEach(b => { b.onclick = () => { pick.avatar = b.dataset.v; draw(); }; });
      body.querySelectorAll('.pf-fr:not([disabled])').forEach(b => { b.onclick = () => { pick.frame = b.dataset.v; draw(); }; });
    };
    input.addEventListener('input', () => { pick.bio = input.value; draw(); });
    draw();
    const ok = await UI.modal({
      title: '🎨 프로필 꾸미기', body, cls: 'wide pf-modal',
      buttons: [{ label: '취소', value: false }, { label: '저장', value: true, primary: true }],
    });
    if (!ok) return;
    try {
      App.me = await API.put('/api/me/profile', { avatar: pick.avatar, frame: pick.frame, bio: pick.bio.trim() });
      App.updateMe();
      UI.toast('프로필을 저장했습니다');
    } catch (e) { UI.toast(e.message, 3000); }
  },

  /** 다른 사람(또는 나)의 프로필 카드 */
  async open(id) {
    if (!id) return;
    let p;
    try { p = await API.get(`/api/users/${id}/profile`); } catch (e) { UI.toast(e.message); return; }
    const rec = (name, s) => {
      const t = s.w + s.l;
      return `<tr><th>${name}</th><td>${s.w}승 ${s.l}패</td><td>${t ? Math.round(s.w / t * 100) + '%' : '-'}</td></tr>`;
    };
    const body = document.createElement('div');
    body.className = 'pf-card';
    const draw = () => {
      const act = {
        self: '<button type="button" class="btn-primary small" data-a="edit">🎨 꾸미기</button>',
        none: '<button type="button" class="btn-primary small" data-a="req">친구 요청</button>',
        sent: '<span class="muted">친구 요청을 보냈습니다</span> <button type="button" class="btn-ghost small" data-a="del">요청 취소</button>',
        received: '<button type="button" class="btn-primary small" data-a="ok">친구 수락</button> <button type="button" class="btn-ghost small" data-a="del">거절</button>',
        friend: '<span class="pf-friend">👫 친구</span> <button type="button" class="btn-ghost small" data-a="del">친구 끊기</button>',
      }[p.relation] || '';
      body.innerHTML = `
        <div class="pf-top">${avHtml(p.avatar, p.frame, 'big')}
          <div><b>${esc(p.nickname)}</b>${p.title ? `<em class="my-title">${esc(p.title)}</em>` : ''}
            <span class="pf-st st-${p.status}">${STATUS[p.status]}</span>
            <p>${p.bio ? esc(p.bio) : '<span class="muted">소개가 없습니다</span>'}</p></div></div>
        <table class="pf-rec">${rec('맞고', p.stats.matgo)}${rec('고스톱', p.stats.gostop)}${rec('섯다', p.stats.seotda)}</table>
        <p class="pf-meta">🏅 업적 ${p.achv} / ${p.achvTotal}${p.guest ? ' · 손님 계정' : ''}</p>
        <div class="pf-act">${act}</div>`;
      body.querySelectorAll('[data-a]').forEach(b => {
        b.onclick = async () => {
          try {
            if (b.dataset.a === 'edit') { UI.closeAll(); Profile.edit(); return; }
            if (b.dataset.a === 'req') { const r = await API.post('/api/friends', { userId: p.id }); p.relation = r.friend ? 'friend' : 'sent'; UI.toast(r.friend ? '친구가 되었습니다' : '친구 요청을 보냈습니다'); }
            if (b.dataset.a === 'ok') { await API.post(`/api/friends/${p.id}/accept`); p.relation = 'friend'; UI.toast('친구가 되었습니다'); }
            if (b.dataset.a === 'del') { await API.req('DELETE', `/api/friends/${p.id}`); p.relation = 'none'; }
            Friends.badge();
            draw();
          } catch (e) { UI.toast(e.message); }
        };
      });
    };
    draw();
    UI.modal({ title: '프로필', body, cls: 'pf-modal', buttons: [{ label: '닫기', value: 1, primary: true }] });
  },
};

/* ── 친구 ── */
const Friends = {
  /** 로비 친구 버튼의 받은 요청 수 */
  async badge() {
    const b = $('#friends-open');
    if (!b || !App.me) return;
    try {
      const f = await API.get('/api/friends');
      const n = f.incoming.length;
      const on = f.friends.filter(x => x.online).length;
      b.innerHTML = `👫 친구${on ? ` <small>${on}명 접속</small>` : ''}${n ? `<i class="badge">${n}</i>` : ''}`;
    } catch (e) { /* 무시 */ }
  },

  row(p, buttons) {
    return `<li><button type="button" class="fl-who" data-p="${p.id}">${avHtml(p.avatar, p.frame)}
      <span><b>${esc(p.nickname)}</b>${p.title ? `<em class="rk-t">${esc(p.title)}</em>` : ''}</span>
      <span class="pf-st st-${p.status}">${STATUS[p.status]}</span></button><span class="fl-act">${buttons}</span></li>`;
  },

  async open() {
    const body = document.createElement('div');
    body.className = 'fl';
    const load = async () => {
      let f;
      try { f = await API.get('/api/friends'); } catch (e) { UI.toast(e.message); return; }
      body.innerHTML = `
        ${f.incoming.length ? `<h4>받은 친구 요청</h4><ul class="fl-list">${f.incoming.map(p => this.row(p,
          `<button type="button" class="btn-primary small" data-ok="${p.id}">수락</button><button type="button" class="btn-ghost small" data-del="${p.id}">거절</button>`)).join('')}</ul>` : ''}
        <h4>친구 ${f.friends.length}명</h4>
        ${f.friends.length ? `<ul class="fl-list">${f.friends.map(p => this.row(p, '')).join('')}</ul>`
          : '<p class="muted">아직 친구가 없습니다. 아래에서 닉네임으로 찾거나, 게임에서 상대 프로필을 눌러 요청하세요.</p>'}
        ${f.outgoing.length ? `<h4>보낸 요청</h4><ul class="fl-list">${f.outgoing.map(p => this.row(p,
          `<button type="button" class="btn-ghost small" data-del="${p.id}">취소</button>`)).join('')}</ul>` : ''}
        <h4>친구 찾기</h4>
        <form class="fl-search"><label class="sr" for="fl-q">닉네임</label>
          <input id="fl-q" maxlength="10" placeholder="닉네임으로 찾기" autocomplete="off">
          <button type="submit" class="btn-primary small">찾기</button></form>
        <ul class="fl-list fl-found"></ul>
        <p class="note">친구 방에서 기다리는 동안 접속한 친구에게 바로 초대를 보낼 수 있습니다.</p>`;
      this.bind(body, load);
      body.querySelector('.fl-search').addEventListener('submit', async e => {
        e.preventDefault();
        const q = body.querySelector('#fl-q').value.trim();
        if (!q) return;
        const box = body.querySelector('.fl-found');
        try {
          const list = await API.get('/api/friends/search?q=' + encodeURIComponent(q));
          const btn = p => ({
            none: `<button type="button" class="btn-primary small" data-req="${p.id}">친구 요청</button>`,
            sent: '<span class="muted">요청 보냄</span>',
            received: `<button type="button" class="btn-primary small" data-ok="${p.id}">수락</button>`,
            friend: '<span class="pf-friend">친구</span>',
          }[p.relation] || '');
          box.innerHTML = list.length ? list.map(p => this.row(p, btn(p))).join('') : '<li class="muted">찾는 닉네임이 없습니다</li>';
          this.bind(box, load);
        } catch (err) { UI.toast(err.message); }
      });
      Friends.badge();
    };
    await load();
    UI.modal({ title: '👫 친구', body, cls: 'wide fl-modal', buttons: [{ label: '닫기', value: 1, primary: true }] });
  },

  /** 목록 안 버튼들 */
  bind(box, reload) {
    box.querySelectorAll('[data-p]').forEach(b => { b.onclick = () => Profile.open(+b.dataset.p); });
    box.querySelectorAll('[data-ok]').forEach(b => { b.onclick = async () => { try { await API.post(`/api/friends/${b.dataset.ok}/accept`); UI.toast('친구가 되었습니다'); reload(); } catch (e) { UI.toast(e.message); } }; });
    box.querySelectorAll('[data-del]').forEach(b => { b.onclick = async () => { try { await API.req('DELETE', `/api/friends/${b.dataset.del}`); reload(); } catch (e) { UI.toast(e.message); } }; });
    box.querySelectorAll('[data-req]').forEach(b => {
      b.onclick = async () => {
        try {
          const r = await API.post('/api/friends', { userId: +b.dataset.req });
          UI.toast(r.friend ? '친구가 되었습니다' : '친구 요청을 보냈습니다');
          reload();
        } catch (e) { UI.toast(e.message); }
      };
    });
  },

  /** 친구 방 대기 화면 안의 '친구 초대' 칸 */
  async invitePanel(box) {
    if (!box) return;
    let f;
    try { f = await API.get('/api/friends'); } catch (e) { return; }
    const on = f.friends.filter(p => p.online);
    box.innerHTML = `<div class="fi-head"><b>친구 초대</b><button type="button" class="btn-ghost small" data-r="1">새로고침</button></div>
      ${on.length ? `<ul class="fi-list">${on.map(p => `<li>${avHtml(p.avatar, p.frame)}<b>${esc(p.nickname)}</b>
        <span class="pf-st st-${p.status}">${STATUS[p.status]}</span>
        <button type="button" class="btn-primary small" data-inv="${p.id}" ${p.status === 'game' ? 'disabled title="게임 중"' : ''}>초대</button></li>`).join('')}</ul>`
        : `<p class="fi-empty">${f.friends.length ? '지금 접속한 친구가 없습니다' : '아직 친구가 없습니다. 로비의 👫 친구에서 추가하세요'}</p>`}`;
    box.querySelector('[data-r]').onclick = () => this.invitePanel(box);
    box.querySelectorAll('[data-inv]').forEach(b => {
      b.onclick = () => {
        if (Net.send({ t: 'invite', to: +b.dataset.inv })) { b.disabled = true; b.textContent = '보냄'; setTimeout(() => { b.disabled = false; b.textContent = '초대'; }, 5000); }
      };
    });
  },

  /** 서버 알림 연결 */
  bindNet() {
    Net.on('info', m => UI.toast(m.text));
    Net.on('friendReq', async m => {
      Sfx.play('pop');
      Friends.badge();
      if (App.view) { UI.toast(`${m.from.nickname} 님이 친구 요청을 보냈습니다`, 3000); return; }
      const v = await UI.modal({
        title: '👫 친구 요청', body: `<p class="pf-ask">${m.from.avatar} <b>${esc(m.from.nickname)}</b> 님이 친구 요청을 보냈습니다.</p>`,
        buttons: [{ label: '나중에', value: false }, { label: '수락', value: true, primary: true }],
      });
      if (v) { try { await API.post(`/api/friends/${m.from.id}/accept`); UI.toast('친구가 되었습니다'); Friends.badge(); } catch (e) { UI.toast(e.message); } }
    });
    Net.on('friendOk', m => { Sfx.play('pop'); UI.toast(`${m.from.nickname} 님과 친구가 되었습니다`, 3000); Friends.badge(); });
    Net.on('invite', async m => {
      Sfx.play('match');
      const what = `${GAME_TITLES[m.game]} · ${m.game === 'seotda' ? '기본 판돈' : '점당'} ${fmt(m.stake)}냥 · ${m.people}/${m.size}명`;
      if (App.view || Match.el) { UI.toast(`${m.from.nickname} 님이 친구 방(${GAME_TITLES[m.game]})에 초대했습니다 · 코드 ${m.code}`, 5000); return; }
      const v = await UI.modal({
        title: '📨 친구 방 초대',
        body: `<p class="pf-ask">${m.from.avatar} <b>${esc(m.from.nickname)}</b> 님이 친구 방에 초대했습니다.</p><p class="note">${what} · 코드 ${esc(m.code)}</p>`,
        buttons: [{ label: '거절', value: false }, { label: '들어가기', value: true, primary: true }],
      });
      if (v) Friend.join(m.code);
    });
  },
};
