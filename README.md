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

Spring Boot starts the services in `compose.yaml` (Elasticsearch 9.5.7 and PostgreSQL 18.7) and
connects to them. The health endpoint is at http://localhost:8080/actuator/health.

### Collecting and searching

```
curl -X POST "http://localhost:8080/api/ingest/tweedekamer?batches=1"
curl "http://localhost:8080/api/search?q=pensioen"
```

The first call reads one page (up to 250 entries) of the Tweede Kamer's open data
[SyncFeed](https://opendata.tweedekamer.nl/documentatie/syncfeed-api) and downloads each
document's file, one request per second. Every original is stored in PostgreSQL with its source
URL, the time of collection and the SHA-256 of its bytes; its description is indexed in
Elasticsearch with Dutch analysis, in one index per month (`elastic-analysis-standard-2026-12`).
Documents the Kamer withdraws leave the index but their originals stay. The next call resumes
where the last one stopped. Search hits carry their provenance: the stored row, the source URL
and the content hash.

| Setting (`elastic-analysis.kamer.`) | Default | Meaning |
| --- | --- | --- |
| `start-url` | a page from late November 2026 | where the first run starts |
| `request-interval` | `1s` | the least time between two requests to the Kamer |
| `max-attempts` | `4` | tries per request on 429 or 5xx, with exponential backoff |
| `max-file-size` | `50MB` | larger files are skipped |

There is no access control yet: run it on your own machine only.

## Data

Tweede Kamer open data is published under [CC0](https://opendata.tweedekamer.nl/). The collector
identifies itself with its user agent and keeps to one request per second.

## License

Licensed under the Apache License, Version 2.0.
