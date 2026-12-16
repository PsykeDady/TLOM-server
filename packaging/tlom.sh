#!/usr/bin/env bash
# TLOM server launcher and controller (backend + PostgreSQL + Keycloak).
#
# Installed (or shipped in a bundle) twice, under two names:
#   tlom      start the services in the foreground and follow logs; Ctrl+C (or an
#             orderly tlomctl stop) stops the services this invocation started;
#             -b starts them in the background and leaves them running
#   tlomctl   explicit control: start|stop|restart|status|logs|reset-data|doctor
#
# The Player Client is a separate application (TLOM-flutter/) installed independently.
#
# Layout resolution (works for installed and extracted-bundle trees):
#   bundle:     <root>/tlom, <root>/app/quarkus-run.jar, <root>/runtime/...
#   local:      ~/.local/bin/tlom, ~/.local/lib/tlom/app/quarkus-run.jar
#   system:     /usr/local/bin/tlom, /usr/local/lib/tlom/app/quarkus-run.jar
#
# Runtime state (NEVER inside the install/bundle tree, so updates and uninstall keep it):
#   config: ~/.config/tlom/tlom.conf          (0600, ports + generated DB password)
#   data:   ~/.local/share/tlom/              (PostgreSQL cluster, Keycloak state, logs, pid/socket)
set -euo pipefail

SELF=$(readlink -f -- "${BASH_SOURCE[0]}")
SELF_DIR=$(dirname -- "$SELF")
NAME=$(basename -- "$SELF")

APP=${TLOM_APP_DIR:-}
resolve_app() {
	local candidate
	for candidate in "$SELF_DIR" "$SELF_DIR/../lib/tlom" "$SELF_DIR/../share/tlom"; do
		if [ -f "$candidate/app/quarkus-run.jar" ]; then
			(cd "$candidate" && pwd)
			return 0
		fi
	done
	return 1
}
APP=${APP:-$(resolve_app || true)}
if [ -z "$APP" ]; then
	printf 'tlom: cannot locate application files next to %s\n' "$SELF" >&2
	exit 1
fi

CONF=${TLOM_CONFIG:-${XDG_CONFIG_HOME:-$HOME/.config}/tlom/tlom.conf}

# Read saved settings first. Generated config uses defaults for unset environment values.
if [ -f "$CONF" ]; then
	# shellcheck disable=SC1090
	. "$CONF"
fi
: "${TLOM_HTTP_PORT:=18080}"
: "${TLOM_OIDC_PORT:=8180}"
: "${TLOM_DB_PORT:=15432}"
: "${TLOM_DB_NAME:=tlom}"
: "${TLOM_DB_USER:=tlom}"
: "${TLOM_DB_PASSWORD:=}"
: "${TLOM_JAVA:=}"
: "${TLOM_DATA_DIR:=${XDG_DATA_HOME:-$HOME/.local/share}/tlom}"

LOGS=$TLOM_DATA_DIR/logs
RUN=$TLOM_DATA_DIR/run
PGDATA=$TLOM_DATA_DIR/pg
PG_BIN=$APP/runtime/postgres/bin
KC_SH=$APP/runtime/keycloak/bin/kc.sh
KC_REALM_FILE=$APP/realm/tlom-realm.json
KC_CLIENT_FILE=$APP/realm/tlom-flutter-client.json
JAR=$APP/app/quarkus-run.jar
BASE_URL=http://127.0.0.1:$TLOM_HTTP_PORT
OIDC_URL=http://127.0.0.1:$TLOM_OIDC_PORT/realms/tlom

SERVER_PID=$RUN/server.pid
KC_PID=$RUN/keycloak.pid
FOREGROUND=0
STARTED_SERVER=0
STARTED_KEYCLOAK=0
STARTED_POSTGRES=0
LOG_FOLLOWER=

say() {
	printf '%s\n' "$*"
}
warn() {
	printf 'tlom: %s\n' "$*" >&2
}
die() {
	printf 'tlom: %s\n' "$*" >&2
	exit 1
}

fail_with_log() {
	local message=$1 log=$2
	if [ "$FOREGROUND" = 1 ] && [ -f "$log" ]; then
		tail -n 20 -- "$log" >&2 || true
	fi
	die "$message (see $log)"
}

