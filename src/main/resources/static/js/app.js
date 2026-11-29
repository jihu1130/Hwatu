'use strict';
/* 로그인 · 로비 · 매칭 · 게임 화면 전환 */
const RULES_HTML = `
<h4>온라인 매칭</h4>
<p>같은 게임·판돈·인원을 고른 사람끼리 한 방에 들어갑니다. 8초 안에 자리가 다 차지 않으면 빈자리를 AI가 채웁니다.
패를 섞고 점수를 매기는 일은 모두 서버가 합니다. 차례에 시간이 지나거나 연결이 끊기면 AI가 대신 두고, 그 판의 손익은 그대로 반영됩니다.</p>
<h4>고스톱 점수</h4>
<table class="rt">
<tr><th>광</th><td>3장 3점 (비광이 끼면 2점) · 4장 4점 · 5장 15점</td></tr>
<tr><th>열끗</th><td>5장 1점, 1장마다 +1 · 고도리(2·4·8월 새) 5점</td></tr>
<tr><th>띠</th><td>5장 1점, 1장마다 +1 · 홍단 · 청단 · 초단 각 3점</td></tr>
<tr><th>피</th><td>10장 1점, 1장마다 +1 · 쌍피는 2장 · 9월 국진은 유리한 쪽(열끗/쌍피)으로 자동 계산</td></tr>
</table>
<h4>고스톱 족보</h4>
<ul class="jb">
<li><b>오광 15점</b><span class="jc" data-c="0,8,28,40,44"></span>광 5장</li>
<li><b>사광 4점</b><span class="jc" data-c="0,8,28,40"></span>광 4장</li>
<li><b>삼광 3점</b><span class="jc" data-c="0,8,28"></span>비광 없이 3장</li>
<li><b>비삼광 2점</b><span class="jc" data-c="0,8,44"></span>비광이 낀 3장</li>
<li><b>고도리 5점</b><span class="jc" data-c="4,12,29"></span>2·4·8월 새</li>
<li><b>홍단 3점</b><span class="jc" data-c="1,5,9"></span>1·2·3월 붉은 띠</li>
<li><b>청단 3점</b><span class="jc" data-c="21,33,37"></span>6·9·10월 푸른 띠</li>
<li><b>초단 3점</b><span class="jc" data-c="13,17,25"></span>4·5·7월 풀 띠</li>
</ul>
<h4>고와 스톱</h4>
<p>맞고(2인)는 7점, 고스톱(3인)은 3점부터 고/스톱을 고릅니다. 1고 +1점, 2고 +2점, 3고부터는 점수가 2배씩 늘어납니다.</p>
<h4>특수 상황</h4>
<ul>
<li><b>뻑</b>: 낸 패와 뒤집은 패가 같은 월이면 세 장이 바닥에 묶입니다. 나중에 먹으면 피 1장(자기 뻑은 2장)을 뺏습니다. 처음 바닥에 같은 월 3장이 깔려 있을 때 먹어도 똑같이 피를 뺏습니다. 한 판에 3뻑이면 바로 승리.</li>
<li><b>피 뺏기</b>: 일반 피부터 가져오고, 쌍피밖에 없으면 쌍피(쌍피로 쓰는 국진 포함)를 가져옵니다.</li>
<li><b>쪽 · 따닥 · 쓸</b>: 상대마다 피 1장씩 뺏습니다.</li>
<li><b>흔들기</b>: 같은 월 3장을 들고 있을 때 선언하면 점수 2배.</li>
<li><b>폭탄</b>: 같은 월 3장 + 바닥 1장. 4장을 모두 먹고 피 1장을 뺏으며 2배. 대신 폭탄패 2장을 받습니다.</li>
<li><b>총통</b>: 처음 받은 패에 같은 월 4장이면 바로 승리.</li>
<li><b>나가리</b>: 아무도 나지 못하면 같은 자리로 다음 판을 2배로 합니다.</li>
</ul>
<h4>박</h4>
<ul>
<li><b>피박</b>: 피로 점수가 났을 때 진 사람 피가 1~5장이면 2배.</li>
<li><b>광박</b>: 광으로 점수가 났을 때 진 사람 광이 0장이면 2배.</li>
<li><b>멍박</b>: 이긴 사람 열끗이 7장 이상이면 2배.</li>
<li><b>고박</b>: 고를 하고 진 사람이 2배를 냅니다. 3인에서는 다른 사람 몫까지 혼자 냅니다.</li>
</ul>
<h4>섯다 족보 (높은 순)</h4>
<ul class="jb">
<li><b>38광땡</b><span class="jc" data-c="8,28"></span>3월 광 + 8월 광</li>
<li><b>18광땡</b><span class="jc" data-c="0,28"></span>1월 광 + 8월 광</li>
<li><b>13광땡</b><span class="jc" data-c="0,8"></span>1월 광 + 3월 광</li>
<li><b>장땡</b><span class="jc" data-c="36,38"></span>10월 두 장. 9땡 → … → 1땡</li>
<li><b>알리</b><span class="jc" data-c="2,6"></span>1월 + 2월</li>
<li><b>독사</b><span class="jc" data-c="2,14"></span>1월 + 4월</li>
<li><b>구삥</b><span class="jc" data-c="2,34"></span>1월 + 9월</li>
<li><b>장삥</b><span class="jc" data-c="2,38"></span>1월 + 10월</li>
<li><b>장사</b><span class="jc" data-c="14,38"></span>4월 + 10월</li>
<li><b>세륙</b><span class="jc" data-c="14,22"></span>4월 + 6월</li>
<li><b>갑오 (9끗)</b><span class="jc" data-c="6,26"></span>합의 끝자리 9. 8끗 → … → 1끗</li>
<li><b>망통 (0끗)</b><span class="jc" data-c="6,30"></span>합의 끝자리 0</li>
</ul>
<h4>섯다 특수패</h4>
<ul class="jb">
<li><b>땡잡이</b><span class="jc" data-c="8,24"></span>3월 광 + 7월 열끗. 1땡~9땡을 이깁니다. 아니면 망통.</li>
<li><b>암행어사</b><span class="jc" data-c="12,24"></span>4월 열끗 + 7월 열끗. 13·18광땡을 이깁니다. 아니면 1끗.</li>
<li><b>구사</b><span class="jc" data-c="14,34"></span>4월 + 9월. 상대 최고 패가 알리 이하면 재경기.</li>
<li><b>멍텅구리구사</b><span class="jc" data-c="12,32"></span>4월 열끗 + 9월 열끗. 상대 최고 패가 장땡 이하면 재경기.</li>
</ul>
<h4>섯다 베팅</h4>
<p>한 장 받고 1차 베팅, 두 번째 장을 받고 2차 베팅 뒤 패를 공개합니다.
삥: 기본 판돈 · 쿼터: 판돈의 1/4 · 하프: 판돈의 1/2 · 따당: 앞 사람이 올린 금액의 2배 · 콜 · 체크 · 다이.
한 베팅 라운드에서 한 사람은 한 번만 올릴 수 있습니다. 방은 사람이 남아 있는 동안 5초 간격으로 판을 계속 돌립니다.</p>
<h4>친구 방 · 채팅</h4>
<ul>
<li><b>친구와 하기</b>: 방을 만들면 5자리 코드가 나옵니다. 친구가 코드나 초대 링크로 들어오면 같은 방에서 합니다. 방장이 시작하면 빈자리는 AI가 채웁니다.</li>
<li><b>채팅</b>: 게임 화면 위 💬 버튼으로 자주 쓰는 말 · 이모티콘 · 짧은 말(40자)을 보냅니다. 다른 사람 채팅은 숨길 수 있습니다.</li>
</ul>
<h4>판돈</h4>
<p>100 · 1,000 · 5,000 · 1만 냥은 누구나 고를 수 있습니다. 머니가 많아지면 더 큰 판돈이 열립니다:
5만(머니 500만) · 10만(1,000만) · 50만(5,000만) · 100만(1억) · 500만(5억) · 1,000만(10억).
친구 방은 방장만 열림 조건을 보고, 들어오는 친구는 그 판에 필요한 최소 머니(맞고·고스톱 판돈의 10배, 섯다 3배)만 있으면 됩니다.</p>
<h4>머니 받기</h4>
<ul>
<li><b>출석 보상</b>: 하루 한 번. 연속으로 받을수록 늘어나고 7일째는 50만 냥입니다.</li>
<li><b>무료 충전</b>: 머니가 30만 냥 아래로 떨어지면 100만 냥으로 채울 수 있습니다.</li>
</ul>`;

