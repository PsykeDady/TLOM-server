#!/usr/bin/env bash
# TLOM server installer — builds and installs (or packages) the backend services only.
#
#   ./install.sh               system-wide install into /usr/local (sudo only to copy files)
#   ./install.sh --local       per-user install into ~/.local (never uses sudo)
#   ./install.sh --bundle      build a relocatable, folder + tar.gz package under dist/
#   ./install.sh -U            uninstall what this installer recorded (data/config are kept)
#
# Installs a systemd user unit (~/.config/systemd/user/tlom.service) by default;
# use --no-systemd to skip it. Extracted bundles contain this script and install
# from the prebuilt tree without building or downloading anything.
#
# What it builds:
#   app/                        Quarkus fast-jar (REST API on loopback)
#   runtime/postgres/           portable PostgreSQL 16 (initdb/pg_ctl/postgres)
#   runtime/keycloak/           Keycloak distribution (local OIDC, realm 'tlom')
#   realm/                      Keycloak realm + standalone tlom-flutter OIDC client definition
#
# The Player Client is a separate application with its own installer (TLOM-flutter/install.sh).
# Everything runs on 127.0.0.1 as the current user; the PostgreSQL cluster, Keycloak
# state live in ~/.local/share/tlom. Updates discard generated logs and PID/socket files.
set -euo pipefail

ROOT=$(cd "$(dirname -- "$(readlink -f -- "$0")")" && pwd)
CACHE=${XDG_CACHE_HOME:-$HOME/.cache}/tlom
DOWNLOADS=$CACHE/downloads
BUILD=$CACHE/install-build
STAGE=$BUILD/stage

BUNDLE_SOURCE=0
if [ -f "$ROOT/app/quarkus-run.jar" ] && [ -d "$ROOT/runtime" ] && [ -d "$ROOT/realm" ] && [ ! -f "$ROOT/pom.xml" ]; then
	BUNDLE_SOURCE=1
fi

VERSION=
if [ -f "$ROOT/version" ] && [ "$BUNDLE_SOURCE" = 1 ]; then
	VERSION=$(cat "$ROOT/version")
fi
VERSION=${TLOM_VERSION:-${VERSION:-1.0.0}}
PG_VERSION=${TLOM_POSTGRES_VERSION:-16.15.0}
KC_VERSION=${TLOM_KEYCLOAK_VERSION:-26.4.0}
MAVEN_REPO=${TLOM_MAVEN_REPO:-https://repo1.maven.org/maven2}
ARCH=$(uname -m)

HTTP_PORT=${TLOM_HTTP_PORT:-18080}
OIDC_PORT=${TLOM_OIDC_PORT:-8180}
DB_PORT=${TLOM_DB_PORT:-15432}

LOCAL=0
PREFIX=
UNINSTALL=0
PORT_OPTIONS=()
DRY_RUN=0
NO_BUILD=0
BUNDLE=0
SYSTEMD=1
PACKAGE_DIR=
LAUNCHER_TLOM=
LAUNCHER_TLOMCTL=
WORK=

say() {
	printf '%s\n' "$*"
}
step() {
	printf '\n==> %s\n' "$*"
}
warn() {
	printf 'tlom: %s\n' "$*" >&2
}
die() {
	printf 'tlom: %s\n' "$*" >&2
	exit 1
}

usage() {
	cat <<'EOF'
TLOM server installer — backend + PostgreSQL + Keycloak for Linux (local test package)

Usage: ./install.sh [options]

  (none)                 install system-wide into /usr/local (sudo only to copy files)
  --local                install for the current user (~/.local), never uses sudo
  --prefix=DIR           install under DIR (default /usr/local)
  --bundle               do not install: build dist/tlom-server-<version>-linux-<arch>/ plus a .tar.gz
  -U, --uninstall        remove the files this installer recorded (config and data are kept)
  --no-build             reuse the previously built Quarkus application
  --systemd              install/enable the systemd user unit (default)
  --no-systemd           do not install the systemd user unit
  --dry-run              print what would happen and exit
  --http-port=PORT       API port (default 18080)
  --oidc-port=PORT       Keycloak port (default 8180)
  --db-port=PORT         PostgreSQL port (default 15432)
  -h, --help             this help

Build requirements: a Java 21+ JDK, curl, unzip, tar, python3.
Runtime requirements: Java 21+, curl.
There are no system PostgreSQL or Keycloak packages to install: both services are bundled and
run as your user on loopback only (test artifact, not a production deployment).

After installing:
  tlom                   start the services in the foreground and follow logs (Ctrl+C stops them)
  tlom -b, --background  start the services and leave them running
  tlomctl status|stop|restart|logs|reset-data|doctor
  systemctl --user start|stop|status tlom   (when the user unit is enabled)

The Player Client is installed separately with TLOM-flutter/install.sh.

Files:      <prefix>/bin/tlom, <prefix>/bin/tlomctl, <prefix>/lib/tlom
Systemd:    ~/.config/systemd/user/tlom.service (user unit; --no-systemd to skip)
User state: ~/.config/tlom/tlom.conf, ~/.local/share/tlom (PostgreSQL data, logs)
EOF
}

for arg in "$@"; do
	case $arg in
		--local) LOCAL=1 ;;
		--prefix=*) PREFIX=${arg#*=} ;;
		-U | --uninstall) UNINSTALL=1 ;;
		--bundle) BUNDLE=1 ;;
		--no-build) NO_BUILD=1 ;;
		--systemd) SYSTEMD=1 ;;
		--no-systemd) SYSTEMD=0 ;;
		--dry-run) DRY_RUN=1 ;;
		--http-port=*)
			HTTP_PORT=${arg#*=}
			PORT_OPTIONS+=(HTTP_PORT)
			;;
		--oidc-port=*)
			OIDC_PORT=${arg#*=}
			PORT_OPTIONS+=(OIDC_PORT)
			;;
		--db-port=*)
			DB_PORT=${arg#*=}
			PORT_OPTIONS+=(DB_PORT)
			;;
		-h | --help)
			usage
			exit 0
			;;
		*) die "unknown option '$arg' (try --help)" ;;
	esac
