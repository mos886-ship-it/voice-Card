#!/bin/bash
# Run from the reviewed S1 deployment bundle. Never starts or enables a service.
set -Eeuo pipefail
umask 022
export PATH=/usr/sbin:/usr/bin:/sbin:/bin
export LC_ALL=C

fail() { printf '%s\n' "$*" >&2; exit 1; }
[[ $# == 1 && $1 =~ ^(check|stage|rollback)$ ]] || fail "Usage: stage-s1-unarmed.sh check|stage|rollback"
action=$1
package=$(/usr/bin/dirname -- "$(/usr/bin/readlink -f -- "${BASH_SOURCE[0]}")")
app=/opt/dylan-s1/non-ai
app_unit=/etc/systemd/system/dylan-s1-non-ai-system.service
turn_unit=/etc/systemd/system/dylan-s1-turn.service
runtime=/opt/dylan-s1/turn-runtime
migration=/opt/dylan-s1/migration
guard=/usr/libexec/dylan-s1-turn
turn_settings=/etc/dylan-s1-turn
receipt=/var/lib/dylan-s1-unarmed-stage
runner=dylan-s1-turn
svc=dylan-s1-service

inactive() {
    local unit
    for unit in dylan-s1-non-ai-system.service dylan-s1-turn.service coturn.service; do
        [[ $(systemctl is-active "$unit" 2>/dev/null || true) == inactive ]] || fail "$unit is not inactive."
        case $(systemctl is-enabled "$unit" 2>/dev/null || true) in
            disabled|not-found|"") ;;
            *) fail "$unit is enabled or has another unit-file state." ;;
        esac
    done
    for path in /etc/dylan-s1/armed /etc/dylan-s1/non-ai.env /var/lib/dylan-s1/config.json \
                "$turn_settings/armed" "$turn_settings/turn.conf"; do
        [[ ! -e $path && ! -L $path ]] || fail "Activation or service configuration exists. Stopped."
    done
}

assert_account() {
    local account=$1 fields name uid shell group
    fields=$(getent passwd "$account") || fail "Dedicated account $account is missing."
    IFS=: read -r name _ uid _ _ _ shell <<< "$fields"
    [[ $name == "$account" && $uid != 0 && $shell == /usr/sbin/nologin &&
       $(id -gn "$account") == "$account" ]] || fail "Unexpected identity for $account."
    for group in $(id -nG "$account"); do
        [[ $group == "$account" || $group == users ]] || fail "Unexpected group for $account."
    done
}

check_package() {
    (cd "$package" && sha256sum --check --quiet manifest.sha256)
    /usr/bin/python3 -I -c 'import psycopg' || fail "System python3-psycopg is required."
    curl -V | awk '/^Features:/ {for (i=1;i<=NF;i++) if ($i=="HTTP2") ok=1} END {exit !ok}' ||
        fail "curl with HTTP/2 is required."
    for command in openssl dpkg-deb systemd-analyze pg_isready pg_dump pg_restore; do
        command -v "$command" >/dev/null || fail "Missing dependency: $command"
    done
    pg_isready -q || fail "Existing PostgreSQL cluster did not report ready."
    systemctl is-active --quiet ssh.service || fail "Existing SSH service is not active."
    getent passwd dylan-mac-tunnel >/dev/null || fail "Dedicated SSH tunnel account is missing."
    [[ $(dpkg --print-architecture) == amd64 ]] || fail "The bundled TURN runtime is amd64."
    systemd-analyze --man=no verify "$package/unit/dylan-s1-turn.service" "$app_unit"
}

check_baseline() {
    [[ -d $app && ! -L $app && -f $app_unit && ! -L $app_unit ]] ||
        fail "Expected installed, unarmed 66f0540 application candidate was not found."
    cmp -s "$app_unit" "$package/unit/dylan-s1-non-ai-system.service" ||
        fail "Installed application unit differs from the reviewed candidate."
    (cd "$app" && sha256sum --check --quiet "$package/legacy-app.sha256") ||
        fail "Installed application program differs from 66f0540."
}

check_conflicts() {
    for path in "$turn_unit" "$runtime" "$migration" "$guard" "$turn_settings" "$receipt"; do
        [[ ! -e $path && ! -L $path ]] || fail "A deployment destination already exists. Stopped."
    done
    [[ $(systemctl show dylan-s1-turn.service -p LoadState --value) == not-found ]] ||
        fail "An existing TURN candidate is loaded."
    [[ -z $(ss -H -lntu '( sport = :3479 or sport = :48769 or ( sport >= :49160 and sport <= :49200 ) )') ]] ||
        fail "A candidate control or media port is occupied."
    if getent passwd "$runner" >/dev/null; then
        assert_account "$runner"
    else
        ! getent group "$runner" >/dev/null || fail "The TURN group exists without its dedicated account."
    fi
}

remove_owned_tree() {
    [[ -d $1 && ! -L $1 ]] || fail "Unexpected deployment directory."
    find "$1" -xdev -depth -delete
}

inactive
assert_account "$svc"

if [[ $action == check ]]; then
    check_package
    check_baseline
    check_conflicts
    printf '%s\n' 'Read-only checks passed. No files or services changed.'
    exit 0
