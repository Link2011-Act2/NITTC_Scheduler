pluginManagement {
    val trickuildVersion = "2926f49060e58e2701f97de3c92322be26ed9811"
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
        maven("https://jitpack.io") {
            content {
                includeModule("com.github.Link2011-Act2.Trickuild", "trickuild-gradle-plugin")
                includeModule("com.github.Link2011-Act2.Trickuild", "trickuild-core")
                includeModule("com.github.Link2011-Act2.Trickuild", "trickuild-android-adapter")
            }
            metadataSources { mavenPom(); ignoreGradleMetadataRedirection() }
        }
    }
    resolutionStrategy {
        eachPlugin {
            if (requested.id.id == "dev.trickuild") {
                useModule("com.github.Link2011-Act2.Trickuild:trickuild-gradle-plugin:" + (requested.version ?: trickuildVersion))
            }
        }
    }
    plugins { id("dev.trickuild") version trickuildVersion }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    val pyriteVersion = providers.gradleProperty("pyriteVersion").orNull
    val localPyrite = providers.gradleProperty("pyriteLocal").map(String::toBoolean).getOrElse(pyriteVersion == null)
    val pyriteRepository = file("../pyrite/build/repository")
    if (localPyrite) {
        check(pyriteRepository.resolve("jp/linkserver/pyrite/0.1.0-SNAPSHOT").isDirectory) {
            "Publish Pyrite to ../pyrite/build/repository first, or set -PpyriteVersion=<published commit>."
        }
    }
    val useLocalGoldy = providers.gradleProperty("useLocalGoldy").map(String::toBoolean).getOrElse(false)
    repositories {
        if (localPyrite) {
            exclusiveContent {
                forRepository { maven { url = pyriteRepository.toURI() } }
                filter { includeModule("jp.linkserver", "pyrite") }
            }
        }
        if (useLocalGoldy) {
            maven {
                url = uri("../goldy/build/consumer-repository")
                content { includeGroup("jp.linkserver.goldy") }
            }
        }
        google()
        mavenCentral()
        maven("https://jitpack.io") { content { includeGroup("com.github.Link2011-Act2"); includeGroup("com.github.Link2011-Act2.Goldy") } }
    }
}

rootProject.name = "NITTC Scheduler"
include(":app")
