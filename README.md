# FastAsyncWorldEdit-PNX (plugin para PowerNukkitX)

Plugin inicial de edición de mundo para PowerNukkitX (rama master, API `3.0.8`).

## Comandos

| Comando | Qué hace |
|---|---|
| `//pos1`, `//pos2` | Marca las esquinas de la selección en tu posición actual |
| `//size` | Muestra el tamaño y el volumen de la selección |
| `//set <bloque>` | Rellena la selección con un bloque |
| `//replace [de] <a>` | Reemplaza bloques en la selección. **De** (opcional, por defecto `*`): un bloque, una lista separada por comas (`stone,dirt`), `*` (cualquier bloque que no sea aire) o cualquiera de ellos con `!` delante para invertirlo (`!air`, `!*`). **A**: un bloque o un patrón con porcentajes (`50%dirt,50%grass`); los bloques sin % se reparten el resto, y si no suman 100 se normalizan |
| `//walls <bloque>` | Construye las paredes laterales de la selección |
| `//count <bloque>` | Cuenta los bloques de un tipo en la selección |
| `//fixblock [-t] [bloque]` | Repara todos los bloques rotos de la selección (id no registrado o leídos como `BlockUnknown`). Sin bloque, primero usa el id original que PNX guardó en el bloque roto si está registrado; si no, su equivalente moderno según el nombre y los estados (por ejemplo `double_plant` con `syringa` pasa a lila, y `grass` a bloque de hierba); si tampoco hay equivalente, el más común entre los vecinos válidos (si no hay ninguno, `minecraft:cobblestone`). Con `-t`, solo los que están pegados a troncos, madera u hojas |
| `//worldfix [-s] [mundo]` / `//worldfix [mundo] fix [bloque]` | Analiza un mundo entero y lista los bloques rotos por nombre, con cuántos hay de cada uno y si PNX los tiene registrados. Sin mundo usa el tuyo (o el por defecto desde la consola). Informa el avance cada 5 segundos y descarga los chunks que cargó. Con `fix`, repara todos los rotos del mundo: con `bloque`, todos pasan a ser ese bloque; sin bloque, vuelven a su nombre original si PNX lo tiene, o a su equivalente moderno según nombre y estados, y si no, quedan en `minecraft:cobblestone`. El cambio queda en el historial: `//undo` lo deshace. Con `-s` (sin `fix`), solo analiza tu selección. Para plantas sin nombre registrado conviene `fix minecraft:air` |
| `//copy`, `//cut`, `//paste` | Portapapeles por jugador, pegado en tu posición actual |
| `//rotate <90\|180\|270>` | Gira el portapapeles alrededor del eje vertical |
| `//flipclip <x\|y\|z>` | Voltea el portapapeles a lo largo de un eje |
| `//clearclipboard` | Borra el portapapeles |
| `//undo [n]` | Deshace la última operación, o las `n` últimas (hasta 20 por jugador; las grandes se deshacen por lotes) |
| `//redo [n]` | Rehace la última operación deshecha, o las `n` últimas. Una operación nueva borra lo que se podía rehacer |
| `//replacenear <radio> [de] <a>` | Reemplaza bloques en un cubo alrededor de tu posición (radio 1 a 50) |
| `//extinguish [radio]` | Quita el fuego y el fuego de alma en un cubo alrededor de tu posición (radio 20 por defecto, máximo 50) |
| `//snow [radio]` | Pone una capa de nieve sobre la superficie más alta de cada columna en un cubo alrededor de ti (radio 10 por defecto, máximo 30). No cubre agua ni lava |
| `//smooth [iteraciones]` | Suaviza la superficie de la selección promediando la altura de cada columna con sus vecinos (1 a 10 pasadas). Las columnas que suben reciben el bloque superior que tenían |
| `//pyramid <bloque> [tamaño]` | Pirámide sólida centrada en tu posición, con la base a tu altura (tamaño 5 por defecto, máximo 30) |
| `//thaw [radio]` | Convierte hielo en agua y quita la nieve en un cubo alrededor de ti (radio 10 por defecto, máximo 50) |
| `//clearhistory` | Borra el historial de `//undo` y `//redo` del jugador |
| `//cancel` | Cancela la operación por lotes en curso. Lo ya cambiado queda en el historial (`//undo` o `//redo`) |
| `//hsphere <bloque> [radio]` | Esfera hueca (solo la cáscara) centrada en tu posición (radio 3 por defecto, máximo 15) |
| `//hcyl <bloque> [radio]` | Cilindro hueco (solo la cáscara) centrado en tu posición (radio 3 por defecto, máximo 15) |
| `//cone <bloque> [radio] [altura]` | Cono sólido con la base a tus pies. El radio baja de forma lineal hasta la cima (radio 5 y altura 10 por defecto; máximos 30 y 60) |
| `//outline <bloque>` | Pone bloques solo en las aristas de la selección (12 bordes y 8 esquinas de la caja), sin tocar las caras |
| `//torus <bloque> [radio mayor] [radio menor]` | Dona horizontal centrada en tu posición (radio mayor 5 y menor 2 por defecto; máximos 30 y 15) |
| `//removenear <bloque> [radio]` | Quita todos los bloques de ese tipo en un cubo alrededor de tu posición (radio 10 por defecto, máximo 50). `*` quita todo lo que no es aire |
| `//cube <bloque> [radio]` | Cubo sólido centrado en tu posición (radio 3 por defecto, máximo 30) |
| `//hcube <bloque> [radio]` | Cubo hueco (solo la cáscara) centrado en tu posición (radio 3 por defecto, máximo 30) |
| `//dome <bloque> [radio]` | Cúpula sólida: media esfera sobre tus pies (radio 5 por defecto, máximo 30) |
| `//ring <bloque> [radio]` | Anillo plano a tu altura, centrado en ti, con grosor 1 (radio 5 por defecto, máximo 30) |
| `//hpyramid <bloque> [tamaño]` | Pirámide hueca (solo el perímetro de cada capa) centrada en tu posición (tamaño 5 por defecto, máximo 30) |
| `//erase` | Pone aire en toda la selección |
| `//top <bloque>` | Llena solo la capa superior de la selección |
| `//bottom <bloque>` | Llena solo la capa inferior de la selección |
| `//scatter <bloque> <porcentaje> [radio]` | Esparce el bloque al azar en el aire de un cubo alrededor de ti. El porcentaje (1 a 100) es la probabilidad de cada celda de aire (radio 5 por defecto, máximo 30) |
| `//info` | Muestra tu posición y los bloques bajo tus pies y en tus pies |
| `//itemid` | Muestra los ids del item que tienes en la mano: el texto (por ejemplo `minecraft:wooden_axe`), la numérica de runtime y, si es un bloque, su id de bloque. También muestra el metadato y el nombre personalizado si los tiene |
| `//move <cantidad> <n\|s\|e\|w\|u\|d>` | Mueve la selección hasta 256 bloques en una dirección y deja aire donde estaba |
| `//stack <cantidad> <n\|s\|e\|w\|u\|d>` | Repite la selección a continuación en una dirección (hasta 64 veces) |
| `//overlay <bloque>` | Pone un bloque encima de la superficie de cada columna de la selección, si el hueco está libre |
| `//distr` | Cuenta los tipos de bloque de la selección, de más a menos frecuente (muestra los 10 primeros) |
| `//removeabove <capas>` | Borra hasta 64 capas de bloques encima de la selección, en sus mismas columnas |
| `//removebelow <capas>` | Borra hasta 64 capas de bloques debajo de la selección, en sus mismas columnas |
| `//drain [radio]` | Quita agua y lava en un cubo de radio 1 a 15 centrado en tu posición (por defecto 3) |
| `//naturalize` | En cada columna de la selección: césped en la superficie, 3 capas de tierra debajo y piedra más abajo |
| `//green` | Convierte en césped la tierra que tiene aire encima, dentro de la selección |
| `//fill <bloque> [radio] [profundidad]` | Rellena huecos de aire bajo tu posición, en un cilindro de radio 1 a 15 (por defecto 5) y hasta 16 bloques de profundidad (por defecto 1) |
| `//schem save\|load\|list\|delete <nombre[.schematic\|.schem]> [bloque]` | Guarda archivos `.schematic` clásicos MCEdit/WorldEdit en `plugins/FastAsyncWorldEditPNX/schematic/`; carga tanto `.schematic` como `.schem` Sponge v2/v3; lista las extensiones y borra ambos formatos (también `//schematic`). Los bloques que PNX no reconoce se intentan reparar antes de reemplazarlos: ids numéricos de Java pre-1.13 por id y metadato (variantes de madera, flores, losas, colores, shulkers, escaleras, botones, portales, trampillas, etc.), y nombres de Bedrock o de Java 1.13-1.16 por sus estados (madera, color, variante). Los nombres de Java se traducen a los ids de Bedrock que registra PNX con la tabla `java_block_names.txt` incluida en el plugin. Si nada encaja, usa el bloque base del id y, como último recurso, se reemplazan por `[bloque]` (por defecto `minecraft:stone`). Se informa cuántos reparó y qué ids no se reconocieron |
| `//wand` | Te da una hacha de madera con nombre "Hacha FAWE": click izquierdo marca pos1, click derecho marca pos2 (no coloca ni rompe bloques) |
| `//brush <bloque> [radio] [esfera\|cilindro\|cubo]` | Configura la brocha y te da una pala dorada "Brocha FAWE". Clic derecho sobre un bloque aplica la forma centrada justo fuera de la cara clicada. Radio de 1 a 15 (por defecto 3). Clic izquierdo no hace nada |
| `//sphere <bloque> [radio]` | Crea una esfera centrada en tu posición (radio 1 a 15, por defecto 3) |
| `//cyl <bloque> [radio]` | Crea un cilindro vertical centrado en tu posición (radio 1 a 15) |
| `//hollow` | Vacía el interior de la selección, dejando solo la capa exterior |
| `//flip <x\|y\|z>` | Refleja la selección en un eje |
| `//up [-f] [-n] <distancia>` | Sube al jugador la distancia indicada (1 a 319 bloques). Pone cristal bajo el destino para no caer; `-n` no lo pone; `-f` activa el vuelo. (`-g` sigue aceptado, pero ya es el valor por defecto) |
| `/mv create <nombre> void [bloque]` | Crea un mundo vacío (generador void) con un solo bloque en x=0, y=64, z=0. Por defecto el bloque es `minecraft:stone` |
| `/mv tp <mundo>` | Te lleva al spawn seguro de un mundo. Si no está cargado pero existe en `worlds/`, lo carga antes |
| `/mv load <mundo>` | Carga un mundo de `worlds/` detectando el formato. Si tiene `db/` (Bedrock), lo carga tal cual: PNX lee cada chunk al entrar y el mundo queda completo; informa cuántos chunks guardados tiene. Si tiene `region/*.mca` (Java), crea un mundo PNX nuevo `<mundo>_pnx` y convierte los chunks de a poco por tick, traduciendo los bloques con la misma tabla que los esquemas. El mundo Java original no se toca. Los bloques sin equivalente en PNX quedan en `minecraft:cobblestone` y se listan al final. Solo convierte el overworld: nether y end no se convierten. Usá `/mv tp <mundo>_pnx` al terminar |
| `/mv create <nombre> trapping chunk [bloque]` | Igual que `void`, pero llena el chunk (0, 0) desde y=-64 hasta y=-1 (x 0..15, z 0..15). Por defecto el bloque es `minecraft:bedrock` |
| `//symmetry <1\|2\|3\|off>` | Simetría tipo Axion: escribe el modo, haz clic derecho sobre el bloque del centro y las brochas se reflejan a través de él. `1` = norte y sur (refleja en Z), `2` = este y oeste (refleja en X), `3` = los cuatro lados. `off` la apaga; sin argumentos muestra el estado |
| `//expand <cantidad> <dir>` | Agranda la selección hacia una dirección (`n`, `s`, `e`, `w`, `u`, `d`; también en español). No mueve bloques |
| `//contract <cantidad> <dir>` | Reduce la selección desde un lado. Da error si quedaría vacía |
| `//shift <cantidad> <dir>` | Mueve la selección sin mover bloques |
| `//desel` | Quita la selección actual |
| `//center <bloque>` | Coloca un bloque en el centro exacto de la selección |
| `//faces <bloque>` | Construye las caras completas de la selección: laterales, techo y suelo |
| `//line <bloque>` | Dibuja una línea de bloques entre pos1 y pos2 (con diagonales en 3D) |
| `//fawehelp` | Lista los comandos |

