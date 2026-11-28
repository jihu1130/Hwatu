/*
 * 화투방 서비스 워커: 휴대폰 홈 화면에 '앱으로 설치'할 수 있게 하는 최소한의 것.
 * 파일을 따로 저장(캐시)하지 않는다. 그래서 배포하면 바로 새 화면이 보인다.
 */
self.addEventListener('install', () => self.skipWaiting());
self.addEventListener('activate', e => e.waitUntil(self.clients.claim()));
