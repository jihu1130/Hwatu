# 화투방 배포 (GitHub Actions → AWS)

**주소: https://화투.웹.한국/** (퓨니코드 `xn--v27b19e.xn--yq5b.xn--3e0b707e`)

`main`에 push하면 자동으로 테스트하고, 이미지를 만들어 EC2에 배포합니다.
다른 브랜치 push와 PR은 테스트만 합니다.

```
git push main ─▶ GitHub Actions
                  ├ build : ./gradlew build (테스트 포함)
                  └ deploy: OIDC로 임시 AWS 권한
                            → Docker 이미지 → ECR (태그: 커밋 SHA, latest)
                            → SSM으로 EC2에 compose 파일 내려받기 + pull + up -d
                            → https://화투.웹.한국/actuator/health 가 200 인지 확인

사용자 ─https─▶ EC2 nginx(443, Let's Encrypt) ─▶ 127.0.0.1:8080 Spring Boot (Docker, host 네트워크)
        (http, www, IP 로 들어오면 https://화투.웹.한국 으로 이동)
                                   └ /opt/hwatu/data  (H2 DB, 관리자 비밀번호 파일)
```

원칙: SSH(22) 안 열고 SSM만 씀 · 액세스 키를 서버/GitHub에 두지 않음 · 권한은 리소스 하나씩만.

## AWS 리소스 (서울 리전, 계정 938436186735)

| 종류 | 이름 / ID | 비고 |
|---|---|---|
| EC2 | `i-080a534807866ac34` (`hwatu-server`) | Amazon Linux 2023, t3.small, gp3 16GB, 스왑 1GB |
| Elastic IP | `43.201.88.36` (`eipalloc-02549031486ff59b5`, `hwatu-eip`) | 고정 IP. 도메인 A 레코드를 여기로 |
| 보안 그룹 | `hwatu-sg` (`sg-06c0111a4f0395534`) | 인바운드 80, 443만 |
| EC2 역할 | `hwatu-ec2-ssm-role` / 프로필 `hwatu-ec2-ssm-profile` | SSM 접속 + ECR pull(인라인 `hwatu-ecr-pull`) |
| ECR | `938436186735.dkr.ecr.ap-northeast-2.amazonaws.com/hwatu` | 최근 이미지 10개만 보관 |
| GitHub 배포 역할 | `hwatu-github-actions-deploy` | `jihu1130/Hwatu` main 브랜치만 assume 가능 |
| OIDC 공급자 | `token.actions.githubusercontent.com` | 계정 공용 (webschool과 같이 씀) |

## 저장소 파일

| 파일 | 하는 일 |
|---|---|
| `.github/workflows/ci.yml` | 테스트 + 배포 |
| `Dockerfile` | 멀티 스테이지 빌드, uid 10001 사용자로 실행 |
| `deploy/docker-compose.prod.yml` | 서버 compose 파일. **배포할 때마다 서버에 자동으로 덮어씀** |
| `deploy/nginx-hwatu.conf` | nginx 설정 (WebSocket `/ws` 포함). 바꾸면 서버에 직접 반영해야 함 |
| `deploy/setup-server.sh` | 새 서버 준비 (docker, compose, nginx, cron, 스왑, 폴더) |
| `deploy/setup-https.sh` | certbot 설치, 인증서 발급, nginx 설정 교체, 자동 갱신 등록 |

## 자주 쓰는 명령

```bash
# 서버 켜기 / 끄기 / 상태와 IP
aws ec2 start-instances --instance-ids i-080a534807866ac34
aws ec2 stop-instances  --instance-ids i-080a534807866ac34
aws ec2 describe-instances --instance-ids i-080a534807866ac34 \
  --query 'Reservations[0].Instances[0].[State.Name,PublicIpAddress]' --output text

# 서버 접속 (SSH 대신)
aws ssm start-session --target i-080a534807866ac34

# 서버 안에서
sudo docker-compose -f /opt/hwatu/docker-compose.prod.yml ps
sudo docker-compose -f /opt/hwatu/docker-compose.prod.yml logs --since 10m app
sudo cat /opt/hwatu/data/admin-password.txt     # 처음 만들어진 관리자 비밀번호
```

서버를 끈 상태로 push하면 배포 단계는 건너뜁니다(실패 아님).
켠 뒤 GitHub → Actions → **CI / CD** → **Run workflow**로 다시 배포하면 됩니다.

## 관리자 계정

- 아이디 `admin`. 비밀번호는 서버에만 있는 `/opt/hwatu/.env`(root, 600)의 `HWATU_ADMIN_PASSWORD` 값입니다.
  저장소는 공개라서 비밀번호를 저장소에 넣지 않습니다.
- 서버(컨테이너)가 켜질 때마다 admin 비밀번호를 이 값으로 다시 맞춥니다.
  그래서 화면의 **비밀번호 변경**으로 바꿔도 다음 배포·재시작 때 `.env` 값으로 돌아갑니다.
  **비밀번호를 바꾸려면 `.env`를 고치고 컨테이너를 다시 만드세요:**
  ```bash
  sudo vi /opt/hwatu/.env          # HWATU_ADMIN_PASSWORD=새비밀번호
  sudo docker-compose -f /opt/hwatu/docker-compose.prod.yml up -d --force-recreate
  ```