Los ids de bloque deben existir en el registro de PNX; si no, el comando se rechaza sin tocar el mundo.
Cada operación tiene un máximo de 1 000 000 de bloques, salvo //set, //replace, //walls, //faces, //undo y //redo: esas se hacen por lotes, repartidas entre ticks, con progreso y hasta 10 000 000 000 000 de bloques (10 billones). Un //paste de más de 1 000 000 de bloques también va por lotes. Los esquemas de //schem admiten hasta 500 000 000 de bloques. Puedes detener un lote con //cancel.
Los comandos se escriben con dos barras, como en WorldEdit (`//set`, `//pos1`).

## Compilar

Requisitos: JDK 21 y Gradle instalado (o el wrapper que generes con `gradle wrapper`).

```bash
gradle build
```

El `.jar` queda en `build/libs/FastAsyncWorldEditPNX-0.1.0.jar`.

### Dependencia de PowerNukkitX

El `build.gradle.kts` usa la coordenada de API indicada por la documentación oficial de PNX:
`org.powernukkitx:server:3.0.0-SNAPSHOT`, desde `https://repo.powernukkitx.org/releases`.
La versión de API del servidor objetivo sigue siendo 3.0.8; esta coordenada es la publicada en la guía de desarrollo de plugins. No hace falta tener un JAR de servidor guardado localmente si el artefacto está disponible en el repositorio Maven. <https://powernukkitx.org/docs/development/basics>

