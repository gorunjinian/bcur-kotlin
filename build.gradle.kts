import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.maven.publish)
}

group = "com.gorunjinian"
version = "1.1.0"

kotlin {
    android {
        namespace = "com.gorunjinian.bcur"
        compileSdk = 37
        minSdk = 24

        withHostTest {}

        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }
    jvm()

    // Apple platforms
    iosX64()
    iosArm64()
    iosSimulatorArm64()
    macosArm64()
    watchosArm64()
    watchosSimulatorArm64()

    sourceSets {
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

mavenPublishing {
    publishToMavenCentral()

    // Sign only where a key is actually available. CI supplies one via
    // ORG_GRADLE_PROJECT_signingInMemoryKey; locally there is none, which keeps
    // publishToMavenLocal working without any GPG config on the machine. Maven
    // Local does not need signatures — only the Central bundle does.
    if (providers.gradleProperty("signingInMemoryKey").isPresent) {
        signAllPublications()
    }

    coordinates("com.gorunjinian", "bcur-kotlin", version.toString())

    pom {
        name.set("bcur-kotlin")
        description.set("Pure Kotlin Multiplatform implementation of BC-UR (Uniform Resources) with fountain codes for animated QR transmission")
        url.set("https://github.com/gorunjinian/bcur-kotlin")
        inceptionYear.set("2025")

        licenses {
            license {
                name.set("MIT License")
                url.set("https://opensource.org/licenses/MIT")
            }
        }

        developers {
            developer {
                id.set("gorunjinian")
                name.set("gorunjinian")
                url.set("https://gorunjinian.com")
            }
        }

        scm {
            url.set("https://github.com/gorunjinian/bcur-kotlin")
            connection.set("scm:git:git://github.com/gorunjinian/bcur-kotlin.git")
            developerConnection.set("scm:git:ssh://git@github.com/gorunjinian/bcur-kotlin.git")
        }
    }
}
