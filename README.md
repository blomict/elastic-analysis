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

## License

Licensed under the Apache License, Version 2.0.
