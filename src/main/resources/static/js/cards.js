'use strict';
/* 화투 48장 데이터와 카드 그리기 */
const HW = (() => {
  const NAMES = ['', '송학', '매조', '벚꽃', '흑싸리', '난초', '모란', '홍싸리', '공산', '국화', '단풍', '오동', '비'];
  const PLANT = ['', '🌲', '🏵️', '🌸', '🌿', '💐', '🌹', '🍂', '⛰️', '🌼', '🍁', '🍃', '🌧️'];
  const COLOR = ['', '#2f6b3a', '#c2456b', '#d9738f', '#3a3a3a', '#6a4fa3', '#c0392b', '#b5543a', '#6b5b3e', '#c99512', '#c4501b', '#4b6b2a', '#3b5a8a'];
  // [월, 종류(G광 Y열끗 T띠 P피), 추가정보]
  const DEF = [
    [1, 'G', { icon: '🦢' }], [1, 'T', { tti: 'hong' }], [1, 'P'], [1, 'P'],
    [2, 'Y', { icon: '🐦', godori: true }], [2, 'T', { tti: 'hong' }], [2, 'P'], [2, 'P'],
    [3, 'G', { icon: '🎏' }], [3, 'T', { tti: 'hong' }], [3, 'P'], [3, 'P'],
    [4, 'Y', { icon: '🐦', godori: true }], [4, 'T', { tti: 'cho' }], [4, 'P'], [4, 'P'],
    [5, 'Y', { icon: '🌉' }], [5, 'T', { tti: 'cho' }], [5, 'P'], [5, 'P'],
    [6, 'Y', { icon: '🦋' }], [6, 'T', { tti: 'cheong' }], [6, 'P'], [6, 'P'],
    [7, 'Y', { icon: '🐗' }], [7, 'T', { tti: 'cho' }], [7, 'P'], [7, 'P'],
    [8, 'G', { icon: '🌕' }], [8, 'Y', { icon: '🦆', godori: true }], [8, 'P'], [8, 'P'],
    [9, 'Y', { icon: '🍶', gukjin: true }], [9, 'T', { tti: 'cheong' }], [9, 'P'], [9, 'P'],
    [10, 'Y', { icon: '🦌' }], [10, 'T', { tti: 'cheong' }], [10, 'P'], [10, 'P'],
    [11, 'G', { icon: '🦚' }], [11, 'P', { ssang: true }], [11, 'P'], [11, 'P'],
    [12, 'G', { icon: '☂️', bi: true }], [12, 'Y', { icon: '🕊️' }], [12, 'T', { tti: 'plain' }], [12, 'P', { ssang: true }],
  ];
  const CARDS = DEF.map(([m, t, x = {}], i) => Object.assign({ id: i, m, t, pv: t === 'P' ? (x.ssang ? 2 : 1) : 0 }, x));
  const TYPE = { G: '광', Y: '열끗', T: '띠', P: '피' };
  const TTI = { hong: ['홍단', '#c62828'], cheong: ['청단', '#1f5fbf'], cho: ['초단', '#c62828'], plain: ['', '#c62828'] };

  function label(c) {
    if (c.bomb) return '폭탄패';
    return `${c.m}월 ${NAMES[c.m]} ${c.ssang ? '쌍피' : TYPE[c.t]}`;
  }

  /* 그림 카드: img/cards/MM-K.svg (위키미디어 공용, Spenĉjo, CC BY-SA 4.0). 못 불러오면 직접 그린 카드로 */
  const src = c => `img/cards/${String(c.m).padStart(2, '0')}-${(c.id % 4) + 1}.svg`;
  function preload() { CARDS.forEach(c => { const im = new Image(); im.src = src(c); }); }

  function el(c, opt = {}) {
    const d = document.createElement('div');
    if (!c || opt.back) { d.className = 'card back'; return d; }
    d.dataset.id = c.id;
    if (c.bomb) {
      d.className = 'card bombc';
      d.innerHTML = '<span class="ci">💣</span><span class="cn">폭탄패</span>';
      d.title = '폭탄패: 내면 패를 뒤집기만 합니다';
      return d;
    }
    d.dataset.m = c.m;
    d.style.setProperty('--mc', COLOR[c.m]);
    d.title = label(c);
    d.className = `card img t-${c.t}`;
    d.innerHTML = `<img src="${src(c)}" alt="${label(c)}" draggable="false">${c.ssang ? '<span class="badge sp">쌍</span>' : ''}`;
    // 그림 파일을 못 불러올 때만 직접 그린 카드로 대신한다
    d.querySelector('img').onerror = () => { d.classList.remove('img'); drawFace(d, c); };
    return d;
  }

  function drawFace(d, c) {
    let html = `<span class="cm">${c.m}</span><span class="ci">${c.icon || PLANT[c.m]}</span>`;
    if (c.t === 'G') html += '<span class="badge gw">光</span>';
    if (c.t === 'Y') html += '<span class="badge yb">열</span>';
    if (c.t === 'T') { const [lab, col] = TTI[c.tti]; html += `<span class="rb" style="--rc:${col}">${lab}</span>`; }
    if (c.ssang) html += '<span class="badge sp">쌍</span>';
    html += `<span class="cn">${NAMES[c.m]}</span>`;
    d.innerHTML = html;
  }

  /** 서버가 보내는 카드 번호 → 카드. 100 이상은 폭탄패 */
  const byId = id => id >= 100 ? { id, bomb: true } : CARDS[id];

  return { CARDS, NAMES, PLANT, COLOR, TYPE, el, label, preload, byId };
})();