port_open() {
	(exec 3<>"/dev/tcp/127.0.0.1/$1") 2>/dev/null
}

wait_port() {
	local port=$1 timeout=${2:-30} i=0
	while [ "$i" -lt "$((timeout * 4))" ]; do
		port_open "$port" && return 0
		i=$((i + 1))
		sleep 0.25
	done
	return 1
}

wait_http() {
	local url=$1 timeout=${2:-60} i=0
	while [ "$i" -lt "$((timeout * 4))" ]; do
		if curl -fsS -o /dev/null --max-time 3 "$url" 2>/dev/null; then
			return 0
		fi
		i=$((i + 1))
		sleep 0.25
	done
	return 1
}

pid_alive() {
	local file=$1
	[ -f "$file" ] || return 1
	local pid
	pid=$(cat "$file" 2>/dev/null || true)
	[[ "$pid" =~ ^[1-9][0-9]*$ && "$pid" != 1 ]] || return 1
	kill -0 "$pid" 2>/dev/null || return 1
	printf '%s' "$pid"
}

resolve_java() {
	local candidate=${TLOM_JAVA:-}
	if [ -z "$candidate" ] && [ -n "${JAVA_HOME:-}" ]; then
		candidate=$JAVA_HOME/bin/java
	fi
	if [ -z "$candidate" ] || [ ! -x "$candidate" ]; then
		candidate=$(command -v java || true)
	fi
	[ -n "$candidate" ] && [ -x "$candidate" ] || die "Java not found: install a JDK/JRE 21+ or set TLOM_JAVA in $CONF"
	local major
	major=$("$candidate" -version 2>&1 | head -1 | sed -E 's/.*version "([0-9]+).*/\1/')
	case $major in
		'' | *[!0-9]*) die "cannot read the Java version of $candidate" ;;
	esac
	[ "$major" -ge 21 ] || die "Java 21+ is required (found $major at $candidate); set TLOM_JAVA in $CONF"
	JAVA_BIN=$candidate
	JAVA_HOME_DIR=$(dirname -- "$(dirname -- "$(readlink -f -- "$candidate")")")
}

check_layout() {
	[ -f "$JAR" ] || die "missing $JAR (incomplete installation?)"
	[ -x "$PG_BIN/postgres" ] || die "missing bundled PostgreSQL in $PG_BIN"
	[ -x "$KC_SH" ] || die "missing bundled Keycloak in $APP/runtime/keycloak"
	[ -f "$KC_REALM_FILE" ] || die "missing realm file $KC_REALM_FILE"
	[ -f "$KC_CLIENT_FILE" ] || die "missing OIDC client file $KC_CLIENT_FILE"
	[ -n "$TLOM_DB_PASSWORD" ] || die "TLOM_DB_PASSWORD is empty: run the installer or tlomctl init-config"
}

ensure_dirs() {
	mkdir -p "$TLOM_DATA_DIR" "$LOGS" "$RUN"
	chmod 700 "$TLOM_DATA_DIR" "$RUN" 2>/dev/null || true
}

# ---- PostgreSQL (bundled portable build: initdb/pg_ctl/postgres only) -------------

init_postgres() {
	[ -d "$PGDATA" ] && return 0
	ensure_dirs
	local pwfile
	pwfile=$(mktemp)
	printf '%s' "$TLOM_DB_PASSWORD" >"$pwfile"
	if ! "$PG_BIN/initdb" -D "$PGDATA" -U "$TLOM_DB_USER" --encoding=UTF8 \
		--auth-local=trust --auth-host=scram-sha-256 --pwfile="$pwfile" >"$LOGS/initdb.log" 2>&1; then
		rm -f "$pwfile"
		fail_with_log "PostgreSQL initdb failed" "$LOGS/initdb.log"
	fi
	rm -f "$pwfile"
	# The portable build ships no psql/createdb: create both databases in single-user mode.
	if ! printf 'CREATE DATABASE "%s";\nCREATE DATABASE "keycloak";\n' "$TLOM_DB_NAME" \
		| "$PG_BIN/postgres" --single -D "$PGDATA" postgres >"$LOGS/createdb.log" 2>&1; then
		fail_with_log "cannot create the TLOM databases" "$LOGS/createdb.log"
	fi
}

