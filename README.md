# elastic-analysis

A Java search platform for analysts over public Dutch government data. Access is bound to a case
and a purpose, deletion can be verified, and every search is recorded in a tamper-evident audit
log built on [Glasshouse](https://github.com/blomict/vindex-java).

**Status:** work in progress.

## Building

Requires JDK 25 and Docker. Gradle is provided by the wrapper.

```
./gradlew build
```

Integration tests start Elasticsearch and PostgreSQL in containers. Without Docker they are
skipped; `./gradlew build -PskipDockerTests` leaves them out explicitly.

## Running locally

```
./gradlew :app:bootRun
```

Spring Boot starts the services in `compose.yaml` (Elasticsearch 9.5.7, PostgreSQL 18.7 and
Keycloak 26.8.2) and connects to them. If some of them are already running, it starts none, so
after `compose.yaml` changes run `docker compose up -d` first. The health endpoint is at
http://localhost:8080/actuator/health.

### Signing in

Every API call needs an access token from Keycloak, and each endpoint answers one role:

| Role | May | Endpoints |
| --- | --- | --- |
| `analyst` | search, within a case they belong to | `GET /api/search` |
| `coordinator` | open and close cases | `POST /api/cases`, `POST /api/cases/{id}/close`, `GET /api/cases` |
| `operator` | run collection and text extraction | `POST /api/ingest/{source}`, `POST /api/extract/backfill` |
| `overseer` | read the search log and the cases | `GET /api/audit/searches`, `GET /api/cases` |

The local realm (`keycloak/realm-local-dev.json`) has one user per role, named after the role, all
with the password `local-dev-only`. Keycloak imports the realm only when it does not exist yet; after
the file changes, run `docker compose up -d --force-recreate keycloak`. It allows the password grant for a command-line client and
plain HTTP; both are for local development only.

```
curl -d grant_type=password -d client_id=elastic-analysis-cli -d username=analyst \
     -d password=local-dev-only \
     http://localhost:8180/realms/elastic-analysis/protocol/openid-connect/token
```

Send the `access_token` from the answer as `Authorization: Bearer <token>`. Tokens last 15
minutes.

### Cases

Searching is only allowed inside a case. A coordinator opens one with a reference, a title, a
stated purpose (at least 20 characters), the analysts who may search in it, and a duration of at
most 365 days:

```
curl -H "Authorization: Bearer $COORDINATOR_TOKEN" -H "Content-Type: application/json" \
     -d '{"reference":"OND-2026-001","title":"Luisterlijn","purpose":"Map who lobbies on the Luisterlijn budget cut.","members":["analyst"],"durationDays":90}' \
     http://localhost:8080/api/cases
```

An analyst names the case in every search: `GET /api/search?case=<id>&q=...`. The search is
refused (403) if the case does not exist, has been closed or has ended, or the analyst is not a
member. The refusal and its reason go to the search log, so the overseer sees attempts outside a
case; the analyst is told only that it was refused. The database keeps cases as they were opened:
the only change it allows is closing a case, once.

### Collecting and searching

```
curl -X POST -H "Authorization: Bearer $OPERATOR_TOKEN" "http://localhost:8080/api/ingest/tweedekamer?batches=1"
curl -H "Authorization: Bearer $ANALYST_TOKEN" "http://localhost:8080/api/search?case=$CASE_ID&q=minister"
```

The first call reads one page (up to 250 entries) of the Tweede Kamer's open data
[SyncFeed](https://opendata.tweedekamer.nl/documentatie/syncfeed-api) and downloads each
document's file, one request per second. Every original is stored in PostgreSQL with its source
URL, the time of collection and the SHA-256 of its bytes. [Apache Tika](https://tika.apache.org/)
extracts its text, which is stored next to the original with the text's own SHA-256 and the
extractor's name and version. Description and text are indexed in Elasticsearch with Dutch
analysis, in one index per month (`elastic-analysis-standard-2026-12`). Documents the Kamer
withdraws leave the index but their originals stay. The next call resumes where the last one
stopped; a version that was stored but not yet indexed when a run stopped is indexed then.

Search hits carry their provenance (the stored row, the source URL and the content hash) and up
to two passages of the text with the matching words marked. The full text is left out of results.

Every search goes through one gateway that checks the case and writes the search to the search log
before it runs: who, when, in which case, what, and how many hits. An overseer reads the log at `GET /api/audit/searches`. The database
refuses to delete log entries or change them once complete, and an architecture test fails the
build if any other code searches the index.

Originals stored before text extraction existed get their text without being downloaded again;
the same call retries files whose reading timed out:

```
curl -X POST -H "Authorization: Bearer $OPERATOR_TOKEN" "http://localhost:8080/api/extract/backfill?limit=200"
```

| Setting | Default | Meaning |
| --- | --- | --- |
| `elastic-analysis.kamer.start-url` | a page from late November 2026 | where the first run starts |
| `elastic-analysis.kamer.request-interval` | `1s` | the least time between two requests to the Kamer |
| `elastic-analysis.kamer.max-attempts` | `4` | tries per request on 429 or 5xx, with exponential backoff |
| `elastic-analysis.kamer.max-file-size` | `50MB` | larger files are skipped |
| `elastic-analysis.extraction.timeout` | `60s` | a file that takes longer is recorded as timed out |
| `elastic-analysis.extraction.max-characters` | `500000` | text beyond this is left out and the text is marked truncated |

Tika parses inside the application. Files are limited in size, time and output, but a file built
to exhaust memory could still affect the process; isolating the parser in its own process is on
the roadmap.

Run it on your own machine only: the local Keycloak realm and its passwords are for development.

## Running on Kubernetes

`k8s/` deploys the application with PostgreSQL, Elasticsearch and Keycloak into one namespace with
Kustomize. The application runs as a non-root user with a read-only root file system, no Linux
capabilities and the default seccomp profile; Kubernetes probes use its liveness and readiness
endpoints. On every pull request CI builds the image, deploys everything to a throwaway
[kind](https://kind.sigs.k8s.io/) cluster and runs `k8s/smoke-test.sh`: the services become
ready, a request without a token is refused, a coordinator opens a case and an analyst searches in
it. To do the same locally (Linux, macOS, or Git Bash on Windows, with Docker, kind and kubectl):

```
./gradlew :app:bootJar
docker build --tag elastic-analysis:local .
kind create cluster --name elastic-analysis
kind load docker-image elastic-analysis:local --name elastic-analysis
bash k8s/smoke-test.sh
```

The secrets in `k8s/kustomization.yaml`, the Keycloak realm and Keycloak's development mode are for
local and CI clusters only; a real deployment takes secrets from a secret store, runs Keycloak in
production mode behind TLS, and adds network policies.

## Data

Tweede Kamer open data is published under [CC0](https://opendata.tweedekamer.nl/). The collector
identifies itself with its user agent and keeps to one request per second.

## License

Licensed under the Apache License, Version 2.0.
