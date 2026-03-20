plugins {
    kotlin("jvm") version "1.9.24"
    id("org.jetbrains.intellij") version "1.17.3"
    application
}

group = providers.gradleProperty("pluginGroup").get()
version = providers.gradleProperty("pluginVersion").get()

repositories {
    mavenCentral()
}

dependencies {
    implementation("com.google.code.gson:gson:2.10.1")
}

intellij {
    type.set(providers.gradleProperty("platformType"))
    version.set(providers.gradleProperty("platformVersion"))
    plugins.set(listOf("java"))
}

tasks {
    patchPluginXml {
        version.set(providers.gradleProperty("pluginVersion"))
        sinceBuild.set("241")
        untilBuild.set("253.*")
    }

    withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> {
        kotlinOptions.jvmTarget = "17"
    }

    register<JavaExec>("runBridgeCli") {
        group = "application"
        description = "Run bridge CLI endpoint (reads stdin request, writes stdout response)."
        classpath = sourceSets["main"].runtimeClasspath
        mainClass.set("io.github.xesam.refactorexecutor.bridge.BridgeCliMain")
        standardInput = System.`in`
        standardOutput = System.out
        errorOutput = System.err
    }
}

application {
    mainClass.set("io.github.xesam.refactorexecutor.bridge.BridgeCliMain")
}
