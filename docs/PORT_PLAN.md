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

- Dirección: opción **B** (modelo de bloques de PNX), aplicada a través de una capa de plataforma.
- El núcleo (`com.fastasyncworldedit.pnx`) no importa nada de un servidor. Habla con las interfaces de `platform/`: `Host`, `World`, `Blk`, `Blocks`, `ChunkStore`, `Scheduler`, `Actor`, `PlayerRef` y `Cmd`.
- El adaptador de PNX vive en `platform/pnx/`, que es el único paquete que importa `org.powernukkitx`.
- Comandos, selección, portapapeles, esquemas, reparación y `/mv load` pasan por la plataforma. `CommandBase` es la base común de los comandos.
- **Fase 1 (PNX sin romper): compila** contra el fuente real de PNX (commit `ec66924`). Javac no muestra errores en el núcleo ni en el adaptador, salvo dos falsos positivos de `PnxHost` causados por Lombok, que no está disponible en el entorno de compilación.
- Las 25 suites de prueba pasan (398 comprobaciones) con una plataforma en memoria. Las pruebas viven fuera del repo: el proyecto todavía no tiene infraestructura de pruebas.
- `staging/fawe-core/` sigue sin cambios y no está en `settings.gradle.kts`.

## Pendiente real

1. **Fase 2 (Nukkit-MOT 1.26.70):** adaptador `platform/nukkit/` (bloques por id+meta, mundos, planificador, comandos, eventos, jugadores), entrada propia con su `plugin.yml`, y `build.gradle.kts` con dos JAR (uno para PNX y otro para Nukkit-MOT).
2. **Fase 3:** esquemas, `//worldfix`, `/mv load` y `//fixblock` en Nukkit-MOT.
3. **Probar el adaptador de PNX en un servidor real.** Las pruebas usan una plataforma en memoria; `PnxChunks.stored()` (lectura por reflexión de LevelDB), `PnxWorld.setBlock` y el teletransporte no se han ejecutado nunca.
4. Decidir si las pruebas entran al repo y con qué runner.
