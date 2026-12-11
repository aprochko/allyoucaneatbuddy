plugins {
    java
    id("org.springframework.boot") version "4.2.0"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "eu.psapps.nyam"
version = providers.gradleProperty("nyam.version").getOrElse("0.1.0")

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

springBoot {
    buildInfo {
        excludes.set(setOf("time"))
    }
}

dependencies {
    implementation("com.anthropic:anthropic-java:3.16.0")
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-security")
    // Plain JDBC (JdbcClient), as in pslink: no JPA.
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-actuator-autoconfigure")
    implementation("org.springframework.boot:spring-boot-health")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.flywaydb:flyway-database-postgresql")
    runtimeOnly("org.postgresql:postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test> {
    useJUnitPlatform()
    maxHeapSize = "1g"
    environment("LANG", "C.UTF-8")
    // An existing PostgreSQL for the integration tests: -PtestDbUrl=jdbc:postgresql://localhost/nyam_test
    providers.gradleProperty("testDbUrl").orNull?.let { systemProperty("nyam.test.db.url", it) }
    providers.gradleProperty("testDbUser").orNull?.let { systemProperty("nyam.test.db.user", it) }
    providers.gradleProperty("testDbPassword").orNull?.let { systemProperty("nyam.test.db.password", it) }
}

// ./gradlew bootRun -PwithWeb: builds ../web and serves it from the jar, as the Docker image does.
if (providers.gradleProperty("withWeb").isPresent) {
    // In the Docker build web/dist is already there (-x webBuild).
    val webBuild = tasks.register<Exec>("webBuild") {
        workingDir = file("../web")
        commandLine("npm", "run", "build")
    }
    tasks.named<ProcessResources>("processResources") {
        dependsOn(webBuild)
        from("../web/dist") { into("static") }
    }
}
