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
    // Coordenada indicada por la documentación oficial de PNX para la API del servidor.
    // La API de 3.0.0-SNAPSHOT corresponde a la línea compatible con PNX 3.x.
    compileOnly("org.powernukkitx:server:3.0.0-SNAPSHOT")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = 21
}

tasks.jar {
    archiveBaseName.set("FastAsyncWorldEditPNX")
}
