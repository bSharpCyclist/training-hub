#!/usr/bin/env bash
set -euo pipefail

# Configure Google's official Maven Central mirror in ~/.gradle/init.d/ so
# cloud VM Gradle builds avoid repo.maven.apache.org HTTP 429 rate limits
# without modifying the repository's settings.gradle.kts.
mkdir -p "$HOME/.gradle/init.d"
cat <<'EOF' > "$HOME/.gradle/init.d/maven-mirror.init.gradle.kts"
beforeSettings {
    pluginManagement {
        repositories {
            maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2") }
        }
    }
    dependencyResolutionManagement {
        repositories {
            maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2") }
        }
    }
}
EOF
