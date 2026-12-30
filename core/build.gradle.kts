plugins {
    java
    alias(libs.plugins.spring.boot)
}

group = "com.ekl"
version = "0.1.0-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(libs.versions.java.get())
    }
}

dependencies {
    implementation(platform(libs.spring.boot.bom))
    implementation(libs.spring.boot.webmvc)
    implementation(libs.spring.boot.actuator)
    implementation(libs.spring.boot.log4j2)
    implementation(libs.spring.boot.security)
    implementation(libs.spring.boot.session.redis)
    implementation(libs.spring.boot.jdbc)
    implementation(libs.spring.boot.flyway)
    runtimeOnly(libs.flyway.postgresql)
    runtimeOnly(libs.postgresql)

    testImplementation(libs.spring.boot.test)
    testImplementation(libs.flyway.core)
    testImplementation(libs.testcontainers.junit)
    testImplementation(libs.archunit)
    testRuntimeOnly(libs.junit.platform.launcher)
}

configurations.configureEach {
    exclude(group = "org.springframework.boot", module = "spring-boot-starter-logging")
}

val migrations = layout.projectDirectory.dir("../db/migration")
// [S064] Without the private migrations (public repository, or -PtestSchema), tests run on the one-file test schema.
val privateMigrations = migrations.asFile.isDirectory && !project.hasProperty("testSchema")
tasks.processTestResources {
    if (!privateMigrations) {
        from("src/test/schema") {
            include("V*__*.sql")
            into("db/migration")
        }
    }
}
tasks.processResources {
    if (privateMigrations) {
        from(migrations) {
            include("V*__*.sql")
            into("db/migration")
        }
    }
    doFirst {
        if (!privateMigrations) return@doFirst
        val versions = migrations.asFile.listFiles().orEmpty()
            .mapNotNull { Regex("V(\\d+)__.+\\.sql").matchEntire(it.name)?.groupValues?.get(1)?.toInt() }
            .toSet()
        check(versions.containsAll((1..44).toList())) {
            "The V1–V44 migrations (private, not in the public repository) are required in ${migrations.asFile}."
        }
    }
}

tasks.test {
    useJUnitPlatform()
    systemProperty("ekl.privateMigrations", privateMigrations.toString())
    inputs.files(fileTree("../db") { include("smoke_test*.sql") })
    inputs.file("../infra/db/init-ekl.sh")
}
