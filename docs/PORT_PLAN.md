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
4. Versión de PNX objetivo: hoy el plugin apunta a `master` con API `3.0.6`.

## Siguiente paso propuesto

Fase 0: elegir A o B y hacer un spike que compile `worldedit-core` contra PNX con un solo bloque y un solo comando (`//set`) funcionando en un servidor.
