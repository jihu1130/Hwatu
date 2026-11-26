'use strict';
/* 내 계정: 비밀번호 변경 */
const Account = {
  changePassword() {
    const f = document.createElement('form');
    f.className = 'adm-form';
    f.innerHTML = `
      <label>지금 비밀번호<input type="password" name="cur" autocomplete="current-password" maxlength="64"></label>
      <label>새 비밀번호 (4자 이상)<input type="password" name="next" autocomplete="new-password" maxlength="64"></label>
      <label>새 비밀번호 확인<input type="password" name="next2" autocomplete="new-password" maxlength="64"></label>
      <p class="auth-err" role="alert"></p>`;
    const err = f.querySelector('.auth-err');
    const submit = async close => {
      const v = n => f.elements[n].value;
      if (v('next') !== v('next2')) { err.textContent = '새 비밀번호가 서로 다릅니다.'; return; }
      try {
        await API.put('/api/me/password', { current: v('cur'), next: v('next') });
        close(true);
        UI.toast('비밀번호를 바꿨습니다');
      } catch (e) { err.textContent = e.message; }
    };
    UI.modal({
      title: '비밀번호 변경', body: f, buttons: [],
      onMount: (box, close) => {
        const foot = document.createElement('div');
        foot.className = 'modal-foot';
        foot.innerHTML = '<button type="button" class="btn-ghost">취소</button><button type="button" class="btn-primary">바꾸기</button>';
        foot.children[0].onclick = () => close(false);
        foot.children[1].onclick = () => submit(close);
        f.onsubmit = e => { e.preventDefault(); submit(close); };
        box.append(foot);
        setTimeout(() => f.elements.cur.focus(), 0);
      },
    });
  },
};
