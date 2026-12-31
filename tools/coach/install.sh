#!/bin/sh
set -eu
umask 077
cd -- "$(dirname -- "$0")"
[ "$(id -u)" -eq 0 ] || exec sudo env COACH_USER="$(id -un)" AGY_BIN="$(command -v agy)" /bin/sh "$PWD/install.sh" "$@"
user=${COACH_USER:-${SUDO_USER:-}}
[ -n "$user" ] && [ "$(id -u "$user")" -ne 0 ] || { echo '请用已登录 agy 的普通用户安装。' >&2; exit 1; }
user_home=$(getent passwd "$user" | cut -d: -f6)
agy=${AGY_BIN:-$(runuser -u "$user" -- env PATH="$user_home/.local/bin:/usr/local/bin:/usr/bin:/bin" sh -c 'command -v agy')}
agy=$(realpath -e -- "$agy")
# 不认这两个参数的旧版 agy，每次都会失败。
for flag in '-settings' '-input-format'; do
  runuser -u "$user" -- env HOME="$user_home" "$agy" --help 2>&1 | grep -q -e "$flag" || { echo "agy 太旧，不认 -$flag。请先更新 agy。" >&2; exit 1; }
done
code=/opt/gymlog-coach
etc=/etc/gymlog-coach
state=/var/lib/gymlog-coach
unit=/etc/systemd/system/gymlog-coach.service
install -d -m 0755 "$code"
install -d -m 0700 "$etc"
install -d -m 0700 -o "$user" -g "$(id -gn "$user")" "$state" "$state/conversations" "$state/brain"
rm -rf -- "$state/login" "$code/frames.py"
runuser -u "$user" -- mkdir -p "$user_home/.gemini/antigravity-cli/conversations" "$user_home/.gemini/antigravity-cli/brain" "$user_home/.gemini/antigravity/brain"
install -m 0644 coach.py analysis.py prompts.py jobs.py schema.json body.json advice.json config.json deploy.py coach.service "$code/"
host=$(/usr/bin/python3 -B "$code/deploy.py" setup "$etc" "$user" "$agy" "${1:-}" "${2:-}")
# 上面有一样不对就到不了这里，手机还连着原来那份。
if [ -f "$unit" ]; then systemctl stop gymlog-coach; fi
install -m 0644 "$etc/coach.service" "$unit"
systemctl daemon-reload
systemctl enable --now gymlog-coach
/usr/bin/python3 -B "$code/deploy.py" check "$etc" "$host"
