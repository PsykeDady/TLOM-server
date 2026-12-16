## TLOM Server

TLOM Server is the authoritative backend for the Player Client. It targets Java 21, uses Quarkus 3.39, Maven, Quarkus REST/Jackson, Jakarta Validation, JUnit 5 and REST Assured.

## Installation

The server is installed independently of the Player Client with `./install.sh` in this repository:

```sh
./install.sh                 # system-wide /usr/local (sudo only for the copy step)
./install.sh --local         # per-user ~/.local, no sudo
./install.sh --bundle        # dist/tlom-server-<version>-linux-<arch>/ + .tar.gz (includes install.sh)
./install.sh -U [--local]    # uninstall recorded files (keeps config and data)
./install.sh --dry-run | --no-build | --no-systemd | -h
```

The installer builds the Quarkus fast-jar, downloads portable PostgreSQL 16 and Keycloak 26.4,
copies the realm (plus the standalone `tlom-flutter` client definition) and installs
`<prefix>/bin/tlom` and `<prefix>/bin/tlomctl`. It also writes and, when available, enables
a systemd **user** unit at `~/.config/systemd/user/tlom.service` (`--no-systemd` skips it):

```sh
tlomctl start                # or: tlom (foreground + logs)
systemctl --user start tlom  # after enabling the user unit
```

An extracted server archive is self-installing (`./install.sh --local` or `sudo ./install.sh`)
and directly runnable (`./tlomctl start`). No Flutter SDK or Player Client is needed.

## Development

Run the server with Java 21:

```sh
./mvnw quarkus:dev
```

Run the Flutter client separately from `../TLOM-flutter` (see its README). The installed desktop client defaults to the local server (`http://127.0.0.1:18080/api/v1`, `http://127.0.0.1:8180/realms/tlom`); dev builds default to `http://localhost:8080/api/v1` and `http://localhost:8180/realms/tlom`. The login screen and desktop environment variables (`TLOM_API_URL`, `TLOM_OIDC_AUTHORITY`, `TLOM_OIDC_CLIENT_ID`) override them. Native clients do not need CORS.

## PostgreSQL

The server uses PostgreSQL, Hibernate ORM and Flyway. Flyway owns schema evolution; Hibernate validates the schema and never creates or drops it. With a Docker-compatible runtime running, Quarkus Dev Services starts an isolated PostgreSQL container automatically for `./mvnw quarkus:dev` and `./mvnw test`. Podman is supported through its rootless Docker-compatible socket:

```sh
systemctl --user enable --now podman.socket
export DOCKER_HOST="unix://$XDG_RUNTIME_DIR/podman/podman.sock"
./mvnw test
```

To use an existing local PostgreSQL instance instead, create a database and export standard Quarkus datasource variables before starting the server:

```sh
export QUARKUS_DATASOURCE_JDBC_URL=jdbc:postgresql://localhost:5432/tlom
export QUARKUS_DATASOURCE_USERNAME=tlom
export QUARKUS_DATASOURCE_PASSWORD=tlom
./mvnw quarkus:dev
```

For a production-profile deployment, set `TLOM_DB_URL`, `TLOM_DB_USERNAME`, `TLOM_DB_PASSWORD`, `TLOM_OIDC_AUTH_SERVER_URL`, and `TLOM_OIDC_CLIENT_ID`. On a fresh database, Flyway applies every migration in `src/main/resources/db/migration`.

## Authentication

TLOM uses OpenID Connect authorization-code flow with PKCE in the Flutter client. The client receives an access token from the configured issuer and sends it as `Authorization: Bearer <token>`; it never supplies a Player ID. Quarkus validates the token and maps `(iss, sub)` to a stable TLOM Player row. The Player PK remains a TLOM-generated UUID-derived ID, so display names and email addresses are never security identifiers.

On first authenticated access, the server provisions one Player transactionally. The database constraint on `(auth_issuer, auth_subject)` makes repeated or concurrent first requests idempotent. Existing `player-psyke` data is retained by Flyway V2 and mapped to the development issuer/subject for compatibility; normal application code has no fallback Player.

For local development, run the small Keycloak development issuer below, then start the server and the Flutter client. It imports the tracked `tlom` realm and exposes it on `http://localhost:8180`:

```sh
export DOCKER_HOST="unix://$XDG_RUNTIME_DIR/podman/podman.sock"
podman --remote run --rm --name tlom-keycloak-dev -p 8180:8080 \
	-e KEYCLOAK_ADMIN=admin -e KEYCLOAK_ADMIN_PASSWORD=admin \
	-v "$PWD/src/main/resources/tlom-realm.json:/opt/keycloak/data/import/tlom-realm.json:ro" \
	quay.io/keycloak/keycloak:26.4 start-dev --import-realm
```

The application uses this same OpenID Connect boundary in every profile. Start the server, then the Flutter client; choose **Sign in** and use either development identity:

```text
psyke / psyke       # migrated development identity
player-b / player-b # isolated second Player
```

