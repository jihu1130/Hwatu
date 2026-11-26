#!/bin/bash
# 새 EC2(Amazon Linux 2023)에 한 번 실행하는 준비 스크립트. 여러 번 실행해도 괜찮다.
# 실행: SSM으로 접속해서  sudo bash setup-server.sh
#   (또는 내 PC에서 aws ssm send-command 로 내용을 보내 실행)
set -euo pipefail

APP_DIR=/opt/hwatu
APP_UID=10001     # Dockerfile 의 app 사용자 uid
REPO_RAW=https://raw.githubusercontent.com/jihu1130/Hwatu/main

echo "== 스왑 1GB =="
if [ ! -f /swapfile ]; then
  dd if=/dev/zero of=/swapfile bs=1M count=1024
  chmod 600 /swapfile
  mkswap /swapfile
fi
swapon /swapfile 2>/dev/null || true

echo "== 패키지 (docker, nginx, cron) =="
dnf install -y docker nginx cronie
systemctl enable --now docker crond

echo "== docker-compose (독립 실행 파일) =="
if ! command -v docker-compose >/dev/null 2>&1; then
  curl -fsSL https://github.com/docker/compose/releases/latest/download/docker-compose-linux-x86_64 \
    -o /usr/local/bin/docker-compose
  chmod +x /usr/local/bin/docker-compose
fi
docker-compose version

echo "== 앱 폴더 =="
mkdir -p "$APP_DIR/data"
chown "$APP_UID:$APP_UID" "$APP_DIR/data"
chmod 700 "$APP_DIR/data"

echo "== nginx (인증서 받기 전 임시 http 설정. HTTPS 는 setup-https.sh 가 바꿈) =="
if [ ! -d /etc/letsencrypt/live ]; then
  cat > /etc/nginx/conf.d/hwatu.conf <<'EOF'
map $http_upgrade $connection_upgrade { default upgrade; '' close; }
server {
    listen 80 default_server;
    listen [::]:80 default_server;
    server_name _;
    location /ws {
        proxy_pass http://127.0.0.1:8080;
        proxy_http_version 1.1;
        proxy_set_header Upgrade $http_upgrade;
        proxy_set_header Connection $connection_upgrade;
        proxy_set_header Host $host;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_read_timeout 1h;
    }
    location / {
        proxy_pass http://127.0.0.1:8080;
        proxy_set_header Host $host;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }
}
EOF
else
  curl -fsSL "$REPO_RAW/deploy/nginx-hwatu.conf" -o /etc/nginx/conf.d/hwatu.conf
fi
# 기본 설정의 default_server 표시를 빼서 우리 설정이 80번을 받게 한다
sed -i -E 's/(listen\s+(\[::\]:)?80)\s+default_server/\1/' /etc/nginx/nginx.conf
nginx -t
systemctl enable nginx
systemctl restart nginx

echo "== 끝 =="
free -m
df -h /