done

if [ -n "$PREFIX" ] && [ "$LOCAL" = 1 ]; then
	die "--local and --prefix are mutually exclusive"
fi
if [ "$LOCAL" = 1 ] && [ -z "$PREFIX" ]; then
	PREFIX=$HOME/.local
fi
PREFIX=${PREFIX:-/usr/local}
PREFIX=$(cd "$PREFIX" 2>/dev/null && pwd || printf '%s' "$PREFIX")

BIN_DIR=$PREFIX/bin
APP_DIR=$PREFIX/lib/tlom
CONF_DIR=${XDG_CONFIG_HOME:-$HOME/.config}/tlom
CONF=${TLOM_CONFIG:-$CONF_DIR/tlom.conf}
CONF_DIR=$(dirname -- "$CONF")
UNIT_DIR=${XDG_CONFIG_HOME:-$HOME/.config}/systemd/user
UNIT_FILE=$UNIT_DIR/tlom.service

if [ "$BUNDLE" = 0 ] && [ -f "$CONF" ]; then
	configured_ports=$(
		# shellcheck disable=SC1090
		. "$CONF"
		printf '%s %s %s' "${TLOM_HTTP_PORT:-18080}" "${TLOM_OIDC_PORT:-8180}" "${TLOM_DB_PORT:-15432}"
	)
	read -r saved_http saved_oidc saved_db <<<"$configured_ports"
	for option in "${PORT_OPTIONS[@]}"; do
		case "$option" in
			HTTP_PORT) saved=$saved_http ;;
			OIDC_PORT) saved=$saved_oidc ;;
			DB_PORT) saved=$saved_db ;;
		esac
		[ "${!option}" = "$saved" ] || die "$option differs from $CONF; update the saved runtime settings first"
	done
	HTTP_PORT=$saved_http OIDC_PORT=$saved_oidc DB_PORT=$saved_db
fi

NEED_SUDO=0
if [ "$LOCAL" = 0 ] && [ "$(id -u)" -ne 0 ] && [ "$BUNDLE" = 0 ]; then
	NEED_SUDO=1
fi
as_root() {
	if [ "$NEED_SUDO" = 1 ]; then
		sudo "$@"
	else
		"$@"
	fi
}

require_cmd() {
	command -v "$1" >/dev/null 2>&1 || die "missing '$1': $2"
}