start_postgres() {
	if "$PG_BIN/pg_ctl" -D "$PGDATA" status >/dev/null 2>&1; then
		say "postgres   already running on port $TLOM_DB_PORT"
		return 0
	fi
	port_open "$TLOM_DB_PORT" && die "port $TLOM_DB_PORT is already used by another process"
	STARTED_POSTGRES=1
	"$PG_BIN/pg_ctl" -D "$PGDATA" -l "$LOGS/postgres.log" -w -t 30 \
		-o "-p $TLOM_DB_PORT -k $RUN -c listen_addresses=127.0.0.1" start >/dev/null \
		|| fail_with_log "PostgreSQL failed to start" "$LOGS/postgres.log"
	wait_port "$TLOM_DB_PORT" 30 || die "PostgreSQL is not accepting connections on $TLOM_DB_PORT"
	say "postgres   started on 127.0.0.1:$TLOM_DB_PORT"
}

stop_postgres() {
	"$PG_BIN/pg_ctl" -D "$PGDATA" status >/dev/null 2>&1 || return 0
	"$PG_BIN/pg_ctl" -D "$PGDATA" -m fast -w -t 30 stop || return 1
	say "postgres   stopped"
}

# ---- Keycloak (bundled distribution, state in the bundled PostgreSQL) --------------

KC_DB_ARGS() {
	printf '%s\n' --db=postgres \
		--db-url="jdbc:postgresql://127.0.0.1:$TLOM_DB_PORT/keycloak" \
		--db-username="$TLOM_DB_USER" --db-password="$TLOM_DB_PASSWORD"
}

import_realm() {
	local marker=$TLOM_DATA_DIR/.realm-imported hash
	hash=$(sha256sum "$KC_REALM_FILE" | cut -d' ' -f1)
	if [ -f "$marker" ] && [ "$(cat "$marker")" = "$hash" ]; then
		return 0
	fi
	mapfile -t db_args < <(KC_DB_ARGS)
	if ! JAVA_HOME=$JAVA_HOME_DIR "$KC_SH" import --file "$KC_REALM_FILE" --override=false "${db_args[@]}" \
		--log-level=warn >"$LOGS/keycloak-import.log" 2>&1; then
		fail_with_log "Keycloak realm import failed" "$LOGS/keycloak-import.log"
	fi
	printf '%s' "$hash" >"$marker"
	say "keycloak   realm 'tlom' imported"
}

# The realm import never changes an existing realm, so installations created before the
# Flutter client lack its OIDC client 'tlom-flutter'. It is created/updated through the
# admin REST API with a one-shot admin service account (added offline, deleted afterwards).
# Done once per client definition: the marker stores the hash of the applied file.
client_marker() {
	printf '%s' "$TLOM_DATA_DIR/.client-tlom-flutter"
}

client_registration_pending() {
	local marker
	marker=$(client_marker)
	if [ -f "$marker" ] && [ "$(cat "$marker")" = "$(sha256sum "$KC_CLIENT_FILE" | cut -d' ' -f1)" ]; then
		return 1
	fi
	return 0
}

SETUP_CLIENT=
SETUP_SECRET=
add_setup_account() {
	SETUP_CLIENT=tlom-setup-$(head -c 6 /dev/urandom | od -An -tx1 | tr -d ' \n')
	SETUP_SECRET=$(head -c 32 /dev/urandom | od -An -tx1 | tr -d ' \n')
	mapfile -t db_args < <(KC_DB_ARGS)
	if ! TLOM_SETUP_SECRET=$SETUP_SECRET JAVA_HOME=$JAVA_HOME_DIR "$KC_SH" bootstrap-admin service \
		--client-id "$SETUP_CLIENT" --client-secret:env TLOM_SETUP_SECRET --no-prompt "${db_args[@]}" \
		--log-level=warn >"$LOGS/keycloak-setup.log" 2>&1; then
		fail_with_log "cannot prepare the Keycloak client registration" "$LOGS/keycloak-setup.log"
	fi
}

