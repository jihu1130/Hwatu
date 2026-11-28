'use strict';
/* 방 안 채팅: 자주 쓰는 말 · 이모티콘 · 직접 입력. 보낸 말은 그 사람 자리 위에 말풍선으로 뜬다 */
const Chat = {
  PHRASES: ['안녕하세요 👋', '잘 부탁드려요 🙏', '빨리 좀 해 주세요 ⏰', '나이스! 👍', '아깝다 😭', '운이 좋네요 🍀', '한 판 더? 🔥', '즐거웠어요 👋'],
  EMOJI: ['👍', '👏', '😂', '😭', '😡', '😎', '🤔', '🙏', '🔥', '💸'],
  MAX: 40,
  muted: localStorage.getItem('hw.chatMute') === '1',
  log: [],
  view: null,
  panel: null,
  bubbles: {},

  /** 게임 화면 윗줄에 효과음 · 채팅 버튼을 단다 */
  attach(view) {
    this.view = view;
    this.log = [];
    this.close();
    const box = view.root.querySelector('.tb-tools');
    if (!box) return;
    box.innerHTML = '';
    const btn = document.createElement('button');
    btn.type = 'button';
    btn.className = 'btn-ghost small chat-btn';
    btn.innerHTML = '💬<span class="sr">채팅</span><i class="chat-dot" hidden></i>';
    btn.title = '채팅';
    btn.setAttribute('aria-expanded', 'false');
    btn.onclick = () => (this.panel ? this.close() : this.open(btn));
    box.append(Sfx.button(), btn);
    this.btn = btn;
  },

  detach() {
    this.close();
    Object.values(this.bubbles).forEach(b => b.remove());
    this.bubbles = {};
    this.view = null;
    this.btn = null;
  },

  send(text) {
    text = String(text || '').trim();
    if (!text) return;
    Net.send({ t: 'chat', text: [...text].slice(0, this.MAX).join('') });
  },

  open(btn) {
    this.close();
    const p = document.createElement('div');
    p.className = 'chat-panel';
    p.setAttribute('role', 'dialog');
    p.setAttribute('aria-label', '채팅');
    p.innerHTML = `
      <div class="chat-log" aria-live="polite"></div>
      <div class="chat-quick">${this.PHRASES.map(t => `<button type="button" data-t="${esc(t)}">${esc(t)}</button>`).join('')}</div>
      <div class="chat-emo">${this.EMOJI.map(t => `<button type="button" data-t="${t}" aria-label="${t} 보내기">${t}</button>`).join('')}</div>
      <form class="chat-form">
        <label class="sr" for="chat-text">채팅 입력</label>
        <input id="chat-text" maxlength="${this.MAX}" autocomplete="off" placeholder="하고 싶은 말 (${this.MAX}자까지)">
        <button class="btn-primary small" type="submit">보내기</button>
      </form>
      <label class="chat-mute"><input type="checkbox" ${this.muted ? 'checked' : ''}> 다른 사람 채팅 숨기기</label>`;
    if (this.view && this.view.info.spectator) {
      p.querySelectorAll('.chat-quick, .chat-emo, .chat-form').forEach(e => e.remove());
      p.querySelector('.chat-log').insertAdjacentHTML('afterend', '<p class="chat-empty">관전 중에는 채팅을 볼 수만 있습니다</p>');
    }
    p.querySelectorAll('[data-t]').forEach(b => { b.onclick = () => { this.send(b.dataset.t); this.close(); }; });
    const input = p.querySelector('input#chat-text');
    const form = p.querySelector('form');
    if (form) form.addEventListener('submit', e => {
      e.preventDefault();
      this.send(input.value);
      input.value = '';
    });
    p.querySelector('.chat-mute input').onchange = e => {
      this.muted = e.target.checked;
      localStorage.setItem('hw.chatMute', this.muted ? '1' : '0');
    };
    p.addEventListener('keydown', e => { if (e.key === 'Escape') { this.close(); btn.focus(); } });
    document.body.append(p);
    this.panel = p;
    btn.setAttribute('aria-expanded', 'true');
    const dot = btn.querySelector('.chat-dot');
    if (dot) dot.hidden = true;
    this.drawLog();
    // 바깥을 누르면 닫는다
    setTimeout(() => {
      this.outside = e => { if (this.panel && !this.panel.contains(e.target) && !btn.contains(e.target)) this.close(); };
      document.addEventListener('pointerdown', this.outside);
    });
    if (input && window.matchMedia('(pointer: fine)').matches) input.focus();
  },

  close() {
    if (this.panel) this.panel.remove();
    this.panel = null;
    if (this.outside) document.removeEventListener('pointerdown', this.outside);
    this.outside = null;
    if (this.btn) this.btn.setAttribute('aria-expanded', 'false');
  },

  drawLog() {
    const box = this.panel && this.panel.querySelector('.chat-log');
    if (!box) return;
    box.innerHTML = this.log.length ? '' : '<p class="chat-empty">아직 채팅이 없습니다</p>';
    this.log.forEach(m => {
      const d = document.createElement('p');
      d.className = m.mine ? 'mine' : '';
      const b = document.createElement('b');
      b.textContent = m.name;
      d.append(b, document.createTextNode(' ' + m.text));
      box.append(d);
    });
    box.scrollTop = box.scrollHeight;
  },

  /** 서버에서 온 채팅 */
  onMessage(m) {
    const v = this.view;
    if (!v || !v.s) return;
    const mine = !v.s.spectator && m.seat === v.s.mySeat;
    if (this.muted && !mine) return;
    this.log.push({ name: m.name, text: m.text, mine });
    if (this.log.length > 40) this.log.shift();
    this.drawLog();
    if (!this.panel && !mine && this.btn) { const dot = this.btn.querySelector('.chat-dot'); if (dot) dot.hidden = false; }
    this.bubble(m.seat, m.text);
    if (!mine) Sfx.play('pop');
  },

  /** 자리 위에 말풍선 (화면이 다시 그려져도 남도록 문서 위에 따로 띄운다) */
  bubble(seat, text) {
    const v = this.view;
    const el = v && v.root.querySelector(`[data-seat="${seat}"]`);
    if (!el) return;
    if (this.bubbles[seat]) this.bubbles[seat].remove();
    const r = el.getBoundingClientRect();
    const b = document.createElement('div');
    b.className = 'chat-bubble';
    b.textContent = text;
    b.style.left = Math.min(window.innerWidth - 12, Math.max(12, r.left + r.width / 2)) + 'px';
    b.style.top = Math.max(8, r.top + 4) + 'px';
    document.body.append(b);
    this.bubbles[seat] = b;
    setTimeout(() => {
      b.classList.add('out');
      setTimeout(() => { b.remove(); if (this.bubbles[seat] === b) delete this.bubbles[seat]; }, 250);
    }, 3800);
  },
};