require_java() {
	local candidate=${TLOM_JAVA:-}
	if [ -z "$candidate" ] && [ -n "${JAVA_HOME:-}" ]; then
		candidate=$JAVA_HOME/bin/java
	fi
	if [ -z "$candidate" ] || [ ! -x "$candidate" ]; then
		candidate=$(command -v java || true)
	fi
	[ -n "$candidate" ] && [ -x "$candidate" ] \
		|| die "Java 21+ not found (Arch: pacman -S jdk21-openjdk, Fedora: dnf install java-21-openjdk-devel, Debian: apt install openjdk-21-jdk)"
	local major
	major=$("$candidate" -version 2>&1 | head -1 | sed -E 's/.*version "([0-9]+).*/\1/')
	[ -n "$major" ] && [ "$major" -ge 21 ] 2>/dev/null \
		|| die "Java 21+ required, found '$major' at $candidate (set TLOM_JAVA to a Java 21+ executable)"
	JAVA_BIN=$(readlink -f -- "$candidate")
	JAVA_HOME_DIR=$(dirname -- "$(dirname -- "$JAVA_BIN")")
}

fetch() {
	local url=$1 dest=$2
	[ -s "$dest" ] && {
		say "cached     $(basename -- "$dest")"
		return 0
	}
	mkdir -p "$(dirname -- "$dest")"
	say "download   $url"
	# shellcheck disable=SC2086
	curl -fsSL --retry 3 ${TLOM_CURL_OPTS:-} -o "$dest.part" "$url" || die "download failed: $url"
	mv "$dest.part" "$dest"
}

make_work() {
	[ -n "$WORK" ] && return 0
	WORK=$(mktemp -d)
	trap 'rm -rf -- "$WORK"' EXIT
	mkdir -p "$WORK/lists"
}

build_backend() {
	step "Building the backend (TLOM-server/)"
	(
		cd "$ROOT"
		JAVA_HOME=$JAVA_HOME_DIR ./mvnw -B -DskipTests clean package
	) || die "backend build failed"
	[ -f "$ROOT/target/quarkus-app/quarkus-run.jar" ] || die "backend build produced no quarkus-run.jar"
}

# The launcher registers this client on realms imported before it existed (the realm
# import never changes an existing realm), so it ships as a standalone file too.
extract_flutter_client() {
	python3 - "$1" "$2" <<'PY'
import json
import sys

with open(sys.argv[1], encoding="utf-8") as handle:
    realm = json.load(handle)
clients = [client for client in realm.get("clients", []) if client.get("clientId") == "tlom-flutter"]
if len(clients) != 1:
    sys.exit("the realm file does not define the client tlom-flutter")
with open(sys.argv[2], "w", encoding="utf-8") as handle:
    json.dump(clients[0], handle, separators=(",", ":"))
    handle.write("\n")
PY
}

assemble_stage() {
	step "Assembling the package tree"
	rm -rf "$STAGE"
	mkdir -p "$STAGE/app" "$STAGE/runtime/postgres" "$STAGE/realm" "$STAGE/bin"

	cp -a "$ROOT/target/quarkus-app/." "$STAGE/app/"

	local tmp
	tmp=$(mktemp -d)

	# portable PostgreSQL 16
	unzip -p "$DOWNLOADS/embedded-postgres-binaries-linux-amd64-$PG_VERSION.jar" \
		postgres-linux-x86_64.txz >"$tmp/postgres.txz" || die "cannot extract the PostgreSQL archive"
	tar -xJf "$tmp/postgres.txz" -C "$STAGE/runtime/postgres"

	# Keycloak distribution
	unzip -q "$DOWNLOADS/keycloak-quarkus-dist-$KC_VERSION.zip" -d "$tmp/keycloak"
	local kc
	kc=$(find "$tmp/keycloak" -mindepth 1 -maxdepth 1 -type d | head -1)
	[ -n "$kc" ] || die "cannot find the Keycloak directory in the archive"
	mv "$kc" "$STAGE/runtime/keycloak"

	cp "$ROOT/src/main/resources/tlom-realm.json" "$STAGE/realm/tlom-realm.json"
	extract_flutter_client "$STAGE/realm/tlom-realm.json" "$STAGE/realm/tlom-flutter-client.json" \
		|| die "cannot prepare the OIDC client definition"

	install -m 0755 "$ROOT/packaging/tlom.sh" "$STAGE/bin/tlom"
	install -m 0755 "$ROOT/packaging/tlom.sh" "$STAGE/bin/tlomctl"
	printf '%s\n' "$VERSION" >"$STAGE/version"

	rm -rf "$tmp"
}

record_install_list() {
	(
		cd "$PACKAGE_DIR"
		find app runtime realm \( -type f -o -type l \)
		printf '%s\n' version
	) | sed "s#^#$APP_DIR/#" >"$WORK/lists/app-files.txt"
	{
		cat "$WORK/lists/app-files.txt"
		printf '%s\n' "$APP_DIR/installed-files.txt" "$BIN_DIR/tlom" "$BIN_DIR/tlomctl"
		[ "$SYSTEMD" = 1 ] && printf '%s\n' "$UNIT_FILE"
	} >"$WORK/lists/installed-files.txt"
}

