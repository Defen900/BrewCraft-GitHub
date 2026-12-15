plugins {
    java
}

group = "dev.brewcraft"
version = "1.0.0"

java {
    toolchain { languageVersion.set(JavaLanguageVersion.of(25)) }
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    // Folia API для Minecraft 26.3 (схема версий: 26.3.build.<номер>-stable)
    compileOnly("dev.folia:folia-api:26.3.build.28-stable")
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
    options.release.set(25)
}
