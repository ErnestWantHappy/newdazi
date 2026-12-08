"""部署 130 智能学伴双实例，并可备份后打开平台学伴入口。

只操作 /data/apps/companion 与 companion-* 服务，不删除平台 release。stage/harden
不修改数据库；enable-platform 会修改外置配置并重启平台。产品更新 SQL 由独立
发布脚本写入数据库。教师口令从本地 output/companion-20261207/pins.json 读取，不打印。
"""
import argparse
import hashlib
import io
import json
import re
import shlex
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts/deploy"))
import remote130  # noqa: E402

RELEASE = "/data/apps/companion/releases/20261207_pilot_v1"
ARCHIVE = ROOT / "output/companion-20261207/companion-core-20261207.tar.gz"
SERVER_JS = ROOT / "output/companion-20261207/pkg-audit/server.js"
PINS = ROOT / "output/companion-20261207/pins.json"
STUDENTS = ROOT / "output/companion-20261207/students_506.json"
NODE = "/data/apps/teaching-review/runtime/node/bin/node"
SERVICE_PREVIEW = "companion-preview.service"
SERVICE_CLASSROOM = "companion-classroom.service"
SITE_NAME = "companion-130"
PLATFORM_CONFIG = (
    "/data/apps/xueyeceping/releases/20261008_seat_install_v1/config/application.yml"
)

LESSONS = [
    ("lesson-1", "身边的算法", 1),
    ("lesson-2", "自然语言描述算法", 2),
    ("lesson-3", "流程图描述算法", 3),
    ("lesson-4", "算法中的数据", 4),
    ("lesson-5", "算法的特征", 5),
    ("lesson-6", "顺序结构", 6),
    ("lesson-7", "分支结构", 7),
    ("lesson-8", "双分支结构", 8),
    ("lesson-9", "体验算法控制", 9),
    ("lesson-10", "生活中的决策", 10),
    ("lesson-11", "认识决策树", 11),
    ("lesson-12", "问题的分解", 12),
    ("lesson-13", "问题的抽象", 13),
    ("lesson-14", "模型的建立", 14),
    ("lesson-15", "算法的设计", 15),
    ("lesson-16", "算法的一般验证", 16),
    ("lesson-17", "算法的智能验证", 17),
    ("lesson-18", "算法的应用", 18),
]


