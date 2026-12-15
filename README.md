# FastAsyncWorldEdit — Nukkit-MOT

Rama **`nukkitmot`** del proyecto `Alias2007/FastAsyncWorldEditPNX`, adaptada para **Nukkit-MOT 1.26.60-R1**.

Esta rama conserva el núcleo de comandos y las operaciones que ya estaban en la rama `pnx`. La capa de integración con el servidor se está migrando a la API `cn.nukkit`. La rama `pnx` no se modifica.

## Objetivo de compatibilidad
- Servidor: Nukkit-MOT 1.26.60-R1.
- Java de compilación: 17 (se puede ejecutar en Java 21).
- Dependencia: `com.nukkit-mot:nukkit-mot:1.26.60-R1` como `compileOnly`.
- JAR esperado: `build/libs/FastAsyncWorldEditNukkitMOT-0.1.0.jar`.

## Compilar en Termux

    gradle clean build --no-daemon

## Comandos del núcleo

Se conserva la lógica implementada en `pnx`: selección, edición, reemplazo, paredes, conteo, historial, portapapeles, transformaciones, brushes, formas, esquemáticos, operaciones de mundo y herramientas auxiliares.

- Selección: `//pos1`, `//pos2`, `//wand`, `//size`, `//expand`, `//contract`, `//shift`, `//desel`.
- Edición: `//set`, `//replace`, `//walls`, `//faces`, `//outline`, `//top`, `//bottom`, `//erase`, `//smooth`.
- Historial y clipboard: `//copy`, `//cut`, `//paste`, `//undo`, `//redo`, `//rotate`, `//flipclip`, `//clearclipboard`.
- Herramientas: `//brush`, `//sphere`, `//cyl`, `//cube`, `//hcube`, `//pyramid`, `//torus`, `//dome`, `//scatter`.
- Archivos y mundos: `//schem`, `//worldfix`, `//fixblock`, `/mv load`, `/mv tp`.

## Estado de la adaptación

La rama ya contiene el manifiesto de Nukkit-MOT, la dependencia correcta y una primera capa de plataforma basada en `cn.nukkit`. Todavía requiere compilación y pruebas en un servidor MOT real.

Limitaciones pendientes de validar/completar:
- La enumeración de chunks persistidos para `//worldfix` todavía usa los chunks cargados por el proveedor.
- La creación de mundos vacíos `/mv create` aún no está conectada a un generador void de MOT.
- El mapeo de bloques y estados debe verificarse con los bloques de la versión concreta del servidor.
- No considerar el JAR listo para producción hasta compilar y probar las operaciones principales en Nukkit-MOT 1.26.60-R1.

## Ramas
- `pnx`: PowerNukkitX; se conserva sin cambios.
- `nukkitmot`: adaptación de Nukkit-MOT.
