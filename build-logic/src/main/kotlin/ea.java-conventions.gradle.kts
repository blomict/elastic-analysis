// Shared build rules for every module: JDK 25, warnings as errors, Error Prone + NullAway,
// google-java-format, and JaCoCo coverage that fails the build below the configured minimum.
// The same rules as Glasshouse (github.com/blomict/vindex-java).
import net.ltgt.gradle.errorprone.CheckSeverity
import net.ltgt.gradle.errorprone.errorprone

plugins {
    java
    jacoco
    id("com.diffplug.spotless")
    id("net.ltgt.errorprone")
}

val libs = the<VersionCatalogsExtension>().named("libs")
fun lib(alias: String) = libs.findLibrary(alias).get()
fun version(alias: String) = libs.findVersion(alias).get().requiredVersion

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

dependencies {
    compileOnly(lib("jspecify"))
    errorprone(lib("errorprone-core"))
    errorprone(lib("nullaway"))
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 25
    options.encoding = "UTF-8"
    // Every javac and Error Prone warning fails the build.
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
    // Error Prone needs JDK internals; forking lets the plugin pass the required flags.
    options.isFork = true
    options.errorprone {
        disableWarningsInGeneratedCode = true
        check("NullAway", CheckSeverity.ERROR)
        option("NullAway:OnlyNullMarked", "true")
        option("NullAway:JSpecifyMode", "true")
    }
}

spotless {
    java {
        target("src/**/*.java")
        googleJavaFormat(version("google-java-format"))
        trimTrailingWhitespace()
        endWithNewline()
    }
}

jacoco {
    toolVersion = version("jacoco")
}

// Tests tagged "docker" need Linux containers. `-PskipDockerTests` leaves them out (the Windows CI
// runner has no Linux containers) and with them the coverage rule, which is enforced on Linux.
val skipDockerTests = providers.gradleProperty("skipDockerTests").isPresent

tasks.withType<Test>().configureEach {
    useJUnitPlatform {
        if (skipDockerTests) {
            excludeTags("docker")
        }
    }
}

tasks.test {
    finalizedBy(tasks.jacocoTestReport)
}

tasks.jacocoTestReport {
    dependsOn(tasks.test)
    reports {
        xml.required = true
        html.required = true
    }
}

tasks.jacocoTestCoverageVerification {
    enabled = !skipDockerTests
    dependsOn(tasks.test)
    violationRules {
        rule {
            limit {
                counter = "LINE"
                minimum = "0.95".toBigDecimal()
            }
            limit {
                counter = "BRANCH"
                minimum = "0.90".toBigDecimal()
            }
        }
    }
}

tasks.check {
    dependsOn(tasks.jacocoTestCoverageVerification)
}

// Reproducible archives: no timestamps, a fixed file order.
tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}
