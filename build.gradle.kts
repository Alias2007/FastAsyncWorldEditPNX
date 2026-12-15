plugins {
    `java-library`
}

group = "com.fastasyncworldedit"
version = "0.1.0"
description = "FastAsyncWorldEdit para Nukkit-MOT 1.26.60-R1"

repositories {
    // Espejo de Maven Central para evitar rate limits del endpoint principal en CI.
    maven("https://maven-central.storage-download.googleapis.com/maven2/")
    mavenCentral()
    maven("https://repo.lanink.cn/repository/maven-public/")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    compileOnly("com.nukkit-mot:nukkit-mot:1.26.60-R1")
}

sourceSets {
    main {
        java {
            exclude("com/fastasyncworldedit/pnx/platform/pnx/**")
            exclude("com/fastasyncworldedit/pnx/FastAsyncWorldEditPNX.java")
        }
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = 17
}

tasks.jar {
    archiveBaseName.set("FastAsyncWorldEditNukkitMOT")
}