def sha256_file(path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def check(condition, message):
    if not condition:
        raise RuntimeError(message)


def run(client, command, timeout=120):
    code, out, err = remote130.run(client, command, timeout=timeout)
    if out.strip():
        print(out.rstrip())
    if err.strip():
        print(err.rstrip()[:2000])
    return code


def sudo(client, password, command, timeout=300):
    code, out, err = remote130.sudo(client, password, command, timeout=timeout)
    if out.strip():
        print(out.rstrip())
    if err.strip():
        print(err.rstrip()[:3000])
    return code


def upload_text(sftp, remote_path, text, mode=0o600):
    data = text.encode("utf-8")
    with sftp.file(remote_path, "wb") as stream:
        stream.write(data)
    sftp.chmod(remote_path, mode)


def upload_file(sftp, local_path, remote_path):
    sftp.put(str(local_path), remote_path)
    sftp.chmod(remote_path, 0o600)


def preview_config(pin):
    return json.dumps(
        {
            "pin": pin,
            "autoUpdate": False,
            "silentUpdate": {"enabled": False, "autoApply": False},
        },
        ensure_ascii=False,
        indent=2,
    ) + "\n"


def service_unit(name, port, directory):
    return f"""[Unit]
Description=智能学伴 {name}
After=network-online.target
Wants=network-online.target
StartLimitIntervalSec=60
StartLimitBurst=10

[Service]
Type=simple
User=companion
Group=companion
WorkingDirectory={directory}
Environment=PORT={port}
Environment=HOST=127.0.0.1
Environment=TRUST_PROXY=1
Environment=SINGLE_INSTANCE=1
Environment=NODE_ENV=production
ExecStart={NODE} server.js
Restart=on-failure
RestartSec=3
TimeoutStopSec=20
KillSignal=SIGINT
NoNewPrivileges=true
PrivateTmp=true
ProtectSystem=full
ProtectHome=true
ProtectControlGroups=true
ProtectKernelModules=true
ProtectKernelTunables=true
UMask=0077

[Install]
WantedBy=multi-user.target
"""


def nginx_site(port, upstream, label):
    return f"""server {{
    listen {port};
    server_name _;

    client_max_body_size 520m;

    location / {{
        proxy_pass http://127.0.0.1:{upstream};
        proxy_http_version 1.1;
        proxy_read_timeout 300s;
        proxy_send_timeout 300s;
        proxy_set_header Host $http_host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }}
}}
# {label}
"""


def companion_yaml():
    lines = [
        "",
        "# 智能学伴试点：仅大目湾学校 2022 级 6 班，5a 全 18 课已逐课核对标题。",
        "companion:",
        "  enabled: true",
        "  dept-id: 139",
        '  preview-origin: "http://10.52.1.130:3020"',
        '  classroom-origin: "http://10.52.1.130:3021"',
        "  academic-year: 2026",
        '  entry-year: "2022"',
        '  class-code: "6"',
        "  lessons:",
    ]
    for section, title, lesson in LESSONS:
        lines.extend(
            [
                "    - book-code: xxkj-5-0-2026",
                f"      section-key: {section}",
                f"      title: '{title}'",
                f"      companion-lesson: {lesson}",
            ]
        )
    return "\n".join(lines) + "\n"


def verify_archive(client):
    expected = sha256_file(ARCHIVE)
    code, out, err = remote130.run(
        client,
        f"sha256sum {shlex.quote(RELEASE + '/companion-core-20261207.tar.gz')}",
        timeout=90,
    )
    check(code == 0, "远端运行包不存在或无法读取")
    actual = out.split()[0] if out.split() else ""
    check(actual == expected, "远端运行包 SHA-256 不一致")
    print(f"archive_sha256={actual}")


def stage(client, password, sftp):
    check(ARCHIVE.is_file(), "本机学伴运行包不存在")
    check(SERVER_JS.is_file(), "本机 Linux 兼容版 server.js 不存在")
    check(PINS.is_file(), "本机教师口令文件不存在")
    check(STUDENTS.is_file(), "本机 506 名单不存在")
    pins = json.loads(PINS.read_text(encoding="utf-8"))
    check(set(pins) == {"preview_pin", "classroom_pin"}, "教师口令文件结构不正确")
    verify_archive(client)

    preflight = f"""
set -e
if systemctl is-active --quiet {SERVICE_PREVIEW} || systemctl is-active --quiet {SERVICE_CLASSROOM}; then
  echo "companion_service_already_active"; exit 20
fi
test -f {shlex.quote(RELEASE + '/companion-core-20261207.tar.gz')}
test ! -e {shlex.quote(RELEASE + '/preview')}
test ! -e {shlex.quote(RELEASE + '/classroom')}
test ! -e {shlex.quote(RELEASE + '/preview.staging')}
test ! -e {shlex.quote(RELEASE + '/classroom.staging')}
getent passwd companion >/dev/null || useradd --system --home /data/apps/companion --shell /usr/sbin/nologin companion
mkdir -p {shlex.quote(RELEASE + '/preview.staging')} {shlex.quote(RELEASE + '/classroom.staging')}
tar -xzf {shlex.quote(RELEASE + '/companion-core-20261207.tar.gz')} -C {shlex.quote(RELEASE + '/preview.staging')}
tar -xzf {shlex.quote(RELEASE + '/companion-core-20261207.tar.gz')} -C {shlex.quote(RELEASE + '/classroom.staging')}
test -f {shlex.quote(RELEASE + '/preview.staging/server.js')}
test -f {shlex.quote(RELEASE + '/classroom.staging/server.js')}
mkdir -p {shlex.quote(RELEASE + '/preview.staging/data')} {shlex.quote(RELEASE + '/classroom.staging/data')}
mkdir -p {shlex.quote(RELEASE + '/preview.staging/web/games/custom')} {shlex.quote(RELEASE + '/classroom.staging/web/games/custom')}
chown -R root:root {shlex.quote(RELEASE + '/preview.staging')} {shlex.quote(RELEASE + '/classroom.staging')}
find {shlex.quote(RELEASE + '/preview.staging')} {shlex.quote(RELEASE + '/classroom.staging')} -type d -exec chmod 755 {{}} +
find {shlex.quote(RELEASE + '/preview.staging')} {shlex.quote(RELEASE + '/classroom.staging')} -type f -exec chmod 644 {{}} +
chown -R companion:companion {shlex.quote(RELEASE + '/preview.staging/data')} {shlex.quote(RELEASE + '/classroom.staging/data')} {shlex.quote(RELEASE + '/preview.staging/web/games/custom')} {shlex.quote(RELEASE + '/classroom.staging/web/games/custom')}
chmod 700 {shlex.quote(RELEASE + '/preview.staging/data')} {shlex.quote(RELEASE + '/classroom.staging/data')}
chmod 775 {shlex.quote(RELEASE + '/preview.staging/web/games/custom')} {shlex.quote(RELEASE + '/classroom.staging/web/games/custom')}
"""
    check(sudo(client, password, preflight, timeout=900) == 0, "学伴运行包解压失败")

    upload_file(sftp, SERVER_JS, "/tmp/companion-server.js")
    upload_text(sftp, "/tmp/companion-preview-config.json", preview_config(pins["preview_pin"]))
    upload_text(sftp, "/tmp/companion-classroom-config.json", preview_config(pins["classroom_pin"]))
    upload_file(sftp, STUDENTS, "/tmp/companion-students-506.json")
    upload_text(
        sftp,
        "/tmp/companion-preview.service",
        service_unit("预览实例", 8320, RELEASE + "/preview"),
        mode=0o644,
    )
    upload_text(
        sftp,
        "/tmp/companion-classroom.service",
        service_unit("课堂实例", 8321, RELEASE + "/classroom"),
        mode=0o644,
    )
    upload_text(
        sftp,
        "/tmp/companion-130.nginx",
        nginx_site(3020, 8320, "preview") + nginx_site(3021, 8321, "classroom"),
        mode=0o644,
    )

    finalize = f"""
set -e
install -m 0644 -o root -g root /tmp/companion-server.js {shlex.quote(RELEASE + '/preview.staging/server.js')}
install -m 0644 -o root -g root /tmp/companion-server.js {shlex.quote(RELEASE + '/classroom.staging/server.js')}
install -m 0600 -o companion -g companion /tmp/companion-preview-config.json {shlex.quote(RELEASE + '/preview.staging/data/config.json')}
install -m 0600 -o companion -g companion /tmp/companion-classroom-config.json {shlex.quote(RELEASE + '/classroom.staging/data/config.json')}
install -m 0600 -o companion -g companion /tmp/companion-students-506.json {shlex.quote(RELEASE + '/classroom.staging/data/students.json')}
mv {shlex.quote(RELEASE + '/preview.staging')} {shlex.quote(RELEASE + '/preview')}
mv {shlex.quote(RELEASE + '/classroom.staging')} {shlex.quote(RELEASE + '/classroom')}
install -m 0644 /tmp/companion-preview.service /etc/systemd/system/{SERVICE_PREVIEW}
install -m 0644 /tmp/companion-classroom.service /etc/systemd/system/{SERVICE_CLASSROOM}
install -m 0644 /tmp/companion-130.nginx /etc/nginx/sites-available/{SITE_NAME}
ln -sfn /etc/nginx/sites-available/{SITE_NAME} /etc/nginx/sites-enabled/{SITE_NAME}
if ! nginx -t; then
  rm -f /etc/nginx/sites-enabled/{SITE_NAME}
  exit 31
fi
systemctl daemon-reload
systemctl enable {SERVICE_PREVIEW} {SERVICE_CLASSROOM} >/dev/null
systemctl restart {SERVICE_PREVIEW} {SERVICE_CLASSROOM}
sleep 3
systemctl is-active --quiet {SERVICE_PREVIEW}
systemctl is-active --quiet {SERVICE_CLASSROOM}
systemctl reload nginx
"""
    check(sudo(client, password, finalize, timeout=180) == 0, "学伴服务启动失败")
    firewall = """
set -e
ufw status | grep -q '3020/tcp.*ALLOW.*10.0.0.0/8' || ufw allow from 10.0.0.0/8 to any port 3020 proto tcp comment 'companion preview' >/dev/null
ufw status | grep -q '3021/tcp.*ALLOW.*10.0.0.0/8' || ufw allow from 10.0.0.0/8 to any port 3021 proto tcp comment 'companion classroom' >/dev/null
ufw --force reload >/dev/null
ufw status | grep -E '3020/tcp|3021/tcp'
"""
    check(sudo(client, password, firewall, timeout=90) == 0, "防火墙端口放行失败")

    status = f"""
set -e
systemctl show {SERVICE_PREVIEW} -p ActiveState -p SubState -p MainPID -p NRestarts
systemctl show {SERVICE_CLASSROOM} -p ActiveState -p SubState -p MainPID -p NRestarts
ss -lntp | grep -E ':(8320|8321|3020|3021)\\b'
stat -c '%n %U:%G %a %s' {shlex.quote(RELEASE + '/preview/data/config.json')} {shlex.quote(RELEASE + '/classroom/data/config.json')}
stat -c '%n %U:%G %a %s' {shlex.quote(RELEASE + '/classroom/data/students.json')}
test ! -e {shlex.quote(RELEASE + '/preview/data/students.json')}
sha256sum {shlex.quote(RELEASE + '/preview/data/config.json')} {shlex.quote(RELEASE + '/classroom/data/config.json')}
curl -fsS http://127.0.0.1:3020/api/health
echo
curl -fsS http://127.0.0.1:3021/api/health
echo
"""
    check(sudo(client, password, status, timeout=90) == 0, "学伴端口或健康检查失败")


def enable_platform(client, password):
    stamp = time.strftime("%Y%m%d_%H%M%S")
    backup = f"/data/backups/xueyeceping/{stamp}_companion_enable_v1"
    command = f"""
set -e
CFG={shlex.quote(PLATFORM_CONFIG)}
BACKUP={shlex.quote(backup)}
test -f "$CFG"
if grep -q '^companion:' "$CFG"; then echo "companion_config_already_present"; exit 40; fi
mkdir -p "$BACKUP"
cp -a "$CFG" "$BACKUP/application.yml.before"
cp -a /etc/systemd/system/xueyeceping-130.service "$BACKUP/xueyeceping-130.service.before"
cp -a /etc/nginx/sites-available/xueyeceping-130 "$BACKUP/nginx.before"
sha256sum "$CFG" "$BACKUP/application.yml.before" | tee "$BACKUP/SHA256SUMS"
cat >> "$CFG" <<'YAML'
{companion_yaml()}YAML
chown admin2:admin2 "$CFG"
chmod 0664 "$CFG"
if ! systemctl restart xueyeceping-130; then
  cp -a "$BACKUP/application.yml.before" "$CFG"
  systemctl restart xueyeceping-130 || true
  exit 51
fi
ready=0
for i in $(seq 1 60); do
  if curl -fsS -o /dev/null http://127.0.0.1/prod-api/captchaImage; then ready=1; break; fi
  sleep 2
done
if [ "$ready" != 1 ]; then
  cp -a "$BACKUP/application.yml.before" "$CFG"
  systemctl restart xueyeceping-130 || true
  exit 52
fi
systemctl show xueyeceping-130 -p ActiveState -p SubState -p MainPID -p NRestarts
echo "BACKUP={backup}"
echo "CFG_SHA256=$(sha256sum "$CFG" | awk '{{print $1}}')"
"""
    return sudo(client, password, command, timeout=300), backup


def inspect(client, password):
    command = f"""
set +e
systemctl show {SERVICE_PREVIEW} -p ActiveState -p SubState -p MainPID -p NRestarts 2>/dev/null
systemctl show {SERVICE_CLASSROOM} -p ActiveState -p SubState -p MainPID -p NRestarts 2>/dev/null
ss -lntp 2>/dev/null | grep -E ':(8320|8321|3020|3021)\\b' || true
test -f {shlex.quote(RELEASE + '/preview/data/config.json')} && echo preview_config=yes || echo preview_config=no
test -f {shlex.quote(RELEASE + '/classroom/data/students.json')} && echo classroom_students=yes || echo classroom_students=no
test -f {shlex.quote(RELEASE + '/preview/data/students.json')} && echo preview_has_students=yes || echo preview_has_students=no
grep -n '^companion:' {shlex.quote(PLATFORM_CONFIG)} 2>/dev/null || echo companion_config=absent
"""
    return sudo(client, password, command, timeout=90)


def disable_platform(client, password):
    """从外置配置移除学伴块并重启平台，只用于回滚时立即隐藏平台入口。"""
    stamp = time.strftime("%Y%m%d_%H%M%S")
    backup = f"/data/backups/xueyeceping/{stamp}_companion_disable_v1"
    command = f"""
set -e
CFG={shlex.quote(PLATFORM_CONFIG)}
BACKUP={shlex.quote(backup)}
test -f "$CFG"
grep -q '^companion:' "$CFG"
mkdir -p "$BACKUP"
chmod 700 "$BACKUP"
cp -a "$CFG" "$BACKUP/application.yml.before"
chmod 600 "$BACKUP/application.yml.before"
sha256sum "$CFG" "$BACKUP/application.yml.before" | tee "$BACKUP/SHA256SUMS"
chmod 640 "$BACKUP/SHA256SUMS"
sed -i '/^companion:/,$d' "$CFG"
chown admin2:admin2 "$CFG"
chmod 0640 "$CFG"
if ! systemctl restart xueyeceping-130; then
  cp -a "$BACKUP/application.yml.before" "$CFG"
  systemctl restart xueyeceping-130 || true
  exit 61
fi
ready=0
for i in $(seq 1 60); do
  if curl -fsS -o /dev/null http://127.0.0.1/prod-api/captchaImage; then ready=1; break; fi
  sleep 2
done
if [ "$ready" != 1 ]; then
  cp -a "$BACKUP/application.yml.before" "$CFG"
  systemctl restart xueyeceping-130 || true
  exit 62
fi
! grep -q '^companion:' "$CFG"
systemctl show xueyeceping-130 -p ActiveState -p SubState -p MainPID -p NRestarts
echo "BACKUP={backup}"
echo "CFG_SHA256=$(sha256sum "$CFG" | awk '{{print $1}}')"
"""
    return sudo(client, password, command, timeout=300), backup


def harden(client, password, sftp):
    check(SERVER_JS.is_file(), "本机 Linux 兼容版 server.js 不存在")
    check(PINS.is_file(), "本机教师口令文件不存在")
    pins = json.loads(PINS.read_text(encoding="utf-8"))
    check(set(pins) == {"preview_pin", "classroom_pin"}, "教师口令文件结构不正确")
    for key in ("preview_pin", "classroom_pin"):
        check(
            re.fullmatch(r"[0-9]{8}", str(pins[key])) is not None,
            f"{key} 不是 8 位数字",
        )
    check(pins["preview_pin"] != pins["classroom_pin"], "两个教师口令不能相同")

    upload_file(sftp, SERVER_JS, "/tmp/companion-server.js")
    upload_text(sftp, "/tmp/companion-preview-config.json", preview_config(pins["preview_pin"]))
    upload_text(
        sftp,
        "/tmp/companion-classroom-config.json",
        preview_config(pins["classroom_pin"]),
    )

    stamp = time.strftime("%Y%m%d_%H%M%S")
    backup = f"/data/backups/companion/{stamp}_harden_v1"
    command = f"""
set -e
BACKUP={shlex.quote(backup)}
PREVIEW={shlex.quote(RELEASE + '/preview')}
CLASSROOM={shlex.quote(RELEASE + '/classroom')}
mkdir -p "$BACKUP"
chmod 700 "$BACKUP"
cp -a "$PREVIEW/server.js" "$BACKUP/preview-server.js"
cp -a "$CLASSROOM/server.js" "$BACKUP/classroom-server.js"
cp -a "$PREVIEW/data/config.json" "$BACKUP/preview-config.json"
cp -a "$CLASSROOM/data/config.json" "$BACKUP/classroom-config.json"
chmod 600 "$BACKUP"/*
sha256sum "$BACKUP/preview-server.js" "$BACKUP/classroom-server.js" > "$BACKUP/SHA256SUMS"
install -m 0644 -o root -g root /tmp/companion-server.js "$PREVIEW/server.js"
install -m 0644 -o root -g root /tmp/companion-server.js "$CLASSROOM/server.js"
install -m 0600 -o companion -g companion /tmp/companion-preview-config.json "$PREVIEW/data/config.json"
install -m 0600 -o companion -g companion /tmp/companion-classroom-config.json "$CLASSROOM/data/config.json"
systemctl restart {SERVICE_PREVIEW} {SERVICE_CLASSROOM}
ready=0
for i in $(seq 1 30); do
  if curl -fsS -o /dev/null http://127.0.0.1:3020/api/health \
    && curl -fsS -o /dev/null http://127.0.0.1:3021/api/health; then
    ready=1
    break
  fi
  sleep 1
done
if [ "$ready" != 1 ]; then
  cp -a "$BACKUP/preview-server.js" "$PREVIEW/server.js"
  cp -a "$BACKUP/classroom-server.js" "$CLASSROOM/server.js"
  cp -a "$BACKUP/preview-config.json" "$PREVIEW/data/config.json"
  cp -a "$BACKUP/classroom-config.json" "$CLASSROOM/data/config.json"
  chown root:root "$PREVIEW/server.js" "$CLASSROOM/server.js"
  chmod 644 "$PREVIEW/server.js" "$CLASSROOM/server.js"
  chown companion:companion "$PREVIEW/data/config.json" "$CLASSROOM/data/config.json"
  chmod 600 "$PREVIEW/data/config.json" "$CLASSROOM/data/config.json"
  systemctl restart {SERVICE_PREVIEW} {SERVICE_CLASSROOM} || true
  echo companion_harden_health_failed
  exit 61
fi
systemctl show {SERVICE_PREVIEW} -p ActiveState -p SubState -p MainPID -p NRestarts
systemctl show {SERVICE_CLASSROOM} -p ActiveState -p SubState -p MainPID -p NRestarts
test ! -e "$PREVIEW/data/students.json"
stat -c '%n %U:%G %a %s' "$PREVIEW/server.js" "$CLASSROOM/server.js"
stat -c '%n %U:%G %a %s' "$PREVIEW/data/config.json" "$CLASSROOM/data/config.json"
echo "BACKUP={backup}"
"""
    code = sudo(client, password, command, timeout=240)
    check(code == 0, "学伴安全加固失败，已尝试恢复旧文件")
    return backup


def rollback_runtime(client, password):
    command = f"""
set -e
systemctl disable --now {SERVICE_PREVIEW} {SERVICE_CLASSROOM} 2>/dev/null || true
rm -f /etc/systemd/system/{SERVICE_PREVIEW} /etc/systemd/system/{SERVICE_CLASSROOM}
systemctl daemon-reload
rm -f /etc/nginx/sites-enabled/{SITE_NAME}
nginx -t
systemctl reload nginx
for port in 3020 3021; do
  ufw status numbered | grep "$port/tcp" | sed -E 's/^\\[[[:space:]]*([0-9]+)\\].*/\\1/' | sort -rn | while read n; do
    [ -n "$n" ] && ufw --force delete "$n" >/dev/null || true
  done
done
ufw --force reload >/dev/null
echo runtime_rolled_back=yes
"""
    return sudo(client, password, command, timeout=180)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "mode",
        choices=[
            "stage",
            "inspect",
            "enable-platform",
            "disable-platform",
            "harden",
            "rollback-runtime",
        ],
    )
    args = parser.parse_args()
    jump, client, password = remote130.connect()
    sftp = client.open_sftp()
    try:
        if args.mode == "stage":
            stage(client, password, sftp)
        elif args.mode == "inspect":
            return 0 if inspect(client, password) == 0 else 1
        elif args.mode == "enable-platform":
            code, backup = enable_platform(client, password)
            if code != 0:
                return code
            print(f"platform_backup={backup}")
        elif args.mode == "disable-platform":
            code, backup = disable_platform(client, password)
            if code != 0:
                return code
            print(f"platform_backup={backup}")
        elif args.mode == "harden":
            backup = harden(client, password, sftp)
            print(f"companion_backup={backup}")
        elif args.mode == "rollback-runtime":
            return 0 if rollback_runtime(client, password) == 0 else 1
        return 0
    finally:
        sftp.close()
        client.close()
        jump.close()


if __name__ == "__main__":
    raise SystemExit(main())
