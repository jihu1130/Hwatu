#!/bin/bash
# HTTPS 준비: certbot 설치 → Let's Encrypt 인증서 발급 → nginx 설정 교체 → 자동 갱신 등록.
# setup-server.sh 다음에 한 번 실행한다. 여러 번 실행해도 괜찮다.
# 도메인 A 레코드가 이 서버 IP 를 가리키고 있어야 한다.
set -euo pipefail

DOMAIN=xn--v27b19e.xn--yq5b.xn--3e0b707e      # 화투.웹.한국
REPO_RAW=https://raw.githubusercontent.com/jihu1130/Hwatu/main

echo "== certbot (가상환경에 설치. AL2023 기본 저장소에는 없음) =="
if [ ! -x /opt/certbot/bin/certbot ]; then
  dnf install -y python3 augeas-libs
  python3 -m venv /opt/certbot
  /opt/certbot/bin/pip install --upgrade pip
  /opt/certbot/bin/pip install certbot certbot-nginx
fi
ln -sf /opt/certbot/bin/certbot /usr/local/bin/certbot
certbot --version

echo "== 인증서 발급 =="
if [ ! -f "/etc/letsencrypt/live/$DOMAIN/fullchain.pem" ]; then
  # nginx 플러그인으로 인증만 받고, nginx 설정은 아래에서 직접 넣는다
  certbot certonly --nginx --non-interactive --agree-tos --register-unsafely-without-email \
    -d "$DOMAIN" -d "www.$DOMAIN"
fi
ls -l "/etc/letsencrypt/live/$DOMAIN/"

echo "== nginx 설정 교체 =="
NGINX_CONF="${NGINX_CONF:-}"
if [ -n "$NGINX_CONF" ]; then
  printf '%s' "$NGINX_CONF" | base64 -d > /etc/nginx/conf.d/hwatu.conf
else
  curl -fsSL "$REPO_RAW/deploy/nginx-hwatu.conf" -o /etc/nginx/conf.d/hwatu.conf
fi
nginx -t
systemctl reload nginx

echo "== 자동 갱신 (하루 두 번 확인, 만료 30일 전부터 갱신) =="
cat > /etc/cron.d/certbot-renew <<'EOF'
SHELL=/bin/bash
PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
17 3,15 * * * root certbot renew --quiet --deploy-hook "systemctl reload nginx" >> /var/log/certbot-renew.log 2>&1
EOF
chmod 644 /etc/cron.d/certbot-renew
certbot renew --dry-run 2>&1 | tail -3

echo "== 끝 =="
