# The application image. It runs the jar built by `./gradlew :app:bootJar`, split into layers so
# that a code change rebuilds only the last one. The image holds a JRE and the application, no build
# tools, and runs as an unprivileged user.
FROM eclipse-temurin:25-jre-noble AS extract
WORKDIR /extract
COPY app/build/libs/app.jar application.jar
RUN java -Djarmode=tools -jar application.jar extract --layers --destination layers

FROM eclipse-temurin:25-jre-noble
RUN groupadd --system --gid 10001 app \
    && useradd --system --uid 10001 --gid app --no-create-home --shell /usr/sbin/nologin app
WORKDIR /application
COPY --from=extract /extract/layers/dependencies/ ./
COPY --from=extract /extract/layers/spring-boot-loader/ ./
COPY --from=extract /extract/layers/snapshot-dependencies/ ./
COPY --from=extract /extract/layers/application/ ./
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "application.jar"]
