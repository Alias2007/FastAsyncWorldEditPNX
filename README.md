# FastAsyncWorldEdit-PNX (plugin para PowerNukkitX)

Plugin inicial de edición de mundo para PowerNukkitX (rama master, API `3.0.6`).

## Comandos

| Comando | Qué hace |
|---|---|
| `/pos1` | Marca la posición 1 en tu posición actual |
| `/pos2` | Marca la posición 2 en tu posición actual |
| `/set <bloque>` | Rellena la selección con un bloque |
| `/fixblock [bloque]` | Reemplaza en la selección los bloques cuyo id no está registrado en PNX o que se leen como `BlockUnknown` por `[bloque]` (por defecto `minecraft:stone`) |

El bloque indicado debe existir en el registro de PNX; si no, el comando lo rechaza sin tocar el mundo.
Las selecciones tienen un máximo de 1 000 000 de bloques por operación.

## Compilar

Requisitos: JDK 21 y Gradle instalado (o el wrapper que generes con `gradle wrapper`).

```bash
gradle build
```

El `.jar` queda en `build/libs/FastAsyncWorldEditPNX-0.1.0.jar`.

### Dependencia de PowerNukkitX

El `build.gradle.kts` usa `com.github.PowerNukkitX:PowerNukkitX:master-SNAPSHOT` desde JitPack.
Si JitPack no resuelve la dependencia, compila PowerNukkitX localmente (`gradle publishToMavenLocal`)
y deja `mavenLocal()` como primer repositorio, que ya está configurado.

## Limitaciones

- Esto **no es un port completo de FAWE**. El repositorio original tiene unos 1 400 archivos de core
  y cuatro plataformas Java (Bukkit, Sponge, Fabric, Forge); no hay equivalentes para máscaras, patrones,
  brochas, undo ni esquemas en esta versión.
- No hay permisos: cualquier jugador puede usar los comandos.
- `/set` y `/fixblock` se ejecutan en el hilo principal; con selecciones grandes puede haber lag.
- `/fixblock` no puede mostrar el id original de un bloque no válido, porque PNX lo convierte en `BlockUnknown`
  al cargarlo; solo informa cuántos reemplazó.
- No probado contra un servidor real: el código se revisó contra la API de PNX master, pero aún no se ejecutó.