# First string value of a field in a compact JSON document read from stdin.
json_field() {
	sed -n "s/.*\"$1\":\"\([^\"]*\)\".*/\1/p" | head -1
}

register_flutter_client() {
	local kc=http://127.0.0.1:$TLOM_OIDC_PORT token api id setup_id status=0
	token=$(curl -fsS --max-time 20 "$kc/realms/master/protocol/openid-connect/token" \
		-d grant_type=client_credentials -d "client_id=$SETUP_CLIENT" --data-urlencode "client_secret=$SETUP_SECRET" \
		| json_field access_token) || true
	if [ -z "$token" ]; then
		warn "Keycloak refused the setup account; the Player Client login may fail"
		return 1
	fi
	api=$kc/admin/realms/tlom/clients
	id=$(curl -fsS --max-time 20 -H "Authorization: Bearer $token" "$api?clientId=tlom-flutter" \
		| sed -n 's/^\[{"id":"\([^"]*\)".*/\1/p') || true
	if [ -n "$id" ]; then
		curl -fsS --max-time 20 -o /dev/null -X PUT -H "Authorization: Bearer $token" \
			-H 'Content-Type: application/json' --data @"$KC_CLIENT_FILE" "$api/$id" || status=1
	else
		curl -fsS --max-time 20 -o /dev/null -X POST -H "Authorization: Bearer $token" \
			-H 'Content-Type: application/json' --data @"$KC_CLIENT_FILE" "$api" || status=1
	fi
	# Always remove the temporary admin account, also when the registration failed.
	setup_id=$(curl -fsS --max-time 20 -H "Authorization: Bearer $token" \
		"$kc/admin/realms/master/clients?clientId=$SETUP_CLIENT" | sed -n 's/^\[{"id":"\([^"]*\)".*/\1/p') || true
	if [ -z "$setup_id" ] || ! curl -fsS --max-time 20 -o /dev/null -X DELETE \
		-H "Authorization: Bearer $token" "$kc/admin/realms/master/clients/$setup_id"; then
		warn "could not delete the temporary Keycloak admin client $SETUP_CLIENT (master realm): remove it manually"
	fi
	SETUP_SECRET=
	if [ "$status" != 0 ]; then
		warn "could not register the OIDC client tlom-flutter; the Player Client login may fail"
		return 1
	fi
	sha256sum "$KC_CLIENT_FILE" | cut -d' ' -f1 >"$(client_marker)"
	say "keycloak   OIDC client 'tlom-flutter' registered"
}

start_keycloak() {
	if pid_alive "$KC_PID" >/dev/null; then
		say "keycloak   already running on port $TLOM_OIDC_PORT"
		if client_registration_pending; then
			warn "the OIDC client tlom-flutter is not registered yet: run 'tlomctl restart'"
		fi
		return 0
	fi
	port_open "$TLOM_OIDC_PORT" && die "port $TLOM_OIDC_PORT is already used by another process"
	import_realm
	local register=0
	if client_registration_pending; then
		register=1
		add_setup_account
	fi
	mapfile -t db_args < <(KC_DB_ARGS)
	JAVA_HOME=$JAVA_HOME_DIR nohup "$KC_SH" start-dev "${db_args[@]}" \
		--http-host=127.0.0.1 --http-port="$TLOM_OIDC_PORT" --hostname-strict=false \
		--log-level=warn --log-console-color=false >>"$LOGS/keycloak.log" 2>&1 &
	printf '%s' $! >"$KC_PID"
	STARTED_KEYCLOAK=1
	if ! wait_http "http://127.0.0.1:$TLOM_OIDC_PORT/realms/tlom" 120; then
		stop_keycloak || true
		fail_with_log "Keycloak did not become ready" "$LOGS/keycloak.log"
	fi
	say "keycloak   started on $OIDC_URL"
	if [ "$register" = 1 ]; then
		register_flutter_client || true
	fi
}

stop_keycloak() {
	stop_process "$KC_PID" keycloak 80 '*/runtime/keycloak/*QuarkusEntryPoint*'
}

# ---- TLOM server (REST API) -------------------------------------------------------

