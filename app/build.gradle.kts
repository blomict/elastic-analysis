import org.springframework.boot.gradle.plugin.SpringBootPlugin

plugins {
    id("ea.java-conventions")
    alias(libs.plugins.spring.boot)
}

dependencies {
    implementation(platform(SpringBootPlugin.BOM_COORDINATES))
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-security-oauth2-resource-server")
    implementation("org.springframework.boot:spring-boot-starter-elasticsearch")
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    // Spring Boot 4.2 manages 9.5.6; earlier 9.5 clients ignore per-request timeouts (fixed in 9.5.7).
    implementation(libs.elasticsearch.java)
    // Text extraction: the code uses only Tika's core API; the PDF and Office parsers are found at
    // runtime. The Kamer publishes PDF and Word files.
    implementation(libs.tika.core)
    runtimeOnly(libs.tika.parser.pdf)
    runtimeOnly(libs.tika.parser.microsoft)
    runtimeOnly("org.postgresql:postgresql")
    runtimeOnly("org.flywaydb:flyway-database-postgresql")
    developmentOnly(platform(SpringBootPlugin.BOM_COORDINATES))
    developmentOnly("org.springframework.boot:spring-boot-docker-compose")

    testImplementation(platform(SpringBootPlugin.BOM_COORDINATES))
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-elasticsearch")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testImplementation(libs.archunit)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// Run from the repository root, where compose.yaml lives.
tasks.bootRun {
    workingDir = rootDir
}

// A fixed name, so the Dockerfile can copy it.
tasks.bootJar {
    archiveFileName = "app.jar"
}
