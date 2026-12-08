plugins { java }

group = "io.github.pozii.uru"

repositories { mavenCentral() }

tasks.withType<JavaCompile>().configureEach {
    options.release = 21
    options.encoding = "UTF-8"
}