start_server() {
	if pid_alive "$SERVER_PID" >/dev/null; then
		say "server     already running on port $TLOM_HTTP_PORT"
		return 0
	fi
	port_open "$TLOM_HTTP_PORT" && die "port $TLOM_HTTP_PORT is already used by another process"
	TLOM_DB_URL="jdbc:postgresql://127.0.0.1:$TLOM_DB_PORT/$TLOM_DB_NAME" \
		TLOM_DB_USERNAME=$TLOM_DB_USER \
		TLOM_DB_PASSWORD=$TLOM_DB_PASSWORD \
		TLOM_OIDC_AUTH_SERVER_URL=$OIDC_URL \
		QUARKUS_HTTP_HOST=127.0.0.1 \
		QUARKUS_HTTP_PORT=$TLOM_HTTP_PORT \
		QUARKUS_LOG_CONSOLE_COLOR=false \
		nohup "$JAVA_BIN" -Dfile.encoding=UTF-8 -jar "$JAR" >>"$LOGS/server.log" 2>&1 &
	printf '%s' $! >"$SERVER_PID"
	STARTED_SERVER=1
	if ! wait_http "$BASE_URL/api/v1/packages" 120; then
		stop_server || true
		fail_with_log "TLOM server did not become ready" "$LOGS/server.log"
	fi
	say "server     started on $BASE_URL"
}

stop_server() {
	stop_process "$SERVER_PID" server 60 '*-jar */app/quarkus-run.jar*'
}

stop_process() {
	local file=$1 service=$2 attempts=$3 expected=$4 pid state command i
	pid=$(pid_alive "$file") || {
		rm -f -- "$file"
		return 0
	}
	# Verify the recorded PID before sending a signal in case it has been reused.
	read -r state command < <(ps -p "$pid" -o stat= -o args=) || state=
	if [[ -z "$state" || "$state" == Z* ]]; then
		rm -f -- "$file"
		return 0
	fi
	if [[ "$command" != $expected ]]; then
		warn "$service PID $pid does not identify a TLOM process ($file)"
		return 1
	fi
	kill -TERM "$pid" 2>/dev/null || true
	for ((i = 0; i < attempts; i++)); do
		state=$(ps -p "$pid" -o stat= 2>/dev/null) || break
		[[ "$state" == Z* ]] && break
		sleep 0.25
	done
	if [ "$i" = "$attempts" ]; then
		warn "$service (PID $pid) did not stop; kept $file"
		return 1
	fi
	rm -f -- "$file"
	say "$service stopped"
}

# ---- commands --------------------------------------------------------------------

cmd_start() {
	if [ ! -f "$CONF" ]; then
		cmd_init_config
		# shellcheck disable=SC1090
		. "$CONF"
	fi
	check_layout
	resolve_java
	ensure_dirs
	if [ "$FOREGROUND" = 1 ]; then
		local logs=("$LOGS/postgres.log" "$LOGS/keycloak.log" "$LOGS/server.log"
			"$LOGS/initdb.log" "$LOGS/createdb.log" "$LOGS/keycloak-import.log")
		touch "${logs[@]}"
		tail -n 0 -F -- "${logs[@]}" &
		LOG_FOLLOWER=$!
	fi
	init_postgres
	start_postgres
	start_keycloak
	start_server
	say ""
	say "TLOM server is up:"
	say "  api      $BASE_URL/api/v1"
	say "  oidc     $OIDC_URL"
	say "  logs     $LOGS"
	return 0
}

cmd_stop() {
	stop_server || return 1
	stop_keycloak || return 1
	stop_postgres || return 1
}

finish_foreground() {
	local result=$?
	trap - EXIT
	trap '' INT TERM HUP

	if [ "$STARTED_SERVER" = 1 ]; then
		stop_server || result=1
	fi
	if [ "$STARTED_KEYCLOAK" = 1 ]; then
		stop_keycloak || result=1
	fi
	if [ "$STARTED_POSTGRES" = 1 ]; then
		stop_postgres || result=1
	fi
	if [ -n "$LOG_FOLLOWER" ]; then
		kill "$LOG_FOLLOWER" 2>/dev/null || true
		wait "$LOG_FOLLOWER" 2>/dev/null || true
	fi
	exit "$result"
}