write_config() {
	[ -f "$CONF" ] && {
		say "config     kept $CONF"
		return 0
	}
	mkdir -p "$CONF_DIR"
	umask 077
	cat >"$CONF" <<EOF
# TLOM server configuration (generated by install.sh).
# All services listen on 127.0.0.1 only; the password protects the local cluster.
: "\${TLOM_HTTP_PORT:=$HTTP_PORT}"
: "\${TLOM_OIDC_PORT:=$OIDC_PORT}"
: "\${TLOM_DB_PORT:=$DB_PORT}"
: "\${TLOM_DB_NAME:=tlom}"
: "\${TLOM_DB_USER:=tlom}"
: "\${TLOM_DB_PASSWORD:=$(head -c 24 /dev/urandom | base64 | tr -d '/+=')}"
: "\${TLOM_JAVA:=$JAVA_BIN}"
EOF
	chmod 600 "$CONF"
	say "config     written $CONF"
}

install_stage() {
	step "Installing into $PREFIX"
	as_root mkdir -p "$(dirname -- "$APP_DIR")" "$BIN_DIR"

	local holding
	holding=$(as_root mktemp -d "$APP_DIR.install.XXXXXX")
	if ! as_root mkdir "$holding/new" \
		|| ! as_root cp -a "$PACKAGE_DIR/app" "$PACKAGE_DIR/runtime" "$PACKAGE_DIR/realm" "$PACKAGE_DIR/version" "$holding/new/" \
		|| ! as_root install -m 0644 "$WORK/lists/installed-files.txt" "$holding/new/installed-files.txt"; then
		as_root rm -rf -- "$holding"
		die "could not stage installation under $PREFIX"
	fi

	if [ -e "$APP_DIR" ] || [ -L "$APP_DIR" ]; then
		if ! as_root mv -T -- "$APP_DIR" "$holding/previous"; then
			as_root rm -rf -- "$holding"
			die "could not move the previous installation"
		fi
	fi
	if ! as_root mv -T -- "$holding/new" "$APP_DIR"; then
		if [ -e "$holding/previous" ] || [ -L "$holding/previous" ]; then
			as_root mv -T -- "$holding/previous" "$APP_DIR" || die "previous installation saved at $holding/previous"
		fi
		as_root rm -rf -- "$holding"
		die "could not activate the staged installation"
	fi

	as_root install -m 0755 "$LAUNCHER_TLOM" "$BIN_DIR/tlom"
	as_root install -m 0755 "$LAUNCHER_TLOMCTL" "$BIN_DIR/tlomctl"
	as_root rm -rf -- "$holding"
}

write_systemd_unit() {
	[ "$SYSTEMD" = 1 ] || {
		say "systemd    skipped (--no-systemd)"
		return 0
	}
	mkdir -p "$UNIT_DIR"
	cat >"$UNIT_FILE.tmp" <<EOF
[Unit]
Description=TLOM server (PostgreSQL, Keycloak, API)
After=network.target

[Service]
Type=simple
ExecStart="$BIN_DIR/tlom"
ExecStop="$BIN_DIR/tlomctl" stop
Restart=on-failure
RestartSec=5

[Install]
WantedBy=default.target
EOF
	chmod 0644 "$UNIT_FILE.tmp"
	mv -f -- "$UNIT_FILE.tmp" "$UNIT_FILE"
	say "systemd    written $UNIT_FILE"
	if command -v systemctl >/dev/null 2>&1 && systemctl --user daemon-reload >/dev/null 2>&1; then
		if systemctl --user enable tlom.service >/dev/null 2>&1; then
			say "systemd    enabled user unit tlom.service (start: systemctl --user start tlom)"
		else
			warn "could not enable tlom.service: run 'systemctl --user enable tlom.service'"
		fi
	else
		warn "systemd user manager not available: enable $UNIT_FILE manually"
	fi
}

stop_for_update() {
	local runtime=$PACKAGE_DIR
	if [ -x "$APP_DIR/runtime/postgres/bin/pg_ctl" ]; then
		runtime=$APP_DIR
	fi
	step "Stopping TLOM before replacing files"
	TLOM_APP_DIR="$runtime" TLOM_HTTP_PORT="$HTTP_PORT" TLOM_OIDC_PORT="$OIDC_PORT" TLOM_DB_PORT="$DB_PORT" \
		"$LAUNCHER_TLOMCTL" prepare-update "$APP_DIR"
}

