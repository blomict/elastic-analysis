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
curl "http://localhost:8080/api/search?q=minister"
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

Originals stored before text extraction existed get their text without being downloaded again;
the same call retries files whose reading timed out:

```
curl -X POST "http://localhost:8080/api/extract/backfill?limit=200"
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

There is no access control yet: run it on your own machine only.

## Data

Tweede Kamer open data is published under [CC0](https://opendata.tweedekamer.nl/). The collector
identifies itself with its user agent and keeps to one request per second.

## License

Licensed under the Apache License, Version 2.0.