- `.env`를 지우면 비밀번호를 더 이상 덮어쓰지 않고, 그 뒤로는 화면에서 바꾼 비밀번호가 유지됩니다.

## 주의할 점

- **고정 IP**: Elastic IP `43.201.88.36`을 붙여서 서버를 껐다 켜도 주소가 그대로입니다.
  서버를 꺼 두는 동안에도 Elastic IP 요금(시간당 약 $0.005)이 나옵니다. 서버를 완전히 내릴 때는 반납하세요
  (`aws ec2 release-address --allocation-id eipalloc-02549031486ff59b5`).
- **데이터**: 게임 머니·계정·기록은 서버 디스크의 `/opt/hwatu/data`(H2 파일)에 있습니다. 백업은 아래 'DB 백업'을 보세요.
- **로그인 쿠키는 https 전용**: compose에서 `SERVER_SERVLET_SESSION_COOKIE_SECURE=true`. 내 PC(http://localhost)에서는 영향 없음.

## DB 백업

두 겹으로 합니다.

1. **앱이 뜨는 DB zip** (자동): 매일 새벽 4시 30분(한국 시간) `/opt/hwatu/data/backups/hwatubang-날짜-시각.zip`, 최근 14개 보관.
   관리자 페이지 대시보드의 'DB 백업'에서 목록을 보고 '지금 백업'으로 바로 뜰 수 있습니다.
   설정: `hwatu.backup.cron`, `hwatu.backup.keep`, `hwatu.backup.dir`.
   같은 디스크 안에 있으므로 실수로 지우거나 DB가 깨졌을 때 되살리는 용도입니다.
2. **디스크 스냅샷** (AWS, 한 번 설정): `bash deploy/setup-snapshots.sh` 를 내 PC에서 실행하면
   매일 새벽 5시에 서버 디스크 전체를 스냅샷으로 찍고 7개를 남깁니다. 서버가 통째로 망가졌을 때 대비입니다.
   확인: `aws dlm get-lifecycle-policies --region ap-northeast-2`, 스냅샷: `aws ec2 describe-snapshots --owner-ids self --filters Name=tag:app,Values=hwatu`

**zip에서 되살리기** (서버 안에서, 게임이 잠시 멈춥니다):

```bash
cd /opt/hwatu && sudo docker-compose -f docker-compose.prod.yml stop
sudo cp data/hwatubang.mv.db data/hwatubang.mv.db.before-restore
sudo python3 -m zipfile -e data/backups/hwatubang-YYYYMMDD-HHMMSS.zip data/
sudo chown 10001:10001 data/hwatubang.mv.db
sudo docker-compose -f docker-compose.prod.yml start
```

## 도메인 · HTTPS

- 도메인: 내도메인.한국 `화투.웹.한국`. IP연결(A) 두 개 — 빈칸과 `www` 모두 `43.201.88.36`. AAAA는 쓰지 않음(서버에 IPv6 없음).
- 인증서: Let's Encrypt, `화투.웹.한국` + `www.화투.웹.한국`. 이메일 없이 등록해서 만료 안내 메일은 오지 않음.
- 자동 갱신: `/etc/cron.d/certbot-renew` 가 하루 두 번(03:17, 15:17) `certbot renew` → 갱신되면 nginx reload.
  기록은 `/var/log/certbot-renew.log`.
- certbot 은 `/opt/certbot` 가상환경에 설치 (AL2023 기본 저장소에 없음).
- 새 서버에 다시 만들 때: `deploy/setup-server.sh` → 도메인 A 레코드 변경 → `deploy/setup-https.sh`.
- nginx 설정(`deploy/nginx-hwatu.conf`)을 바꾸면 배포로 반영되지 않습니다. 서버에서
  `sudo curl -fsSL https://raw.githubusercontent.com/jihu1130/Hwatu/main/deploy/nginx-hwatu.conf -o /etc/nginx/conf.d/hwatu.conf && sudo nginx -t && sudo systemctl reload nginx`
- 인증서 상태 확인: `sudo certbot certificates`

## 처음부터 다시 만들 때 순서

`aws.md`(webschool 정리 문서)의 1~6단계와 같습니다. 다른 점만:
- DB는 MySQL 대신 H2 파일 → compose에 db 서비스 없음, `/opt/hwatu/data`를 uid 10001 소유로
- 서버 준비는 `deploy/setup-server.sh` 하나로 (SSM `send-command`로 실행)
- compose 파일은 배포 때 raw.githubusercontent.com 에서 커밋 그대로 받아 씀 (저장소가 public이라 가능)
- GitHub 신뢰 정책 `sub`에는 `repo:jihu1130/Hwatu:ref:refs/heads/main` 과
  `repo:jihu1130@163612182/Hwatu@1473155837:ref:refs/heads/main` 두 형식을 모두 넣었음

## 지울 때 (요금 나오는 것)

EC2 종료(terminate) → Elastic IP 반납 → ECR `hwatu` 이미지 → IAM 역할 2개와 인스턴스 프로필 → 보안 그룹 `hwatu-sg`.
OIDC 공급자는 다른 프로젝트도 쓰므로 남겨 둡니다. 지우기 전에 `/opt/hwatu/data`를 내려받아 두세요.
디스크 스냅샷을 설정했다면 DLM 정책(`aws dlm delete-lifecycle-policy`)과 남은 스냅샷도 지웁니다.
