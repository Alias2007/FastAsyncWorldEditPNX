plugins {
    `java-library`
}

group = "com.fastasyncworldedit"
version = "0.1.0"
description = "FastAsyncWorldEdit (PNX) - herramientas de edición de mundo para PowerNukkitX"

repositories {
    mavenCentral()
    // Repositorio oficial de PowerNukkitX.
    maven {
        url = uri("https://repo.powernukkitx.org/releases")
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

dependencies {
    // API oficial de PowerNukkitX 3.0.6; disponible en el servidor en tiempo de ejecución.
    compileOnly("org.powernukkitx:server:3.0.6")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = 21
}

tasks.jar {
    archiveBaseName.set("FastAsyncWorldEditPNX")
}
