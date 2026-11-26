# 화투방 배포 (GitHub Actions → AWS)

`main`에 push하면 자동으로 테스트하고, 이미지를 만들어 EC2에 배포합니다.
다른 브랜치 push와 PR은 테스트만 합니다.

```
git push main ─▶ GitHub Actions
                  ├ build : ./gradlew build (테스트 포함)
                  └ deploy: OIDC로 임시 AWS 권한
                            → Docker 이미지 → ECR (태그: 커밋 SHA, latest)
                            → SSM으로 EC2에 compose 파일 내려받기 + pull + up -d
                            → http://<서버IP>/actuator/health 가 200 인지 확인

사용자 ─http─▶ EC2 nginx(80) ─▶ 127.0.0.1:8080 Spring Boot (Docker, host 네트워크)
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

- 첫 배포 때 서버에서 `admin` 계정이 만들어지고, 임의 비밀번호가 `/opt/hwatu/data/admin-password.txt`에 적힙니다.
- 로그인한 뒤 로비의 **비밀번호 변경**으로 바꾸고, 그 파일은 지우세요 (`sudo rm /opt/hwatu/data/admin-password.txt`).

## 주의할 점

- **고정 IP**: Elastic IP `43.201.88.36`을 붙여서 서버를 껐다 켜도 주소가 그대로입니다.
  서버를 꺼 두는 동안에도 Elastic IP 요금(시간당 약 $0.005)이 나옵니다. 서버를 완전히 내릴 때는 반납하세요
  (`aws ec2 release-address --allocation-id eipalloc-02549031486ff59b5`).
- **데이터**: 게임 머니와 계정은 서버 디스크의 `/opt/hwatu/data`(H2 파일)에만 있습니다. 아직 백업이 없습니다.
- **HTTPS 없음**: 도메인을 연결하기 전까지는 `http://IP`로만 접속됩니다.

## 도메인 + HTTPS 붙이기 (나중에)

1. 도메인 사이트(내도메인.한국 등)에서 A 레코드 → `43.201.88.36`
2. 서버에서:
   ```bash
   sudo sed -i 's/server_name _;/server_name 도메인;/' /etc/nginx/conf.d/hwatu.conf && sudo nginx -t && sudo systemctl reload nginx
   sudo python3 -m pip install certbot certbot-nginx
   sudo certbot --nginx -d 도메인
   echo '0 */12 * * * root certbot renew --quiet --deploy-hook "systemctl reload nginx"' | sudo tee /etc/cron.d/certbot
   ```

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
