#!/bin/sh
set -eu
[ "$(id -u)" -eq 0 ] || exec sudo /bin/sh "$0"
unit=/etc/systemd/system/gymlog-coach.service
[ ! -f "$unit" ] || systemctl disable --now gymlog-coach.service
rm -f -- "$unit"
systemctl daemon-reload
systemctl reset-failed gymlog-coach.service 2>/dev/null || true
rm -rf -- /opt/gymlog-coach /etc/gymlog-coach /var/lib/gymlog-coach
echo '看动作服务、证书、令牌和分析记录已删除。'