## Limitaciones

- Esto **no es un port completo de FAWE**. El repositorio original tiene un core mucho más amplio y varias plataformas Java. Esta implementación PNX incluye herramientas propias de edición y un soporte básico de esquemas NBT; no replica todas las máscaras, patrones, operaciones, estados de bloque ni datos de entidades de WorldEdit/FAWE.
- No hay permisos: cualquier jugador puede usar los comandos.
- Formas de la brocha: esfera (radio r), cilindro vertical (radio r, altura 2r+1) y cubo (lado 2r+1). Son las de WorldEdit solo en nombre: las formas no son idénticas.
- Los esquemas se guardan como `.schematic` NBT clásico MCEdit/WorldEdit y se pueden cargar desde `.schematic` o Sponge `.schem` v2/v3. El guardado clásico dispone de una tabla de equivalencias de bloques antiguos; los bloques modernos sin equivalente se sustituyen por piedra y se informa el total. El portapapeles actual conserva el tipo de bloque, pero no restaura estados completos (orientación, conexiones y variantes), inventarios de cofres, textos de carteles, block entities ni entidades.
- Las operaciones normales se ejecutan de golpe en el hilo principal y pueden causar lag. Las de lotes se reparten entre ticks con un presupuesto de 20 ms por tick. Los esquemas admiten hasta 500 000 000 de bloques, pero cargar uno grande necesita mucha RAM: el esquema entero se guarda en memoria y la carga no va por lotes. //copy, //move, //stack, //flip y las formas siguen limitados a 1 000 000 de bloques por operación.
- El historial de `//undo` guarda los bloques originales. Las operaciones normales van en memoria y se limitan a 20 operaciones y 2 millones de bloques por pila. Las grandes (lotes) pasan a un archivo temporal, con un máximo de 4 GB por pila; la operación más reciente siempre se conserva. Una operación por lotes se detiene al llegar a 4 GB de deshacer (unos 268 millones de bloques con el registro actual). Para llegar a más hay que subir `History.MAX_DISK_BYTES` y tener el disco libre. Al salir del servidor se borran la selección, el portapapeles, el historial y la simetría del jugador.
- `//fixblock` busca el id original en el propio bloque roto, no en `level.dat` (ese archivo guarda la configuración del mundo, no datos por bloque). PNX convierte un bloque de estado desconocido en `BlockUnknown` y guarda ahí su id original. Se restaura solo el estado por defecto de ese bloque: la orientación o variante exacta no se recupera. Si el id original no está registrado en PNX, se usan los vecinos. Con `-t`, el árbol se reconoce por los vecinos: un bloque roto cuenta como parte de un árbol si tiene un tronco, madera o hoja conocidos en alguna cara. Un árbol totalmente roto no se reconoce con -t
  al cargarlo; solo informa cuántos reemplazó.
- No probado contra un servidor real. El código compila contra stubs de las clases de PNX que usa (firmas comprobadas en el código fuente de PNX master), pero no se ha compilado contra el jar real ni ejecutado en un servidor.
