#!/usr/bin/env bash
set -euo pipefail
umask 077
here=$(cd "$(dirname "$0")" && pwd)
src=${1:?用法：bash deploy.sh 制品目录 可信清单SHA256}
manifest=${2:?请从独立可信渠道取得 SHA256SUMS 的摘要}
[[ $# == 2 && $manifest =~ ^[[:xdigit:]]{64}$ ]]
base=/opt/dageban
site=/www/server/panel/vhost/nginx/dageban.conf
nginx=/www/server/nginx/sbin/nginx
[[ $EUID == 0 && -d $base/releases && ! -L $site ]]
exec 9>"$base/deploy.lock"
flock -n 9
for file in /etc/dageban/{.env,site.env,backup.cnf}; do
    [[ -f $file && ! -L $file && $(stat -c '%u:%a' "$file") == 0:600 ]]
done
SITE_DOMAIN= AMAP_SECURITY_JS_CODE= APK_CERT_SHA256=
while IFS='=' read -r key value || [[ -n $key ]]; do
    case $key in
        SITE_DOMAIN|AMAP_SECURITY_JS_CODE|APK_CERT_SHA256) printf -v "$key" '%s' "$value" ;;
        ''|'#'*) ;;
        *) exit 1 ;;
    esac
done < /etc/dageban/site.env
[[ $SITE_DOMAIN =~ ^[a-zA-Z0-9-]+(\.[a-zA-Z0-9-]+)+$ && $SITE_DOMAIN != *.example ]]
[[ $AMAP_SECURITY_JS_CODE =~ ^[A-Za-z0-9_-]{16,128}$ && $APK_CERT_SHA256 =~ ^[[:xdigit:]]{64}$ ]]
python3 - /etc/dageban/.env "$SITE_DOMAIN" <<'PY'
import sys
values = dict(line.strip().split('=',1) for line in open(sys.argv[1]) if '=' in line and not line.startswith('#'))
if values.get('SITE_DOMAIN') != sys.argv[2]: sys.exit('服务与站点的 SITE_DOMAIN 不一致')
origins = {s.strip() for s in values.get('WS_ALLOWED_ORIGINS', '').split(',')}
if origins != {'https://'+sys.argv[2], 'https://localhost', 'capacitor://localhost'}:
    sys.exit('WS_ALLOWED_ORIGINS 必须仅包含生产站点和两个 Android 来源')
for key in 'DB_USERNAME DB_PASSWORD JWT_SECRET VERIFY_AES_KEY VERIFY_HASH_SALT SMTP_HOST SMTP_USERNAME SMTP_PASSWORD WS_ALLOWED_ORIGINS'.split():
    if not values.get(key) or '.example' in values[key]: sys.exit('未配置：'+key)
if any(len(values[k]) < 32 for k in ('JWT_SECRET','VERIFY_AES_KEY','VERIFY_HASH_SALT')): sys.exit('密钥过短')
PY
release=$(mktemp -d "$base/releases/$(date -u +%Y%m%dT%H%M%SZ).XXXXXX")
cp -R -P -- "$src"/{dist,dageban.jar,dageban.apk,SHA256SUMS} "$release/"
cd "$release"
# 只校验固定路径和完整的静态文件集，不接受清单中的外部路径。
python3 - "$manifest" <<'PY'
import hashlib, pathlib, sys, zipfile
P = pathlib.Path
def digest(p):
    h = hashlib.sha256()
    with p.open('rb') as f:
        for chunk in iter(lambda:f.read(65536),b''): h.update(chunk)
    return h.hexdigest()
files = set()
for p in P('.').rglob('*'):
    if p.is_symlink() or p.name.startswith('.') or not (p.is_file() or p.is_dir()): sys.exit('非法文件')
    if p.is_file() and p.name != 'SHA256SUMS': files.add(str(p))
    if p.name == 'SHA256SUMS' and p.parent != P('.'): sys.exit('嵌套清单')
m = P('SHA256SUMS')
if digest(m) != sys.argv[1].lower(): sys.exit('清单摘要不符')
for line in m.read_text().splitlines():
    sha, name = line.split('  ',1)
    if name not in files or digest(P(name)) != sha: sys.exit('文件摘要不符')
    files.remove(name)
if files or not P('dist/index.html').read_bytes().strip(): sys.exit('静态制品不完整')
for name,entry in [('dageban.jar','META-INF/MANIFEST.MF'),('dageban.apk','AndroidManifest.xml')]:
    with zipfile.ZipFile(name) as z:
        if z.testzip() or not z.read(entry): sys.exit('归档损坏')
        if name.endswith('.jar') and b'Start-Class: com.dageban.' not in z.read(entry): sys.exit('启动类不符')
PY
certs=$(LC_ALL=C apksigner verify --print-certs dageban.apk)
[[ $certs =~ Signer\ \#1\ certificate\ SHA-256\ digest:\ ([[:xdigit:]]{64}) ]]
actual=${BASH_REMATCH[1]}
[[ ${actual,,} == "${APK_CERT_SHA256,,}" && $certs != *'Signer #2 certificate'* ]]
chmod -R u=rwX,go=rX dist
chmod 644 dageban.apk dageban.jar
chmod 755 "$release"
old=
if [[ -L $base/current ]]; then
    old=$(realpath -e "$base/current")
    [[ $old == "$base/releases/"* && -d $old ]]
else
    [[ ! -e $base/current ]]
fi
"$nginx" -t
unset MYSQL_CNF BACKUP_DIR
saved=$(bash "$here/backup.sh" dump)
echo "发布备份：$saved"
if [[ -n $old ]]; then tar -C "$old" -czf "$saved/release.tar.gz" .; fi
if [[ -f $site ]]; then cp -p "$site" "$saved/site.conf"; fi
next=$(mktemp "$site.XXXXXX")
SITE_DOMAIN=$SITE_DOMAIN AMAP_SECURITY_JS_CODE=$AMAP_SECURITY_JS_CODE envsubst '${SITE_DOMAIN} ${AMAP_SECURITY_JS_CODE}' < "$here/nginx-site.conf" > "$next"
switch_to() {
    ln -s "$1" "$base/.next.$$" && mv -Tf "$base/.next.$$" "$base/current"
}
rollback() {
    trap - EXIT INT TERM
    set +e
    echo '发布失败，回退站点与版本；数据库不变' >&2
    if [[ -f $saved/site.conf ]]; then
        cp -p "$saved/site.conf" "$next" && mv -Tf "$next" "$site" || echo '配置恢复失败' >&2
    else
        rm -f -- "$site"
    fi
    if [[ -n $old ]]; then
        switch_to "$old" && systemctl restart dageban || echo '旧服务恢复失败' >&2
    else
        systemctl stop dageban
        [[ -L $base/current ]] && unlink "$base/current"
    fi
    "$nginx" -t && "$nginx" -s reload || echo '需人工恢复 Nginx' >&2
    exit 1
}
trap rollback EXIT
trap 'exit 1' INT TERM
mv -Tf "$next" "$site"
"$nginx" -t
switch_to "$release"
systemctl restart dageban
"$nginx" -s reload
for attempt in {1..30}; do
    if systemctl is-active --quiet dageban && curl --noproxy '*' -fsS --max-time 3 --resolve "$SITE_DOMAIN:443:127.0.0.1" "https://$SITE_DOMAIN/api/health" | python3 -c 'import sys,json; r=json.load(sys.stdin); sys.exit(not (r["code"]==0 and r["data"]["service"]=="dageban-server"))' 2>/dev/null; then
        trap - EXIT INT TERM
        echo "发布完成：$release"
        exit 0
    fi
    sleep 2
done
exit 1
