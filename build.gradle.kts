import org.apache.tools.ant.filters.ReplaceTokens

plugins {
    `java-library`
    id("io.papermc.paperweight.userdev") version "2.0.0-beta.21"
    id("com.diffplug.spotless") version "8.8.0"
}

group = "com.null_codes"
version = "1.0.0"

repositories {
    mavenCentral()
}

dependencies {
    paperweight.paperDevBundle("26.1.2.build.+")

    implementation("org.xerial:sqlite-jdbc:3.46.1.0")

    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

tasks.processResources {
    inputs.property("version", project.version)
    filesMatching("plugin.yml") {
        filter<ReplaceTokens>("tokens" to mapOf("version" to project.version.toString()))
    }
}

tasks.test {
    useJUnitPlatform()
}

spotless {
    java {
        ratchetFrom("origin/main")
        importOrder()
        removeUnusedImports()
        expandWildcardImports()
        cleanthat().sourceCompatibility("1.25")
        googleJavaFormat()
        formatAnnotations()
    }
    yaml {
        target("src/main/resources/config.yml")
        jackson()
    }
}
