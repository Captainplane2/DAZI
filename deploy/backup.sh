#!/usr/bin/env bash
set -euo pipefail
umask 077
unset MYSQL_PWD MYSQL_HOST MYSQL_TCP_PORT
export MYSQL_TEST_LOGIN_FILE=/dev/null
cnf=${MYSQL_CNF:-/etc/dageban/backup.cnf}
[[ -f $cnf && ! -L $cnf && $(stat -c '%u:%a' "$cnf") == "$EUID:600" ]] || { echo '凭据文件须当前用户持有且权限 600' >&2; exit 1; }
client=(--defaults-file="$cnf" --default-character-set=utf8mb4)
case ${1:-dump} in
    dump)
        dir=${BACKUP_DIR:-/var/backups/dageban}
        mkdir -p "$dir"
        out=$(mktemp -d "$dir/$(date -u +%Y%m%dT%H%M%SZ).XXXXXX")
        cd "$out"
        # 单库无 USE、无建库语句，恢复目标由调用端单独指定。
        mysqldump "${client[@]}" --single-transaction --quick --skip-lock-tables \
            --no-tablespaces --set-gtid-purged=OFF --skip-triggers --skip-add-drop-table dageban | gzip -c > db.part
        gzip -t db.part
        mv db.part db.sql.gz
        sha256sum db.sql.gz > SHA256SUMS
        sha256sum -c SHA256SUMS >&2
        pwd
        ;;
    verify)
        : "${MYSQL_CNF:?必须指定独立演练实例凭据}"
        [[ $cnf != /etc/dageban/backup.cnf && $cnf == /* ]] || exit 1
        cd "${2:?需要备份目录}"
        [[ $(sha256sum db.sql.gz) == "$(<SHA256SUMS)" ]]
        gzip -t db.sql.gz
        db=dageban_restore_$(date +%s)_$RANDOM
        mysql "${client[@]}" -e "CREATE DATABASE $db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci"
        echo "仅供核对，演练库：$db"
        gzip -dc db.sql.gz | mysql "${client[@]}" --binary-mode "$db"
        count=$(mysql "${client[@]}" -NBe "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$db' AND engine='InnoDB'" | tr -d '\r')
        [[ $count == 13 ]]
        mysql "${client[@]}" "$db" -e 'SELECT (SELECT COUNT(*) FROM `user`) users,(SELECT COUNT(*) FROM gathering) gatherings,(SELECT COUNT(*) FROM post) posts'
        ;;
    *) echo '用法：backup.sh dump | verify 备份目录' >&2; exit 2 ;;
esac
