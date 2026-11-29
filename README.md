# 🎴 화투방

친구들과 브라우저에서 즐기는 온라인 카드 게임입니다. 설치 없이 PC와 휴대폰에서 **맞고 · 3인 고스톱 · 섯다 · 블랙잭 · 바카라 · 홀덤**을 할 수 있습니다.

**▶ 바로 하기: https://화투.웹.한국**

![CI / CD](https://github.com/jihu1130/Hwatu/actions/workflows/ci.yml/badge.svg)

> 실제 돈이 오가지 않는 무료 게임입니다. 게임 머니는 현금으로 바꿀 수 없습니다.

## 게임

| 게임 | 인원 | 특징 |
|---|---|---|
| 맞고 | 2인 | 7점 스톱. 피박은 피 7장 이하. 뻑 · 쪽 · 따닥 · 쓸 · 흔들기 · 폭탄, 피박 · 광박 · 멍박 · 고박 |
| 고스톱 | 3인 | 3점 스톱. 피박은 피 5장 이하. 고박이면 다른 사람 몫까지 혼자 냄 |
| 섯다 | 2~5인 | 38광땡부터 망통까지. 땡잡이 · 암행어사 · 구사 · 무승부 재경기, 올인은 건 만큼만, 삥 · 쿼터 · 하프 · 따당 베팅 |
| 블랙잭 | 1~5인 | 딜러와 21 대결. 블랙잭 1.5배, 더블 · 스플릿 · 보험 |
| 바카라 | 1인 | 스피드 바카라. 저마다 자기 테이블에서 바로 시작. 플레이어 · 뱅커 0.95배 · 타이 8배 · 페어 11배, 지난 결과 그림장 |
| 홀덤 | 2~6인 | 노리밋, 사이드팟. 한 판 최대 빅 블라인드 100배 |

- 같은 게임 · 판돈 · 인원을 고른 사람끼리 매칭하고, 8초 안에 자리가 안 차면 AI(초보 · 중수 · 고수)가 채웁니다.
- 섯다와 트럼프 존의 AI는 머니가 판돈의 20배 아래로 떨어지면 나가고 새 AI가 들어옵니다.
- 패를 섞고 점수를 매기는 일은 모두 서버가 합니다. 브라우저에는 자기가 봐도 되는 패만 보냅니다.
- 시간이 지나거나 연결이 끊기면 AI가 대신 둡니다. 다시 접속하면 하던 판으로 돌아가고, 한 판 내내 끊겨 있으면 방에서 빠집니다.

## 기능

**게임 안**
- 고/스톱을 고를 때 이길 확률 예측. 남은 판을 400번 미리 돌려 보며, 상대 패는 모르는 채로 계산합니다.
- 국진을 열끗으로 쓸지 쌍피로 쓸지 선택
- 처음 바닥에 깔린 같은 월 3장을 먹어도 뻑 먹기와 똑같이 피를 가져옴
- 점수 · 배수 · 박을 하나씩 보여 주는 결과 연출, 다음 판 자동 시작
- 패 치는 소리와 뻑 · 쪽 · 따닥 · 쓸 · 폭탄 등 상황별 효과음
- 자리 위 말풍선 채팅과 이모티콘

**친구**
- 5자리 코드나 초대 링크로 들어가는 친구 방. 나는 점수, 박, 고박, AI 실력을 고를 수 있습니다.
- 친구 목록과 요청, 접속한 친구에게 바로 초대 보내기
- 진행 중인 친구 방 관전 (손패는 보이지 않음)

**머니와 기록**
- 시작 머니 100만 냥, 30만 냥 아래로 떨어지면 무료 충전
- 7일 주기 출석 보상 (10만 ~ 50만 냥)
- 머니가 많을수록 큰 판돈이 열림 (100냥 ~ 1,000만 냥)
- 최근 판 기록, 순위(머니 · 이번 주 수익 · 승률 · 한 판 최고)
- 업적 19개와 칭호, 프로필 꾸미기(아바타 · 테두리 · 소개)

**그 밖에**
- 휴대폰 화면 지원, 홈 화면에 앱으로 설치(PWA)
- 관리자 페이지: 현황, 사용자 관리, 방 · 매칭 현황, 공지, DB 백업

## 기술

| 구분 | 사용한 것 |
|---|---|
| 서버 | Java 21 (가상 스레드), Spring Boot 3.5, WebSocket, Spring Data JPA |
| DB | H2 (파일) |
| 화면 | HTML · CSS · JavaScript (프레임워크와 빌드 과정 없음), 효과음은 Web Audio |
| 배포 | GitHub Actions → Amazon ECR → EC2(Docker), nginx, Let's Encrypt |

## 실행

**JDK 21**만 있으면 됩니다. Gradle은 처음 실행할 때 자동으로 내려받습니다.

```bash
# Windows
.\gradlew.bat bootRun

# macOS / Linux
./gradlew bootRun
```

브라우저에서 http://localhost:8080 을 엽니다. 다른 사람과 하는 것을 혼자 시험하려면 http://localhost:8080 과 http://127.0.0.1:8080 을 각각 열어 서로 다른 계정으로 들어가면 됩니다.

### 관리자 계정

서버를 처음 켜면 `admin` 계정이 만들어집니다. 비밀번호를 정하지 않으면 임의로 만들어 서버 로그와 `data/admin-password.txt`에 적어 둡니다. 직접 정하려면 환경 변수를 주고 켭니다.

```bash
# Windows PowerShell
$env:HWATU_ADMIN_PASSWORD = "원하는비밀번호"; .\gradlew.bat bootRun

# macOS / Linux
HWATU_ADMIN_PASSWORD=원하는비밀번호 ./gradlew bootRun
```

로그인하면 로비에 **관리자** 버튼이 보입니다. `data/` 폴더와 `.env`는 저장소에 올리지 않습니다.

### 설정

| 설정 | 기본값 | 설명 |
|---|---|---|
| `PORT` (환경 변수) | `8080` | 서버 포트 |
| `HWATU_ADMIN_PASSWORD` (환경 변수) | 없음 | 관리자 비밀번호. 정하면 켤 때마다 이 값으로 맞춤 |
| `hwatu.admin.username` | `admin` | 관리자 아이디 |
| `hwatu.match.fill-delay-seconds` | `8` | 빈자리를 AI로 채우기까지 기다리는 시간(초) |
| `hwatu.backup.cron` | `0 30 4 * * *` | DB 백업 시각 (한국 시간) |
| `hwatu.backup.keep` | `14` | 남겨 둘 백업 개수 |
| `hwatu.backup.dir` | `data/backups` | 백업 폴더 |

### 테스트

```bash
./gradlew test
```

> Windows에서 프로젝트 경로에 한글이 있으면 `ClassNotFoundException`으로 테스트가 실패할 수 있습니다. 영문 경로로 옮겨 실행하세요. 서버 실행(`bootRun`)에는 영향이 없습니다.

## 폴더 구조

```
src/main/java/com/hwatubang/
├─ game/     게임 규칙과 방 (맞고·고스톱, 섯다, 블랙잭, 바카라, 홀덤, 점수, AI, 승률 예측, 판돈)
├─ match/    매칭 대기열, 친구 방, 관전
├─ ws/       WebSocket 연결과 메시지
├─ user/     계정, 로그인, 출석 보상, 관리자 API
├─ social/   프로필, 친구
├─ achv/     업적과 칭호
├─ record/   최근 판 기록과 순위
└─ ops/      DB 백업

src/main/resources/static/
├─ index.html, admin.html
├─ css/      화면 모양
├─ js/       로비, 게임 화면, 채팅, 효과음, 결과 연출 등
└─ img/      화투 그림 48장, 앱 아이콘

deploy/      서버 준비와 운영 스크립트, nginx 설정, compose 파일
docs/        배포 문서
```

### 게임이 진행되는 방식

1. 브라우저가 `/ws`로 WebSocket을 열고 JSON 메시지(`t`가 종류)를 주고받습니다.
2. `MatchService`가 사람을 모아 방(`Room`)을 만듭니다. 방마다 가상 스레드 하나가 판을 순서대로 진행합니다.
3. 사람 차례가 되면 서버가 `prompt`를 보내고 `act` 답을 기다립니다. 시간이 지나면 AI가 대신 둡니다.
4. 상태가 바뀔 때마다 사람마다 볼 수 있는 내용만 담아 `state`를 보냅니다.
5. 판이 끝나면 머니, 전적, 기록, 업적을 저장합니다.

메시지 종류는 [`GameSocketHandler`](src/main/java/com/hwatubang/ws/handler/GameSocketHandler.java)에 있습니다.

## 배포

`main`에 push하면 GitHub Actions가 테스트하고, Docker 이미지를 만들어 EC2에 배포한 뒤 사이트가 응답하는지 확인합니다. 다른 브랜치와 PR은 테스트만 합니다.

서버 구성, HTTPS, 백업과 복구 방법은 [docs/DEPLOY.md](docs/DEPLOY.md)에 있습니다.

## 출처

- 화투 그림: Spenĉjo, [Wikimedia Commons](https://commons.wikimedia.org/wiki/Category:SVG_Hwatu), [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/deed.ko). 자세한 내용은 [CREDITS.txt](src/main/resources/static/img/cards/CREDITS.txt)에 있습니다.
- 글꼴: Black Han Sans, Noto Sans KR (Google Fonts)
