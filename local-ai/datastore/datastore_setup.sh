#!/bin/bash
# 大D 資料層：在這台（dylan-s1）安裝 PostgreSQL + Redis + Kafka（KRaft，單機）。
# 用法：sudo bash /mnt/ssd/VoiceCall/setup/datastore_setup.sh
#
# - 三套都只聽本機（127.0.0.1），通訊主程式也跑在這台，所以不用開任何對外埠、不改防火牆和路由器。
# - PostgreSQL 資料：/mnt/ssd/postgresql，shared_buffers 8GB
# - Redis 資料：/mnt/ssd/redis，maxmemory 4gb
# - Kafka 4.4.0（Apache 官方檔，先核對 SHA-512）：/opt/kafka，日誌 /mnt/hdd/kafka-logs，JVM -Xms2G -Xmx2G
# - 自動產生 PostgreSQL / Redis 密碼，寫到 ~/.config/dylan-datastore/secrets.env（權限 600），畫面上不顯示。
set -euo pipefail
[ "$(id -u)" = 0 ] || { echo "請用 sudo 執行"; exit 1; }
# 終端機的地區設定（例如 zh_TW 但系統沒產生）會讓 initdb 失敗，一律用 C.UTF-8
export LANG=C.UTF-8 LC_ALL=C.UTF-8
unset LANGUAGE
LOG="$(dirname "$(readlink -f "$0")")/datastore_setup.log"
exec > >(tee -a "$LOG") 2>&1
echo "==== $(date -Is) 開始（紀錄：$LOG）"
OWNER="${SUDO_USER:?請用 sudo 從你自己的帳號執行}"
OWNER_HOME="$(getent passwd "$OWNER" | cut -d: -f6)"
SECRETS_DIR="$OWNER_HOME/.config/dylan-datastore"
SECRETS="$SECRETS_DIR/secrets.env"
KAFKA_VER=4.4.0
KAFKA_TGZ="kafka_2.13-$KAFKA_VER.tgz"
KAFKA_URL="https://downloads.apache.org/kafka/$KAFKA_VER/$KAFKA_TGZ"

mountpoint -q /mnt/ssd || { echo "/mnt/ssd 沒有掛載"; exit 1; }
mountpoint -q /mnt/hdd || { echo "/mnt/hdd 沒有掛載"; exit 1; }

echo "== 1/5 安裝套件（Ubuntu 官方套件庫）"
apt-get update -q
DEBIAN_FRONTEND=noninteractive apt-get install -y -q postgresql redis-server openjdk-21-jre-headless curl

install -d -o "$OWNER" -g "$OWNER" -m 700 "$SECRETS_DIR"
if [ ! -f "$SECRETS" ]; then
  umask 077
  { echo "PG_USER=dylan"; echo "PG_DB=dylan"; echo "PG_PASSWORD=$(openssl rand -hex 24)"
    echo "PG_URL_HOST=127.0.0.1"; echo "REDIS_PASSWORD=$(openssl rand -hex 24)"
    echo "KAFKA_BOOTSTRAP=127.0.0.1:9092"; } > "$SECRETS"
  chown "$OWNER:$OWNER" "$SECRETS"; chmod 600 "$SECRETS"
fi
# shellcheck disable=SC1090
. "$SECRETS"

echo "== 2/5 PostgreSQL → /mnt/ssd/postgresql"
PGV="$(ls /usr/lib/postgresql | sort -n | tail -1)"
DATA="/mnt/ssd/postgresql/$PGV/main"
if ! pg_lsclusters -h | awk '{print $1,$2,$6}' | grep -q "^$PGV main $DATA$"; then
  pg_lsclusters -h | grep -q "^$PGV main " && pg_dropcluster --stop "$PGV" main   # 安裝時自動建在 /var/lib 的空叢集
  install -d -o postgres -g postgres -m 700 /mnt/ssd/postgresql "/mnt/ssd/postgresql/$PGV"
  chown -R postgres:postgres /mnt/ssd/postgresql   # 前一次留下 root 擁有的資料夾，initdb（postgres 身分）會進不去
  # 上次初始化失敗留下的半成品（沒有登記成叢集）先改名放旁邊，不刪
  [ -e "$DATA" ] && mv "$DATA" "$DATA.failed-$(date +%Y%m%d%H%M%S)"
  pg_createcluster --locale=C.UTF-8 -d "$DATA" "$PGV" main
fi
cat > "/etc/postgresql/$PGV/main/conf.d/dylan.conf" <<EOF
listen_addresses = 'localhost'
max_connections = 200
shared_buffers = 8GB
effective_cache_size = 16GB
maintenance_work_mem = 1GB
work_mem = 16MB
wal_compression = on
random_page_cost = 1.1
effective_io_concurrency = 200
EOF
systemctl enable --now "postgresql@$PGV-main"
systemctl restart "postgresql@$PGV-main"
sudo -u postgres psql -qv ON_ERROR_STOP=1 -v pw="$PG_PASSWORD" <<'EOF'
SELECT format('CREATE ROLE dylan LOGIN PASSWORD %L', :'pw') WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='dylan') \gexec
SELECT format('ALTER ROLE dylan PASSWORD %L', :'pw') \gexec
SELECT 'CREATE DATABASE dylan OWNER dylan' WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname='dylan') \gexec
EOF