The client defaults to `http://localhost:8180/realms/tlom` and client ID `tlom-flutter`. Override these with `TLOM_OIDC_AUTHORITY` / `TLOM_OIDC_CLIENT_ID` (or the client's Server settings) when needed. Existing realms created before the Flutter client existed need the `tlom-flutter` client registered (`TLOM-flutter/tool/register_keycloak_client.sh`, or automatically by the installed `tlom` launcher). Production configuration uses the server environment variables above; no credentials, passwords, recovery tokens, or MFA data are stored by TLOM.

## Architecture

The project is organized by feature: `player`, `localization`, `packagecontent`, `journey`, `store`, and `purchase`; shared HTTP error handling remains in `shared`. REST resources call services, which call repositories. Cross-feature service calls are limited to genuine workflows: `PackageService -> JourneyService` creates Player-owned runtime occurrences after a validated installation, while purchases follow `PurchaseRest -> PurchaseService -> StoreService/JourneyService -> PurchaseRepository/JourneyRepository`. Hibernate entity classes remain next to the feature that owns them; no global persistence layer exists.

Implemented features are `player`, `localization`, `packagecontent`, `journey`, `store`, and `purchase`. Authentication resolution is kept in `player/PlayerIdentityService`; REST resources and feature services continue to follow REST -> Service -> Repository. Static catalog and localization stay public. Player runtime state begins when the authenticated Player explicitly installs a Package.

## API

- Public: `GET /api/v1/localization/{locale}`, `GET /api/v1/packages`, and `GET /api/v1/packages/{id}`.
- Authenticated: `GET /api/v1/me`, `GET /api/v1/me/journey`, `GET /api/v1/me/wallet`, `GET /api/v1/me/stores`, and `GET /api/v1/me/purchases` resolve the Player from the bearer token.
- Authenticated mutations: `POST /api/v1/packages/{id}/install`, `POST /api/v1/goal-occurrences/{id}/complete`, and `POST /api/v1/stores/{storeId}/purchases`. Knowing another Player's occurrence ID still returns `GOAL_OCCURRENCE_NOT_FOUND` because lookup is scoped to the authenticated Player.

Errors are JSON `{code, message}` responses. Client-provided reward amounts, balances, prices and completion state are never trusted. Purchase debits are negative Ledger entries with `PURCHASE:<purchaseId>` source keys; the Wallet remains a projection of all Ledger entries. A repeated Purchase `requestId` returns the original Purchase and does not create another debit, while a different request ID can buy the same item again when funds permit.

## Persistence Boundary

PostgreSQL persists the Player authentication mapping, Package Installations and their configuration snapshots, GoalOccurrence state, immutable Ledger entries, and Purchase price snapshots. Package Definitions, localization content, currencies/goals/stores materialized from Package Definitions, and Wallet balances are not tables: they are static or derived projections. Wallet remains `SUM(ledger_entry.amount)` scoped by Player and currency, never a mutable persisted balance.

Package installation is unique per Player/package/version. Ledger source keys are unique per Player. Purchase request IDs are unique per Player, so retrying a request after restart returns its original Purchase without another debit. Purchase transactions pessimistically lock the Player row before checking the Ledger balance, then persist Purchase and debit in one Jakarta transaction. Goal completion locks its GoalOccurrence and persists completion plus reward credits in one transaction.

The Flutter API client caches read responses in memory. Localization implements `ETag`/`If-None-Match`; the package and installed Store catalogs use the same cache helper but do not yet expose an ETag. Journey, Wallet and Purchase history are server-authoritative projections refreshed after commands. Restarting the server preserves the persisted authoritative runtime state and rebuilds projections from PostgreSQL plus the static Package catalog.

Party/Master, Package updates/reconfiguration, scheduling, offline write synchronization and complete localization remain deferred.

Run server tests with `./mvnw test`.
# tlom-server

This project uses Quarkus, the Supersonic Subatomic Java Framework.

If you want to learn more about Quarkus, please visit its website: <https://quarkus.io/>.

## Running the application in dev mode

You can run your application in dev mode that enables live coding using:

```shell script
./mvnw quarkus:dev
```

> **_NOTE:_**  Quarkus now ships with a Dev UI, which is available in dev mode only at <http://localhost:8080/q/dev/>.

## Packaging and running the application

The application can be packaged using:

```shell script
./mvnw package
```

It produces the `quarkus-run.jar` file in the `target/quarkus-app/` directory.
Be aware that it’s not an _über-jar_ as the dependencies are copied into the `target/quarkus-app/lib/` directory.

The application is now runnable using `java -jar target/quarkus-app/quarkus-run.jar`.

If you want to build an _über-jar_, execute the following command:

```shell script
./mvnw package -Dquarkus.package.jar.type=uber-jar
```

The application, packaged as an _über-jar_, is now runnable using `java -jar target/*-runner.jar`.


```shell script
./mvnw package -Dnative
```

Or, if you don't have GraalVM installed, you can run the native executable build in a container using:

```shell script
./mvnw package -Dnative -Dquarkus.native.container-build=true
```

You can then execute your native executable with: `./target/tlom-server-1.0.0-SNAPSHOT-runner`

If you want to learn more about building native executables, please consult <https://quarkus.io/guides/maven-tooling>.

## Related Guides

- REST Jackson ([guide](https://quarkus.io/guides/rest#json-serialisation)): Jackson serialization support for Quarkus REST. This extension is not compatible with the quarkus-resteasy extension, or any of the extensions that depend on it
- Hibernate Validator ([guide](https://quarkus.io/guides/validation)): Bean validation using Hibernate Validator and Jakarta Validation annotations