uninstall() {
	local list=$APP_DIR/installed-files.txt
	[ -f "$list" ] || die "no installation recorded in $APP_DIR (nothing to uninstall)"
	if [ "$SYSTEMD" = 1 ] && command -v systemctl >/dev/null 2>&1; then
		systemctl --user disable tlom.service >/dev/null 2>&1 || true
		if systemctl --user is-active --quiet tlom.service 2>/dev/null; then
			systemctl --user stop tlom.service >/dev/null 2>&1 || true
		fi
	fi
	if [ -x "$BIN_DIR/tlomctl" ]; then
		"$BIN_DIR/tlomctl" stop || die "could not stop TLOM"
	fi
	step "Removing the files recorded in $list"
	while IFS= read -r file; do
		[ -n "$file" ] || continue
		# never remove anything outside the recorded install tree
		case $file in
			"$APP_DIR"/* | "$BIN_DIR"/tlom | "$BIN_DIR"/tlomctl | "$UNIT_FILE" | \
				"$PREFIX"/share/applications/tlom.desktop | "$PREFIX"/share/icons/hicolor/192x192/apps/tlom.png)
				as_root rm -f "$file"
				;;
			*) warn "skipping unexpected path $file" ;;
		esac
	done <"$list"
	as_root rm -rf "$APP_DIR"
	if [ "$SYSTEMD" = 1 ] && command -v systemctl >/dev/null 2>&1; then
		systemctl --user daemon-reload >/dev/null 2>&1 || true
	fi
	say ""
	say "Removed the TLOM installation from $PREFIX."
	say "Kept (delete manually if you want a clean slate):"
	say "  $CONF"
	say "  ${XDG_DATA_HOME:-$HOME/.local/share}/tlom"
}

bundle_package() {
	local name=tlom-server-$VERSION-linux-$ARCH
	local out=$ROOT/dist/$name
	step "Creating the server package dist/$name"
	rm -rf "$out"
	mkdir -p "$out"
	cp -a "$PACKAGE_DIR/app" "$PACKAGE_DIR/runtime" "$PACKAGE_DIR/realm" "$PACKAGE_DIR/version" "$out/"
	install -m 0755 "$LAUNCHER_TLOM" "$out/tlom"
	install -m 0755 "$LAUNCHER_TLOMCTL" "$out/tlomctl"
	install -m 0755 "$ROOT/install.sh" "$out/install.sh"
	cat >"$out/README.txt" <<EOF
TLOM $VERSION — server package (Linux $ARCH, loopback only, test artifact)

Run directly:
  ./tlom                 start the services in the foreground and follow logs (Ctrl+C stops them)
  ./tlom -b              start the services and leave them running
  ./tlomctl status       show ports and component state
  ./tlomctl stop         stop everything
  ./tlomctl reset-data --yes

Install (optionally from this directory):
  ./install.sh --local   per-user install (~/.local) + systemd user unit
  sudo ./install.sh      system-wide install (/usr/local) + systemd user unit
  ./install.sh -U        uninstall (same --local/--prefix)

Requirements: Java 21+ on PATH (or TLOM_JAVA=/path/to/java) and curl.
First start creates ~/.config/tlom/tlom.conf and the PostgreSQL cluster in
~/.local/share/tlom (about a minute: database init, realm import, Keycloak boot).
API: http://127.0.0.1:$HTTP_PORT/api/v1   OIDC: http://127.0.0.1:$OIDC_PORT/realms/tlom
The Player Client is installed separately from TLOM-flutter/; point it at the API and OIDC
addresses above. Dev identities in the realm: psyke / psyke (or player-b / player-b).
EOF
	tar -C "$ROOT/dist" -czf "$ROOT/dist/$name.tar.gz" "$name"
	say ""
	say "Bundle:      $out"
	say "Archive:     $ROOT/dist/$name.tar.gz"
	say "Start with:  cd dist/$name && ./tlomctl start   (or ./tlom for foreground logs)"
}

planned_summary() {
	say "TLOM installer plan"
	say "  target        $([ "$BUNDLE" = 1 ] && echo "bundle in $ROOT/dist" || echo "$PREFIX")"
	[ "$BUNDLE" = 0 ] && say "  prefix        $PREFIX$([ "$NEED_SUDO" = 1 ] && echo ' (sudo for the copy step)')"
	say "  source        $([ "$BUNDLE_SOURCE" = 1 ] && echo "prebuilt bundle $ROOT" || echo "TLOM-server source")"
	say "  version       $VERSION"
	say "  systemd       $([ "$SYSTEMD" = 1 ] && echo "user unit $UNIT_FILE" || echo "disabled")"
	say "  ports         HTTP $HTTP_PORT, Keycloak $OIDC_PORT, PostgreSQL $DB_PORT (loopback only)"
	say "  cache         $CACHE"
	say "  components    backend jar, PostgreSQL $PG_VERSION, Keycloak $KC_VERSION"
	say "  config        $CONF"
	say "  user data     ${XDG_DATA_HOME:-$HOME/.local/share}/tlom"
	if [ "$NO_BUILD" = 1 ]; then
		say "  build         reused (TLOM-server/target)"
	fi
	if [ "$UNINSTALL" = 1 ]; then
		say "  action        uninstall"
	fi
}

main() {
	if [ "$ARCH" != "x86_64" ]; then
		die "only x86_64 is supported by the bundled PostgreSQL ($ARCH found)"
	fi
	if [ "$BUNDLE_SOURCE" = 1 ] && [ "$BUNDLE" = 1 ]; then
		die "--bundle is only available from the source tree"
	fi
	planned_summary
	[ "$DRY_RUN" = 1 ] && {
		say ""
		say "dry run: nothing else was done"
		exit 0
	}
	[ "$UNINSTALL" = 1 ] && {
		uninstall
		exit 0
	}
	make_work

	step "Checking requirements"
	require_cmd curl "needed at runtime for readiness checks and OIDC client registration"
	require_java
	say "java       $JAVA_BIN"

	if [ "$BUNDLE_SOURCE" = 1 ]; then
		step "Using the prebuilt server bundle"
		PACKAGE_DIR=$ROOT
		LAUNCHER_TLOM=$ROOT/tlom
		LAUNCHER_TLOMCTL=$ROOT/tlomctl
		[ -x "$LAUNCHER_TLOM" ] && [ -x "$LAUNCHER_TLOMCTL" ] \
			|| die "incomplete server bundle: missing tlom/tlomctl in $ROOT"
	else
		require_cmd unzip "needed to extract the bundled services"
		require_cmd tar "needed to extract the bundled services"
		require_cmd python3 "needed to prepare the OIDC client definition"

		mkdir -p "$DOWNLOADS"
		fetch "$MAVEN_REPO/io/zonky/test/postgres/embedded-postgres-binaries-linux-amd64/$PG_VERSION/embedded-postgres-binaries-linux-amd64-$PG_VERSION.jar" \
			"$DOWNLOADS/embedded-postgres-binaries-linux-amd64-$PG_VERSION.jar"
		fetch "$MAVEN_REPO/org/keycloak/keycloak-quarkus-dist/$KC_VERSION/keycloak-quarkus-dist-$KC_VERSION.zip" \
			"$DOWNLOADS/keycloak-quarkus-dist-$KC_VERSION.zip"

		if [ "$NO_BUILD" = 0 ]; then
			build_backend
		else
			[ -f "$ROOT/target/quarkus-app/quarkus-run.jar" ] \
				|| die "--no-build requires a previous build in $ROOT/target"
		fi

		assemble_stage
		PACKAGE_DIR=$STAGE
		LAUNCHER_TLOM=$STAGE/bin/tlom
		LAUNCHER_TLOMCTL=$STAGE/bin/tlomctl
	fi
	record_install_list

	if [ "$BUNDLE" = 1 ]; then
		bundle_package
		exit 0
	fi

	stop_for_update
	install_stage
	write_systemd_unit
	write_config

	step "Done"
	say "Start the server with: $BIN_DIR/tlomctl start   (foreground logs: $BIN_DIR/tlom)"
	[ "$SYSTEMD" = 1 ] && say "Or as a user service:  systemctl --user start tlom"
	say "Control:               $BIN_DIR/tlomctl status|stop|logs|reset-data|doctor"
	say "Player Client:         install separately with TLOM-flutter/install.sh"
	say "Data (kept on update): ${XDG_DATA_HOME:-$HOME/.local/share}/tlom"
	case ":$PATH:" in
		*":$BIN_DIR:"*) ;;
		*) warn "$BIN_DIR is not in PATH: use the full path or add it to your shell profile" ;;
	esac
}

main
