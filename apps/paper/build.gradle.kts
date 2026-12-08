plugins {
    id("uru.java")
    alias(libs.plugins.run.paper)
}

repositories { maven("https://repo.papermc.io/repository/maven-public/") }

dependencies {
    implementation(project(":core"))
    compileOnly(libs.paper.api)
    compileOnly(libs.log4j.core)
}

tasks {
    jar {
        archiveBaseName = "uru-paper"
        from(configurations.runtimeClasspath.map { it.map(::zipTree) })
    }
    processResources {
        val version = project.version
        inputs.property("version", version)
        filesMatching("plugin.yml") { expand("version" to version) }
    }
    runServer { minecraftVersion("26.4") }
}
