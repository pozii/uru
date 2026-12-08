pluginManagement { includeBuild("build-logic") }

rootProject.name = "uru"

mapOf("core" to "packages/core", "paper" to "apps/paper").forEach { (name, dir) ->
    include(name)
    project(":$name").projectDir = file(dir)
}
