// v1.0.20 dev-sandbox note: this sandbox's IP gets HTTP 429-burst-limited by
// Maven Central, so a slow pre-seeded local mirror at /tmp/maven-mirror is
// checked FIRST whenever it exists. On CI and on every other machine the
// directory is absent and this block is a no-op.

pluginManagement {
    repositories {
        if (File("/tmp/maven-mirror").exists()) {
            maven { url = uri("/tmp/maven-mirror") }
        }
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        // v1.0.20: the canonical Maven Central host first — its CDN alias
        // (repo.maven.apache.org) rate-limits datacenter IPs with HTTP 429.
        maven("https://repo1.maven.org/maven2")
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        if (File("/tmp/maven-mirror").exists()) {
            maven { url = uri("/tmp/maven-mirror") }
        }
        google()
        // Canonical Maven Central host first (see pluginManagement above).
        maven("https://repo1.maven.org/maven2")
        mavenCentral()
    }
}

rootProject.name = "AetherGUI"
include(":app")
