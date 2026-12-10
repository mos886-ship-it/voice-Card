#!/usr/bin/env bash
set -euo pipefail
umask 077
export PATH=/usr/sbin:/usr/bin:/sbin:/bin

user=dylan-mac-ai-reverse
old_user=dylan-mac-tunnel
port=48768
template_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
repo="$(cd -- "$template_dir/../.." && pwd)"
template="$template_dir/dylan-s1-mac-ai-reverse.sshd.conf.example"
pub="$repo/交接/keys/mac-s1-ai-reverse.pub"
conf=/etc/ssh/sshd_config.d/99-dylan-mac-ai-reverse.conf
keys=/etc/ssh/dylan-mac-ai-reverse.authorized_keys

fail() {
    printf '%s\n' "$*" >&2
    exit 1
}

(( EUID == 0 )) || fail "Run from the S1 administrator terminal with sudo."
[[ $# == 0 ]] || fail "Usage: install_s1_mac_ai_reverse.sh"
[[ -f "$template" && -f "$pub" ]] || fail "The checkout is missing the template or Mac public key."
[[ ! -e "$conf" && ! -L "$conf" && ! -e "$keys" && ! -L "$keys" ]] ||
    fail "A tunnel configuration or key file already exists; inspect it before proceeding."
if getent passwd "$user" >/dev/null || getent group "$user" >/dev/null; then
    fail "Tunnel account or group already exists; inspect it before proceeding."
fi
[[ -z "$(ss -Hltn "( sport = :$port )")" ]] || fail "Loopback port is already in use."
systemctl is-active --quiet ssh.service || fail "ssh.service is not active."
/usr/sbin/sshd -t

[[ $(wc -l < "$pub") == 1 ]] || fail "Expected one Mac public key."
read -r kind data _ < "$pub"
[[ "$kind" == ssh-ed25519 && "$data" =~ ^[A-Za-z0-9+/]+=*$ ]] ||
    fail "Expected an Ed25519 Mac public key."
ssh-keygen -lf "$pub" >/dev/null

tmp=$(mktemp -d)
made_account=0
made_conf=0
made_keys=0
committed=0
changed_service=0
cleanup() {
    local status=$?
    trap - EXIT
    if (( ! committed )); then
        if (( made_conf )); then rm -f -- "$conf"; fi
        if (( made_keys )); then rm -f -- "$keys"; fi
        if (( changed_service )); then
            /usr/sbin/sshd -t && systemctl reload ssh.service ||
                printf 'Check SSH reload after rollback from the current administrator session.\n' >&2
        fi
        if (( made_account )); then userdel "$user" || true; fi
    fi
    rm -f -- "$tmp"/{old.before,old.after,new,authorized_keys}
    rmdir -- "$tmp"
    return "$status"
}
trap cleanup EXIT

/usr/sbin/sshd -T -C "user=$old_user,host=localhost,addr=127.0.0.1" > "$tmp/old.before"
printf 'restrict,port-forwarding,permitlisten="127.0.0.1:%s" %s %s\n' \
    "$port" "$kind" "$data" > "$tmp/authorized_keys"

useradd --system --no-create-home --home-dir /nonexistent --shell /usr/sbin/nologin "$user"
made_account=1
made_keys=1
install -o root -g root -m 0644 "$tmp/authorized_keys" "$keys"
made_conf=1
install -o root -g root -m 0644 "$template" "$conf"
/usr/sbin/sshd -t
/usr/sbin/sshd -T -C "user=$old_user,host=localhost,addr=127.0.0.1" > "$tmp/old.after"
cmp -s "$tmp/old.before" "$tmp/old.after" || fail "Existing Mac SSH restrictions changed."
/usr/sbin/sshd -T -C "user=$user,host=localhost,addr=127.0.0.1" > "$tmp/new"
for setting in \
    'usepam yes' 'authenticationmethods publickey' 'pubkeyauthentication yes' \
    'passwordauthentication no' 'kbdinteractiveauthentication no' \
    "authorizedkeysfile $keys" 'authorizedkeyscommand none' 'trustedusercakeys none' \
    'allowtcpforwarding remote' 'allowstreamlocalforwarding no' 'disableforwarding no' \
    'gatewayports no' 'permitopen none' "permitlisten 127.0.0.1:$port" \
    'maxsessions 0' 'permittty no' 'allowagentforwarding no' \
    'x11forwarding no' 'permittunnel no' 'permituserrc no'; do
    grep -Fxq "$setting" "$tmp/new" || fail "Unexpected effective SSH setting: $setting"
done

changed_service=1
systemctl reload ssh.service
systemctl is-active --quiet ssh.service
committed=1
printf 'Mac AI reverse tunnel account installed. Existing SSH account restrictions verified.\n'
printf 'Waiting for Mac to establish the loopback relay on port %s.\n' "$port"