cmd_foreground() {
	FOREGROUND=1
	trap finish_foreground EXIT
	trap 'exit 130' INT
	trap 'exit 143' TERM
	trap 'exit 129' HUP

	cmd_start
	say "Following live logs. Press Ctrl+C to exit."
	while :; do
		# tlomctl stop removes the server PID file during an orderly shutdown.
		if [ ! -f "$SERVER_PID" ]; then
			STARTED_SERVER=0 STARTED_KEYCLOAK=0 STARTED_POSTGRES=0
			return 0
		fi
		pid_alive "$SERVER_PID" >/dev/null || fail_with_log "TLOM server exited" "$LOGS/server.log"
		pid_alive "$KC_PID" >/dev/null || fail_with_log "Keycloak exited" "$LOGS/keycloak.log"
		"$PG_BIN/pg_ctl" -D "$PGDATA" status >/dev/null 2>&1 || fail_with_log "PostgreSQL exited" "$LOGS/postgres.log"
		sleep 1
	done
}

prepare_update() {
	local target data database config port
	target=$(readlink -m -- "$1")
	data=$(readlink -m -- "$TLOM_DATA_DIR")
	database=$(readlink -m -- "$PGDATA")
	config=$(readlink -m -- "$CONF")
	case "$data/" in "$target/"*) die "the install tree contains the data directory: $data" ;; esac
	case "$database/" in "$target/"*) die "the install tree contains the database: $database" ;; esac
	case "$config/" in "$target/"*) die "the install tree contains the saved configuration: $config" ;; esac

	cmd_stop || die "the running installation could not be stopped"
	for port in "$TLOM_HTTP_PORT" "$TLOM_OIDC_PORT" "$TLOM_DB_PORT"; do
		if port_open "$port"; then
			die "port $port is still in use; installation left in place"
		fi
	done
	rm -rf -- "$LOGS" "$RUN"
}

cmd_status() {
	printf 'app        %s\n' "$APP"
	printf 'config     %s%s\n' "$CONF" "$([ -f "$CONF" ] || printf ' (missing)')"
	printf 'data       %s\n' "$TLOM_DATA_DIR"
	printf 'version    %s\n' "$(cat "$APP/version" 2>/dev/null || echo unknown)"
	resolve_java
	printf 'java       %s\n' "$JAVA_BIN"
	if "$PG_BIN/pg_ctl" -D "$PGDATA" status >/dev/null 2>&1; then
		printf 'postgres   running  127.0.0.1:%s\n' "$TLOM_DB_PORT"
	else
		printf 'postgres   stopped  (127.0.0.1:%s)\n' "$TLOM_DB_PORT"
	fi
	if pid_alive "$KC_PID" >/dev/null; then
		printf 'keycloak   running  %s\n' "$OIDC_URL"
	else
		printf 'keycloak   stopped  (%s)\n' "$OIDC_URL"
	fi
	if pid_alive "$SERVER_PID" >/dev/null; then
		printf 'server     running  %s\n' "$BASE_URL/"
	else
		printf 'server     stopped  (%s)\n' "$BASE_URL/"
	fi
	return 0
}

cmd_logs() {
	local which=${1:-server}
	case $which in
		server) tail -n 200 -f "$LOGS/server.log" ;;
		keycloak) tail -n 200 -f "$LOGS/keycloak.log" ;;
		postgres) tail -n 200 -f "$LOGS/postgres.log" ;;
		*) die "unknown log '$which' (server|keycloak|postgres)" ;;
	esac
}

cmd_reset_data() {
	if [ "${1:-}" != "--yes" ]; then
		say "This deletes the TLOM database (players, packages, parties, challenges, ledger)."
		say "Run: tlomctl reset-data --yes"
		return 1
	fi
	cmd_stop || return 1
	rm -rf "$TLOM_DATA_DIR"
	say "data       removed $TLOM_DATA_DIR (recreated on next start)"
}

