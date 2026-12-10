# Plan de port: FAWE (Java) -> PowerNukkitX

Medido sobre la rama `main` del repo original (FAWE Java).

## Inventario de módulos

| Módulo | Archivos .java | Plan |
|---|---|---|
| `worldedit-core` | 1 406 | Núcleo. Casi sin imports de plataforma, pero 274 archivos usan datos de bloques/ítems de Java Edition (`BlockTypes`, `BlockState`, `ItemTypes`, cadenas `minecraft:`). Requiere decisión (ver opciones). |
| `worldedit-bukkit` | 320 | 220 son adaptadores NMS por versión (9 versiones de MC). Se descartan; PNX tiene su propia capa de nivel. |
| `worldedit-sponge` | 20 | Descartar. |
| `worldedit-fabric` | 35 | Descartar. |
| `worldedit-forge` | 36 | Descartar. |
| `worldedit-cli` | 14 | Descartar (no aplica a PNX). |
| Tests | 34 | Adaptar a los que sobrevivan al port. |

Recursos del core: `blocks*.json`, `items*.json` y `legacy.json` por versión de Minecraft, más `lang/strings.json`.

Dependencias relevantes del core: snakeyaml, rhino, guava, gson, fastutil, antlr4, zstd, jlibnoise, jchronic, adventure (MiniMessage) y json-simple.

## Opciones de port del núcleo

**A. Traducción de ids.** Mantener el modelo de bloques de Java Edition del core y escribir una tabla de traducción PNX <-> Java. Es menos código tocado, pero la tabla es grande y tiene pérdidas: los estados que no existan en uno de los dos lados no se pueden representar.

**B. Modelo de PNX.** Reemplazar el registro de bloques e ítems del core por el de PNX (`org.powernukkitx.registry.Registries`, `BlockRegistry`, `BlockState`). Hay que reescribir los 274 archivos que tocan datos de bloques y generar nuevos recursos desde el registro de PNX. Es más trabajo inicial, pero el resultado usa los bloques reales de PNX.

## Lo que falta decidir

1. Opción A o B para el núcleo.
2. Qué comandos de FAWE quieres conservar en la primera versión (hoy solo hay pos1, pos2, set y fixblock).
3. Si quieres conservar los tests o empezar sin ellos.
4. Versión de PNX objetivo: hoy el plugin apunta a `master` con API `3.0.8`.

## Siguiente paso propuesto

Fase 0: elegir A o B y hacer un spike que compile `worldedit-core` contra PNX con un solo bloque y un solo comando (`//set`) funcionando en un servidor.

## Estado actual (rama `pnx`)

- Elegida la opción **B** (modelo de bloques de PNX) como dirección por defecto.
- `staging/fawe-core/src/` contiene el código Java y recursos de `worldedit-core` tal cual, **sin adaptar**. No está en `settings.gradle.kts`, así que no se compila todavía.
- `staging/fawe-core/build.gradle.kts.original` es el script original, solo como referencia.
- El plugin (`src/main/java/com/fastasyncworldedit/pnx/`) sigue siendo independiente y es lo único que compila.

## Pendiente real

1. Sustituir el registro de bloques/ítems de Java (`BlockTypes`, `BlockState`, `ItemTypes`, JSON por versión) por `org.powernukkitx.registry` y `BlockState` de PNX. Son unos 274 archivos.
2. Reemplazar las dependencias de plataforma restantes por la API de PNX (`Level`, `Player`, comandos).
3. Añadir `staging/fawe-core` como módulo Gradle cuando compile en aislamiento.
4. Portar los comandos de FAWE uno por uno sobre el núcleo adaptado.
5. Compilar y probar en un servidor PNX real: esto no se ha hecho aún.