const TITLES = { matgo: '맞고', gostop: '고스톱', seotda: '섯다' };
const SIZES = { matgo: 2, gostop: 3 };

/* 매칭 대기 화면 */
const Match = {
  el: null,
  open(game, size) {
    this.close();
    const back = document.createElement('div');
    back.className = 'match-back';
    back.innerHTML = `<div class="match" role="dialog" aria-label="매칭">
      <div class="radar"><span></span><span></span><span></span><b>花</b></div>
      <h3 class="mtitle">${TITLES[game]} 상대를 찾는 중</h3>
      <div class="mtime">00:00</div>
      <div class="mslots"></div>
      <p class="mnote">다른 사람을 기다리는 중입니다</p>
      <button class="btn-ghost mcancel" id="match-cancel">매칭 취소</button></div>`;
    document.body.append(back);
    this.el = back;
    this.size = size;
    this.slots([App.meBrief()]);
    back.querySelector('.mcancel').onclick = () => { Net.send({ t: 'cancel' }); this.close(); };
  },
  slots(list) {
    if (!this.el) return;
    const box = this.el.querySelector('.mslots');
    box.innerHTML = '';
    for (let i = 0; i < this.size; i++) {
      const p = list[i];
      const d = document.createElement('div');
      if (!p) {
        d.className = 'mslot wait';
        d.innerHTML = '<span class="av">?</span><div class="pn"><b>검색 중…</b></div>';
      } else {
        d.className = 'mslot found';
        const tag = p.ai ? `<span class="lv lv-${p.level}">AI ${p.level}</span>` : '<span class="lv lv-human">사람</span>';
        d.innerHTML = `<span class="av">${p.avatar}</span><div class="pn"><b>${esc(p.name)} ${tag}</b><small>${fmt(p.money)}냥</small></div>
          <span class="meta">${p.ai ? `승률 ${p.winRate}%` : ''}</span>`;
      }
      box.append(d);
    }
  },
  update(q) {
    if (!this.el) return;
    this.size = q.size;
    this.slots(q.humans.map(h => Object.assign({ ai: false }, h)));
    this.el.querySelector('.mtime').textContent = `00:${String(Math.min(99, q.waited)).padStart(2, '0')}`;
    this.el.querySelector('.mnote').textContent = q.fillIn > 0
      ? `사람 ${q.humans.length}/${q.size}명 · ${q.fillIn}초 뒤 빈자리를 AI로 채웁니다`
      : '빈자리를 AI로 채우는 중입니다';
  },
  done(m) {
    if (!this.el) return Promise.resolve();
    this.slots(m.seats);
    this.el.querySelector('.match').classList.add('done');
    this.el.querySelector('.mtitle').textContent = '매칭 완료!';
    this.el.querySelector('.mcancel').hidden = true;
    const fs = this.el.querySelector('.fr-start');
    if (fs) fs.hidden = true;
    Sfx.play('match');
    const humans = m.seats.filter(s => !s.ai).length;
    this.el.querySelector('.mnote').textContent = humans > 1 ? `사람 ${humans}명이 함께합니다` : '이번 판은 AI와 겨룹니다';
    return sleep(1300).then(() => this.close());
  },
  close() { if (this.el) this.el.remove(); this.el = null; },
};