cmd_doctor() {
	say "app        $APP"
	[ -f "$JAR" ] && say "jar        ok" || warn "missing $JAR"
	[ -x "$PG_BIN/postgres" ] && say "postgres   ok" || warn "missing $PG_BIN/postgres"
	[ -x "$KC_SH" ] && say "keycloak   ok" || warn "missing $KC_SH"
	[ -f "$KC_REALM_FILE" ] && say "realm      ok" || warn "missing $KC_REALM_FILE"
	if [ -f "$KC_CLIENT_FILE" ] && client_registration_pending; then
		say "oidc       client tlom-flutter not registered yet (done at the next Keycloak start)"
	else
		say "oidc       client tlom-flutter registered"
	fi
	[ -f "$CONF" ] && say "config     ok" || warn "config missing: $CONF (run installer or tlomctl init-config)"
	resolve_java
	say "java       $JAVA_BIN"
	local port
	for port in "$TLOM_HTTP_PORT" "$TLOM_OIDC_PORT" "$TLOM_DB_PORT"; do
		if port_open "$port"; then
			say "port $port  in use"
		else
			say "port $port  free"
		fi
	done
	df -h "$TLOM_DATA_DIR" 2>/dev/null | tail -1 || true
}

cmd_init_config() {
	[ -f "$CONF" ] && die "config already exists: $CONF"
	mkdir -p "$(dirname "$CONF")"
	umask 077
	cat >"$CONF" <<EOF
# TLOM server configuration (generated by \`tlomctl init-config\`).
# Ports are loopback-only; the database password is generated per machine.
: "\${TLOM_HTTP_PORT:=18080}"
: "\${TLOM_OIDC_PORT:=8180}"
: "\${TLOM_DB_PORT:=15432}"
: "\${TLOM_DB_NAME:=tlom}"
: "\${TLOM_DB_USER:=tlom}"
: "\${TLOM_DB_PASSWORD:=$(head -c 24 /dev/urandom | base64 | tr -d '/+=')}"
: "\${TLOM_JAVA:=}"
EOF
	say "config     written $CONF"
}

usage() {
	cat <<'EOF'
TLOM server — backend + PostgreSQL + Keycloak (local test package)

  tlom                    start the services in the foreground and follow logs; Ctrl+C
                          stops the services started by this command
  tlom -b, --background   start the services and leave them running in the background
  tlomctl start            start PostgreSQL, Keycloak and the TLOM server
  tlomctl stop             stop the TLOM server, Keycloak and PostgreSQL
  tlomctl restart          stop, then start
  tlomctl status           show versions, ports and component state
  tlomctl logs [server|keycloak|postgres]
  tlomctl reset-data --yes delete the local database (players, ledger, parties, challenges)
  tlomctl doctor           check files, Java and ports
  tlomctl init-config      create ~/.config/tlom/tlom.conf (bundle extracts only)
  tlomctl version
  tlomctl help

The Player Client is installed separately from TLOM-flutter/.
Configuration: ~/.config/tlom/tlom.conf (override with TLOM_CONFIG).
Data, logs and pid files: ~/.local/share/tlom (override with TLOM_DATA_DIR).
All services listen on 127.0.0.1 only.
EOF
}

case $NAME in
	tlom)
		case ${1:-} in
			-h | --help) usage ;;
			-v | --version) cat "$APP/version" 2>/dev/null || echo unknown ;;
			-b | --background) cmd_start ;;
			"") cmd_foreground ;;
			*) die "unknown option '$1' (try --help)" ;;
		esac
		;;
	*)
		cmd=${1:-help}
		[ $# -gt 0 ] && shift
		case $cmd in
			start) cmd_start ;;
			stop) cmd_stop ;;
			prepare-update) prepare_update "${1:?missing installation path}" ;;
			restart) cmd_stop && cmd_start ;;
			status) cmd_status ;;
			logs) cmd_logs "${1:-server}" ;;
			reset-data) cmd_reset_data "${1:-}" ;;
			doctor) cmd_doctor ;;
			init-config) cmd_init_config ;;
			version) cat "$APP/version" 2>/dev/null || echo unknown ;;
			help | -h | --help) usage ;;
			*)
				usage
				exit 1
				;;
		esac
		;;
esac
