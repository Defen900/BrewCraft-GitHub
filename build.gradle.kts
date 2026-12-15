plugins {
    java
}

group = "dev.brewcraft"
version = "1.0.0"

java {
    toolchain { languageVersion.set(JavaLanguageVersion.of(25)) }
}

repositories {
    maven("https://repo.papermc.io/repository/maven-public/")
    mavenCentral {
        content { excludeGroup("io.papermc.paper") }
    }
}
dependencies {
    // Folia API для Minecraft 26.3 (схема версий: 26.3.build.<номер>-stable)
    compileOnly("io.papermc.paper:paper-api:26.3.build.+")
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
    options.release.set(25)
}