fi

[[ $EUID == 0 ]] || fail 'Root required. Nothing changed.'
exec 9>/run/lock/dylan-s1-unarmed-stage.lock
flock -n 9 || fail 'Another staging operation is in progress.'

if [[ $action == rollback ]]; then
    [[ -d $receipt && ! -L $receipt && -f $receipt/installed ]] || fail 'No recorded stage.'
    cmp -s "$receipt/turn.unit.expected" "$turn_unit" || fail 'Staged TURN unit was changed.'
    cmp -s "$receipt/app.server.expected" "$app/server.py" || fail 'Staged application was changed.'
    for path in "$guard" "$runtime" "$migration"; do
        [[ -d $path && ! -L $path ]] || fail "Deployment directory missing or replaced."
    done
    [[ -d $turn_settings && ! -L $turn_settings &&
       -z $(find "$turn_settings" -mindepth 1 -print -quit) ]] || fail 'TURN configuration directory is no longer empty.'
    install -o root -g root -m 0644 "$receipt/app.server.before" "$app/.server-restore"
    mv -T "$app/.server-restore" "$app/server.py"
    unlink "$turn_unit"
    systemctl daemon-reload
    rmdir "$turn_settings"
    for path in "$guard" "$runtime" "$migration" "$receipt"; do remove_owned_tree "$path"; done
    printf '%s\n' 'Unarmed files rolled back. Dedicated accounts were retained.'
    exit 0
fi

check_package
check_baseline
check_conflicts
[[ -d /opt/dylan-s1 && ! -L /opt/dylan-s1 && $(stat -c '%u:%a' /opt/dylan-s1) == 0:755 ]] ||
    fail "Unexpected S1 deployment parent."
[[ -d /usr/libexec && ! -L /usr/libexec ]] || fail 'Missing standard system libexec directory.'

created_account=0
upgraded=0
made_unit=0
made_receipt=0
made_runtime=0
made_migration=0
made_guard=0
made_settings=0
failed_stage() {
    local code=$?
    trap - EXIT
    if (( code != 0 )); then
        set +e
        if (( upgraded )); then
            install -m 0644 "$receipt/app.server.before" "$app/.server-restore"
            mv -T "$app/.server-restore" "$app/server.py"
        fi
        if (( made_unit )); then unlink "$turn_unit"; systemctl daemon-reload; fi
        if (( made_settings )); then rmdir "$turn_settings"; fi
        if (( made_guard )); then remove_owned_tree "$guard"; fi
        if (( made_runtime )); then remove_owned_tree "$runtime"; fi
        if (( made_migration )); then remove_owned_tree "$migration"; fi
        if (( made_receipt )); then remove_owned_tree "$receipt"; fi
        if (( created_account )); then
            printf '%s\n' 'The new non-login TURN account was retained for a safe retry.' >&2
        fi
        printf '%s\n' 'Staging stopped. Review the preceding checks before retrying.' >&2
    fi
    exit "$code"
}
trap failed_stage EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
if ! getent passwd "$runner" >/dev/null; then
    useradd --system --user-group --no-create-home --home-dir /nonexistent \
        --shell /usr/sbin/nologin --no-log-init "$runner"
    created_account=1
fi
assert_account "$runner"

mkdir -m 0700 "$receipt"
made_receipt=1
install -m 0600 "$app/server.py" "$receipt/app.server.before"
install -m 0600 "$package/candidate/server.py" "$receipt/app.server.expected"
install -m 0600 "$package/unit/dylan-s1-turn.service" "$receipt/turn.unit.expected"

mkdir -m 0755 "$runtime"
made_runtime=1
for dep in "$package"/packages/*.deb; do dpkg-deb -x "$dep" "$runtime"; done
runuser -u "$runner" -- /usr/bin/env "LD_LIBRARY_PATH=$runtime/usr/lib/x86_64-linux-gnu" \
    "$runtime/usr/bin/turnserver" --version
mkdir -m 0755 "$migration"
made_migration=1
install -m 0644 "$package/candidate/talk_store.py" "$migration/"
install -d -m 0755 "$migration/datastore/migrations"
install -m 0644 "$package/candidate/datastore/migrate_talk_snapshot.py" "$migration/datastore/"
install -m 0644 "$package/candidate/datastore/migrations/002_talk_relational.sql" "$migration/datastore/migrations/"
mkdir -m 0755 "$guard"
made_guard=1
install -m 0644 "$package/candidate/turn/check_s1_turn.py" \
    "$package/candidate/turn/turnserver.s1-candidate.conf.example" "$guard/"
mkdir -m 0750 "$turn_settings"
made_settings=1
chgrp "$runner" "$turn_settings"
install -m 0644 "$receipt/turn.unit.expected" "$turn_unit"
made_unit=1
install -m 0644 "$receipt/app.server.expected" "$app/.server-staged"
mv -T "$app/.server-staged" "$app/server.py"
upgraded=1
systemd-analyze --man=no verify "$turn_unit" "$app_unit"
systemctl daemon-reload
inactive
touch "$receipt/installed"
printf '%s\n' 'S1 candidates staged. Both units remain disabled, inactive and unarmed.'