echo "== 3/5 Redis → /mnt/ssd/redis"
install -d -o redis -g redis -m 750 /mnt/ssd/redis
install -m 640 -o root -g redis /dev/null /etc/redis/dylan.conf
cat > /etc/redis/dylan.conf <<EOF
bind 127.0.0.1 -::1
protected-mode yes
dir /mnt/ssd/redis
maxmemory 4gb
maxmemory-policy volatile-lru
appendonly yes
appendfsync everysec
requirepass $REDIS_PASSWORD
EOF
grep -qx "include /etc/redis/dylan.conf" /etc/redis/redis.conf || echo "include /etc/redis/dylan.conf" >> /etc/redis/redis.conf
install -d /etc/systemd/system/redis-server.service.d
printf '[Service]\nReadWritePaths=/mnt/ssd/redis\n' > /etc/systemd/system/redis-server.service.d/dylan.conf
echo "vm.overcommit_memory = 1" > /etc/sysctl.d/60-redis.conf
sysctl -q -p /etc/sysctl.d/60-redis.conf
systemctl daemon-reload
systemctl enable redis-server
systemctl restart redis-server

echo "== 4/5 Kafka $KAFKA_VER（KRaft）→ /opt/kafka，日誌 /mnt/hdd/kafka-logs"
id kafka >/dev/null 2>&1 || useradd --system --home-dir /opt/kafka --shell /usr/sbin/nologin kafka
if [ ! -d "/opt/kafka_2.13-$KAFKA_VER" ]; then
  T="$(mktemp -d)"
  curl -fsSL -o "$T/$KAFKA_TGZ" "$KAFKA_URL"
  curl -fsSL -o "$T/sha512" "$KAFKA_URL.sha512"
  WANT="$(sed 's/^[^:]*://' "$T/sha512" | tr -d ' \n\r' | tr 'A-F' 'a-f')"
  GOT="$(sha512sum "$T/$KAFKA_TGZ" | cut -d' ' -f1)"
  [ "$WANT" = "$GOT" ] || { echo "Kafka 檔案 SHA-512 不符，停止"; rm -rf "$T"; exit 1; }
  tar -xzf "$T/$KAFKA_TGZ" -C /opt
  rm -rf "$T"
fi
ln -sfn "/opt/kafka_2.13-$KAFKA_VER" /opt/kafka
install -d -o kafka -g kafka -m 750 /mnt/hdd/kafka-logs /var/log/kafka
install -d /etc/kafka
cat > /etc/kafka/server.properties <<'EOF'
process.roles=broker,controller
node.id=1
controller.quorum.bootstrap.servers=127.0.0.1:9093
listeners=PLAINTEXT://127.0.0.1:9092,CONTROLLER://127.0.0.1:9093
advertised.listeners=PLAINTEXT://127.0.0.1:9092
controller.listener.names=CONTROLLER
inter.broker.listener.name=PLAINTEXT
listener.security.protocol.map=CONTROLLER:PLAINTEXT,PLAINTEXT:PLAINTEXT
log.dirs=/mnt/hdd/kafka-logs
num.partitions=3
offsets.topic.replication.factor=1
transaction.state.log.replication.factor=1
transaction.state.log.min.isr=1
share.coordinator.state.topic.replication.factor=1
share.coordinator.state.topic.min.isr=1
log.retention.hours=168
auto.create.topics.enable=false
EOF
if [ ! -f /mnt/hdd/kafka-logs/meta.properties ]; then
  sudo -u kafka LOG_DIR=/var/log/kafka /opt/kafka/bin/kafka-storage.sh format --standalone \
    -t "$(/opt/kafka/bin/kafka-storage.sh random-uuid)" -c /etc/kafka/server.properties
fi
cat > /etc/systemd/system/kafka.service <<'EOF'
[Unit]
Description=Apache Kafka (KRaft, single node, localhost only)
After=network.target

[Service]
User=kafka
Group=kafka
Environment="KAFKA_HEAP_OPTS=-Xms2G -Xmx2G"
Environment=LOG_DIR=/var/log/kafka
ExecStart=/opt/kafka/bin/kafka-server-start.sh /etc/kafka/server.properties
ExecStop=/opt/kafka/bin/kafka-server-stop.sh
Restart=on-failure
LimitNOFILE=100000

[Install]
WantedBy=multi-user.target
EOF
systemctl daemon-reload
systemctl enable --now kafka

echo "== 5/5 檢查"
sleep 8
systemctl is-active "postgresql@$PGV-main" redis-server kafka || true
ss -tlnp | grep -E ':(5432|6379|9092|9093) ' || true
echo "完成。密碼在 $SECRETS（只有 $OWNER 讀得到）。"
