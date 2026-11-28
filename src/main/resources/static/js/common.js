'use strict';
/* 공용 도구: 모달, 효과, 서버 통신 */
const $ = (s, r = document) => r.querySelector(s);
const sleep = ms => new Promise(r => setTimeout(r, ms));
const fmt = n => Math.round(n).toLocaleString('ko-KR');
/** 큰 금액을 짧게: 5만, 1,000만, 1억 */
const won = n => n >= 1e8 && n % 1e8 === 0 ? fmt(n / 1e8) + '억' : n >= 1e4 && n % 1e4 === 0 ? fmt(n / 1e4) + '만' : fmt(n);
/** 자리에 보일 승률: AI는 승률, 사람은 이 게임 전적 */
const winRateText = p => p.ai ? `승률 ${p.winRate}%` : p.games ? `승률 ${p.winRate}% · ${fmt(p.games)}판` : '첫 판';
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

const UI = {
  open: new Set(),
  modal({ title, body, buttons = [], cls = '', onMount }) {
    return new Promise(res => {
      const back = document.createElement('div');
      back.className = 'modal-back';
      const box = document.createElement('div');
      box.className = 'modal ' + cls;
      box.setAttribute('role', 'dialog');
      if (title) { const h = document.createElement('h3'); h.textContent = title; box.append(h); }
      const b = document.createElement('div');
      b.className = 'modal-body';
      if (typeof body === 'string') b.innerHTML = body; else if (body) b.append(body);
      box.append(b);
      const close = v => { if (!back.isConnected) return; back.remove(); UI.open.delete(close); res(v); };
      UI.open.add(close);
      if (buttons.length) {
        const f = document.createElement('div');
        f.className = 'modal-foot';
        buttons.forEach(bt => {
          const e = document.createElement('button');
          e.className = bt.primary ? 'btn-primary' : 'btn-ghost';
          e.textContent = bt.label;
          e.onclick = () => close(bt.value);
          f.append(e);
        });
        box.append(f);
      }
      back.append(box);
      document.body.append(back);
      if (onMount) onMount(box, close);
      // 첫 버튼에 초점을 주되, 긴 창이 맨 아래로 내려가지 않게 한다 (휴대폰에서 제목이 가려짐)
      const pb = box.querySelector('.btn-primary');
      if (pb) pb.focus({ preventScroll: true });
      box.scrollTop = 0;
    });
  },
  /** 열린 모달을 모두 닫는다 (서버가 입력 시간을 끝냈을 때) */
  closeAll(v) { [...UI.open].forEach(c => c(v)); },
  toast(msg, ms = 2200) {
    const d = document.createElement('div');
    d.className = 'toast';
    d.textContent = msg;
    document.body.append(d);
    setTimeout(() => d.remove(), ms);
  },
  /** 큰 글자 연출. cards(카드 번호 배열)를 주면 그 화투패를 함께 보여준다 */
  fx(text, cls = '', cards = null) {
    return new Promise(res => {
      const d = document.createElement('div');
      d.className = 'fx ' + cls;
      d.textContent = text;
      let ms = 620;
      if (cards && cards.length && typeof HW !== 'undefined') {
        d.classList.add('with-cards');
        const row = document.createElement('div');
        row.className = 'fx-cards';
        cards.forEach(id => row.append(HW.el(HW.byId(id))));
        d.append(row);
        ms = 1350;
      }
      document.body.append(d);
      setTimeout(() => { d.classList.add('out'); setTimeout(() => { d.remove(); res(); }, 200); }, ms);
    });
  },
};

/* REST */
const API = {
  async req(method, url, body) {
    const r = await fetch(url, {
      method,
      headers: body ? { 'Content-Type': 'application/json' } : {},
      body: body ? JSON.stringify(body) : undefined,
      credentials: 'same-origin',
    });
    let data = null;
    try { data = await r.json(); } catch (e) { /* 본문 없음 */ }
    if (!r.ok) {
      const err = new Error((data && data.message) || `요청이 실패했습니다 (${r.status})`);
      err.status = r.status;
      throw err;
    }
    return data;
  },
  get: url => API.req('GET', url),
  post: (url, body) => API.req('POST', url, body || {}),
  put: (url, body) => API.req('PUT', url, body),
};

/* WebSocket: 끊기면 다시 붙는다 */
const Net = {
  ws: null,
  handlers: {},
  wanted: false,
  retry: 0,
  on(type, fn) { this.handlers[type] = fn; },
  connect() {
    this.wanted = true;
    if (this.ws && this.ws.readyState <= 1) return;
    const ws = new WebSocket(`${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/ws`);
    this.ws = ws;
    ws.onopen = () => { this.retry = 0; this.emit('open', {}); };
    ws.onmessage = e => {
      let m;
      try { m = JSON.parse(e.data); } catch (err) { return; }
      this.emit(m.t, m);
    };
    ws.onclose = () => {
      if (this.ws !== ws) return;
      this.emit('close', {});
      if (!this.wanted) return;
      const wait = Math.min(8000, 800 * 2 ** this.retry++);
      setTimeout(() => { if (this.wanted) this.connect(); }, wait);
    };
  },
  disconnect() {
    this.wanted = false;
    if (this.ws) this.ws.close();
    this.ws = null;
  },
  send(m) {
    if (this.ws && this.ws.readyState === 1) { this.ws.send(JSON.stringify(m)); return true; }
    UI.toast('서버와 연결이 끊겼습니다. 다시 연결하는 중입니다.');
    return false;
  },
  emit(t, m) { const h = this.handlers[t]; if (h) h(m); },
};
