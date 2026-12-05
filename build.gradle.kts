plugins {
    `java-library`
}

group = "com.fastasyncworldedit"
version = "0.1.0"
description = "FastAsyncWorldEdit (PNX) - herramientas de edición de mundo para PowerNukkitX"

repositories {
    mavenLocal()
    mavenCentral()
    // PowerNukkitX master se publica con JitPack. Si compilas PNX localmente,
    // usa mavenLocal() (ver README.md).
    maven("https://jitpack.io")
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

dependencies {
    compileOnly("com.github.PowerNukkitX:PowerNukkitX:master-SNAPSHOT")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = 21
}

tasks.jar {
    archiveBaseName.set("FastAsyncWorldEditPNX")
}