const App = {
  me: null,
  stake: +(localStorage.getItem('hw.stake') || 1000),
  sdCount: 4,
  aiLevel: localStorage.getItem('hw.ai') || '',
  view: null,
  lastQueue: null,
  authMode: 'login',

  async init() {
    // 초대 링크(?room=코드)로 들어왔으면 로그인 뒤 그 방으로 들어간다
    const room = new URLSearchParams(location.search).get('room');
    if (room) {
      this.pendingRoom = room.toUpperCase().replace(/[^A-Z0-9]/g, '').slice(0, 5);
      history.replaceState(null, '', location.pathname);
    }
    this.bindAuth();
    this.bindLobby();
    this.bindNet();
    try {
      this.me = await API.get('/api/me');
      this.enterLobby();
    } catch (e) {
      this.showAuth();
    }
  },

  meBrief() {
    return { name: this.me.nickname, avatar: this.me.avatar, money: this.me.money, ai: false };
  },

  show(id) {
    ['auth', 'lobby', 'game'].forEach(s => { $('#' + s).hidden = s !== id; });
    window.scrollTo(0, 0);
  },

  /* ---------- 로그인 ---------- */
  showAuth() {
    this.lastOpen = 0;
    Net.disconnect();
    this.show('auth');
    $('#f-user').focus();
  },

  bindAuth() {
    const tabs = $('.auth-tabs');
    tabs.querySelectorAll('button').forEach(b => {
      b.onclick = () => {
        this.authMode = b.dataset.v;
        tabs.querySelectorAll('button').forEach(x => { x.classList.toggle('on', x === b); x.setAttribute('aria-pressed', String(x === b)); });
        $('.signup-only').hidden = this.authMode !== 'signup';
        $('#auth-submit').textContent = this.authMode === 'signup' ? '가입하고 시작' : '로그인';
        $('#f-pass').autocomplete = this.authMode === 'signup' ? 'new-password' : 'current-password';
        $('#auth-err').textContent = '';
      };
    });
    $('#auth-form').addEventListener('submit', async e => {
      e.preventDefault();
      const body = { username: $('#f-user').value.trim(), password: $('#f-pass').value };
      if (this.authMode === 'signup') body.nickname = $('#f-nick').value.trim() || body.username;
      const btn = $('#auth-submit');
      btn.disabled = true;
      try {
        this.me = await API.post(this.authMode === 'signup' ? '/api/auth/signup' : '/api/auth/login', body);
        $('#f-pass').value = '';
        this.enterLobby();
      } catch (err) {
        $('#auth-err').textContent = err.message;
      } finally {
        btn.disabled = false;
      }
    });
    $('#guest').onclick = async () => {
      try {
        this.me = await API.post('/api/auth/guest');
        this.enterLobby();
      } catch (err) {
        $('#auth-err').textContent = err.message;
      }
    };
  },

  /* ---------- 로비 ---------- */
  enterLobby() {
    this.show('lobby');
    this.updateMe();
    Net.connect();
    this.refreshLobby();
    clearInterval(this.lobbyIv);
    this.lobbyIv = setInterval(() => { if (!$('#lobby').hidden) this.refreshLobby(); }, 15000);
  },

  async refreshLobby() {
    try {
      const l = await API.get('/api/lobby');
      $('#online-text').textContent = `접속 ${l.online}명 · 게임 중 ${l.playing}명 · 대기 ${l.waiting}명`;
      Rank.setMoney(l.ranking);
      Friends.badge();
    } catch (e) {
      if (e.status === 401) this.showAuth();
    }
  },

  /** 지금 머니로 열린 판돈 */
  openStakes() {
    const me = this.me;
    return (me && me.stakes ? me.stakes : []).filter(s => me.money >= s.unlock).map(s => s.stake);
  },

  /** 판돈 버튼: 열린 것 전부와 다음에 열릴 것 하나 (잠김) */
  drawStakes() {
    const me = this.me;
    if (!me || !me.stakes) return;
    const open = this.openStakes();
    // 머니가 줄어 고른 판돈이 닫혔으면 열린 것 중 가장 가까운 것으로
    if (!open.includes(this.stake)) this.stake = open.filter(s => s <= this.stake).pop() || open[0] || 1000;
    if (this.lastOpen && open.length > this.lastOpen) {
      const fresh = open.slice(this.lastOpen).map(s => won(s)).join(' · ');
      UI.toast(`🎉 새 판돈이 열렸습니다: ${fresh}냥`, 3500);
      Sfx.play('coin');
    }
    this.lastOpen = open.length;
    const next = me.stakes.find(s => me.money < s.unlock);
    const box = $('#stake');
    box.innerHTML = '';
    open.forEach(s => {
      const b = document.createElement('button');
      b.type = 'button';
      b.dataset.v = s;
      b.textContent = won(s);
      const on = s === this.stake;
      b.classList.toggle('on', on);
      b.setAttribute('aria-pressed', String(on));
      b.onclick = () => { this.stake = s; localStorage.setItem('hw.stake', s); this.drawStakes(); };
      box.append(b);
    });
    if (next) {
      const b = document.createElement('button');
      b.type = 'button';
      b.className = 'lock';
      b.textContent = `🔒 ${won(next.stake)}`;
      b.title = `머니 ${won(next.unlock)}냥 이상이면 열립니다`;
      b.setAttribute('aria-label', `판돈 ${won(next.stake)}냥, 머니 ${won(next.unlock)}냥 이상이면 열림`);
      b.onclick = () => UI.toast(`판돈 ${won(next.stake)}냥은 머니가 ${won(next.unlock)}냥 이상이면 열립니다`, 3000);
      box.append(b);
    }
    const sel = box.querySelector('.on');
    if (sel) sel.scrollIntoView({ block: 'nearest', inline: 'nearest' });
  },

  updateMe() {
    const me = this.me;
    if (!me) return;
    this.drawStakes();
    $('#nick').value = me.nickname;
    $('#my-av').textContent = me.avatar;
    $('#my-av').className = `av av-btn ${frameCls(me.frame)}`;
    $('#money').textContent = fmt(me.money);
    const low = me.money < 300000;
    $('#refill').disabled = !low;
    $('#refill').title = low ? '1,000,000냥으로 충전' : '30만 냥 미만일 때 충전할 수 있습니다';
    $('#logout').textContent = me.guest ? '나가기' : '로그아웃';
    $('#admin-open').hidden = !me.admin;
    Daily.paint(me);
    const t = $('#my-title');
    t.hidden = !me.title;
    t.textContent = me.title ? `${me.title.icon} ${me.title.name}` : '';
    $('#pw-open').hidden = me.guest;
    ['matgo', 'gostop', 'seotda'].forEach(k => {
      const s = me.stats[k];
      const tot = s.w + s.l;
      $(`#rec-${k}`).textContent = tot ? `내 전적 ${s.w}승 ${s.l}패 · 승률 ${Math.round(s.w / tot * 100)}%` : '아직 전적이 없습니다';
    });
  },

  seg(sel, onPick) {
    const box = $(sel);
    box.querySelectorAll('button').forEach(b => {
      b.onclick = () => {
        box.querySelectorAll('button').forEach(x => { x.classList.remove('on'); x.setAttribute('aria-pressed', 'false'); });
        b.classList.add('on');
        b.setAttribute('aria-pressed', 'true');
        onPick(b.dataset.v);
      };
    });
  },

  bindLobby() {
    // 판돈 버튼은 머니에 따라 updateMe → drawStakes 에서 그린다
    this.seg('#sd-count', v => { this.sdCount = +v; });
    this.seg('#ai-level', v => { this.aiLevel = v; localStorage.setItem('hw.ai', v); });
    document.querySelectorAll('#ai-level button').forEach(b => {
      const on = b.dataset.v === this.aiLevel;
      b.classList.toggle('on', on);
      b.setAttribute('aria-pressed', String(on));
    });
    HW.preload();
    this.drawArt();
    document.querySelectorAll('[data-start]').forEach(b => { b.onclick = () => this.queue(b.dataset.start); });
    $('#nick').addEventListener('change', async () => {
      try { this.me = await API.put('/api/me', { nickname: $('#nick').value }); UI.toast('닉네임을 바꿨습니다'); }
      catch (e) { UI.toast(e.message); }
      this.updateMe();
    });
    $('#refill').onclick = async () => {
      try { this.me = await API.post('/api/me/refill'); UI.toast('1,000,000냥으로 충전했습니다'); this.updateMe(); }
      catch (e) { UI.toast(e.message); }
    };
    $('#logout').onclick = async () => {
      if (this.me.guest) {
        const ok = await UI.modal({
          title: '손님 계정에서 나갈까요?',
          body: '손님 계정은 나가면 다시 들어올 수 없습니다. 머니와 전적을 지키려면 회원가입을 하세요.',
          buttons: [{ label: '취소', value: false }, { label: '나가기', value: true, primary: true }],
        });
        if (!ok) return;
      }
      await API.post('/api/auth/logout').catch(() => {});
      this.me = null;
      this.showAuth();
    };
    $('#admin-open').onclick = () => { location.href = 'admin.html'; };
    $('#daily-open').onclick = () => Daily.open();
    $('#history-open').onclick = () => History.open();
    $('#achv-open').onclick = () => Achv.open();
    $('#friends-open').onclick = () => Friends.open();
    $('#my-av').onclick = () => Profile.edit();
    Rank.bind();
    if ('serviceWorker' in navigator && location.protocol === 'https:') navigator.serviceWorker.register('sw.js').catch(() => {});
    $('#friend-open').onclick = () => Friend.open();
    $('#lobby-sound').append(Sfx.button());
    $('#pw-open').onclick = () => Account.changePassword();
    $('#rules').onclick = () => UI.modal({
      title: '게임 규칙 · 족보', body: RULES_HTML, cls: 'wide', buttons: [{ label: '닫기', value: 1, primary: true }],
      onMount: box => box.querySelectorAll('[data-c]').forEach(s => s.dataset.c.split(',').forEach(id => s.append(HW.el(HW.byId(+id))))),
    });
  },

  drawArt() {
    const art = { matgo: [0, 8, 28], gostop: [4, 12, 29], seotda: [8, 28, 24] };
    Object.entries(art).forEach(([k, ids]) => {
      const box = $(`#art-${k}`);
      box.innerHTML = '';
      ids.forEach(id => box.append(HW.el(HW.CARDS[id])));
    });
  },

  queue(game, stake = this.stake, size = game === 'seotda' ? this.sdCount : SIZES[game]) {
    this.lastQueue = { game, stake, size };
    if (!Net.send({ t: 'queue', game, stake, size, ai: this.aiLevel || null })) return;
    Match.open(game, size);
  },

  requeue() {
    this.closeGame();
    this.show('lobby');
    const q = this.lastQueue;
    if (q && q.code) Friend.join(q.code);
    else if (q) this.queue(q.game, q.stake, q.size);
  },

  /* ---------- 게임 ---------- */
  async openGame(m) {
    if (m.spectator) { Match.close(); UI.closeAll(); }
    else if (!m.reconnect) await Match.done(m);
    else Match.close();
    this.closeGame();
    if (m.spectator) { /* 관전: 다시 하기 대상이 아님 */ }
    else if (m.code) this.lastQueue = { code: m.code, game: m.game };
    else if (!this.lastQueue || this.lastQueue.code) this.lastQueue = { game: m.game, stake: m.stake, size: m.seats.length };
    this.show('game');
    const root = $('#game');
    this.view = m.game === 'seotda' ? new SeotdaView(root, m, this) : new GoStopView(root, m, this);
    if (this.pendingState) { this.view.onState(this.pendingState); this.pendingState = null; }
  },

  closeGame() {
    if (this.view) this.view.destroy();
    this.view = null;
    $('#game').innerHTML = '';
  },

  async leaveRoom(ask) {
    if (this.view && this.view.info.spectator) ask = false;
    if (ask) {
      const s = this.view && this.view.s;
      const over = s && s.over && s.game !== 'seotda';
      if (!over) {
        const ok = await UI.modal({
          title: '방에서 나갈까요?',
          body: '판이 끝나기 전에 나가면 남은 판은 AI가 대신 둡니다. 이번 판의 손익은 그대로 반영됩니다.',
          buttons: [{ label: '계속하기', value: false }, { label: '나가기', value: true, primary: true }],
        });
        if (!ok) return;
      }
    }
    Net.send({ t: 'leave' });
    this.closeGame();
    this.enterLobby();
    try { this.me = await API.get('/api/me'); this.updateMe(); } catch (e) { /* 무시 */ }
  },

  bindNet() {
    Net.on('open', () => {
      $('#net-dot').className = 'dot on';
      $('#net-text').textContent = '서버에 연결됨';
      if (!$('#lobby').hidden) setTimeout(() => this.refreshLobby(), 300);
    });
    Net.on('close', () => { $('#net-dot').className = 'dot'; $('#net-text').textContent = '연결이 끊겨 다시 연결하는 중…'; Match.close(); });
    Net.on('hello', m => {
      this.me = m.me;
      this.updateMe();
      // 다시 접속했는데 하던 방이 없어졌다 (오래 끊겨서 빠졌거나 그 사이 끝남). 맞고·고스톱 결과 창은 그대로 둔다
      const v = this.view;
      if (m.inRoom === false && v && !(v instanceof GoStopView && v.s && v.s.over)) {
        this.closeGame();
        this.enterLobby();
        UI.modal({
          title: '방에서 나왔습니다',
          body: v.info.spectator ? '연결이 끊긴 동안 관전하던 방에서 나왔습니다.'
            : '연결이 끊긴 채로 한 판이 지나서 방에서 빠졌습니다. 그 판까지의 손익은 반영되었습니다.',
          buttons: [{ label: '확인', value: 1, primary: true }],
        });
        return;
      }
      if (this.pendingRoom && !this.view) { Friend.join(this.pendingRoom); this.pendingRoom = null; }
      else Daily.maybeAsk(this.me);
    });
    Net.on('queue', m => Match.update(m));
    Friends.bindNet();
    Net.on('friend', m => Friend.show(m));
    Net.on('chat', m => Chat.onMessage(m));
    Net.on('achv', m => Achv.notify(m.items));
    Net.on('watchEnd', m => {
      // 관전하던 방이 닫혔다. 결과 창을 보고 있으면 그대로 두고, 아니면 로비로
      if (!this.view || !this.view.info.spectator || document.querySelector('.ss-modal')) return;
      // 맞고·고스톱은 판이 끝나면 바로 방이 닫힌다. 곧 뜰 결과 창을 보도록 그대로 둔다
      if (this.view instanceof GoStopView && this.view.s && this.view.s.over) return;
      this.leaveRoom(false);
      UI.toast(m.text, 3000);
    });
    Net.on('notice', m => Sfx.play('turn') || UI.modal({ title: '📢 공지', body: esc(m.text).replace(/\n/g, '<br>'), buttons: [{ label: '확인', value: 1, primary: true }] }));
    Net.on('matched', m => this.openGame(m));
    Net.on('state', m => { if (this.view) this.view.onState(m.s); else this.pendingState = m.s; });
    Net.on('prompt', m => this.view && this.view.onPrompt(m));
    Net.on('promptEnd', m => this.view && this.view.onPromptEnd(m));
    Net.on('fx', m => this.view && this.view.onFx(m));
    Net.on('result', m => this.view && this.view.onResult(m));
    Net.on('money', m => { if (this.me) { this.me.money = m.money; this.updateMe(); } });
    Net.on('kicked', async m => {
      this.closeGame();
      this.enterLobby();
      await UI.modal({ title: '방에서 나왔습니다', body: esc(m.text), buttons: [{ label: '확인', value: 1, primary: true }] });
    });
    Net.on('error', m => {
      if (m.queue) Match.close();
      if (m.fatal) {
        Net.wanted = false;
        if (m.banned) {
          // 정지: 하던 화면을 닫고 로그인 화면으로
          this.closeGame();
          Match.close();
          UI.closeAll();
          this.me = null;
          this.showAuth();
          UI.modal({ title: '계정 정지', body: esc(m.text), buttons: [{ label: '확인', value: 1, primary: true }] });
          return;
        }
        UI.modal({ title: '연결 종료', body: esc(m.text), buttons: [{ label: '확인', value: 1, primary: true }] });
        return;
      }
      UI.toast(m.text, 3000);
    });
  },
};

document.addEventListener('DOMContentLoaded', () => App.init());
