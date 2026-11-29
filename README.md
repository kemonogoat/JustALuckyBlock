# Just a Lucky Block (NeoForge 1.21.1)

Un solo bloque: el **Lucky Block**. Se rompe con la mano a la velocidad del cristal y al romperlo pasa algo bueno (55 %) o malo (45 %).

## Qué puede pasar
- **Bueno:** ítems de la suerte, lluvia de minerales, lluvia de comida, cofre del tesoro, fuente de experiencia, bendición (efectos buenos),
  mascotas domadas, golems guardianes, pilar de menas, más lucky blocks, equipo de batalla encantado, fiesta de fuegos artificiales.
- **Malo:** basura, trampa de yunques, encierro (caja que hay que romper para salir), TNT por todos lados, anillo de mobs hostiles,
  tormenta de rayos, salir volando, maldición (efectos malos), nido de arañas, creepers cargados, plaga de pececillos, lluvia de meteoritos,
  cofre trampa, derrumbe de grava.
- Todo usa lo que haya en la instancia: mobs hostiles, efectos, menas, gemas, comida, armaduras y armas de cualquier mod.

## Encantamientos
50 % sin encantar; 50 % encantamientos al azar compatibles con el ítem (pocos o muchos, de nivel bajo, al azar o al máximo).
**Modo loco:** niveles por encima del límite (hasta 255, el máximo que guarda Minecraft) y sin respetar incompatibilidades.

## Editor (solo operadores)
Mods → Just a Lucky Block → Config, o `/luckyblock`.
- Pestañas del inventario creativo + "Todos los ítems", buscador (`@mod` filtra por mod) y filtros Todos/Activos/Lucky/Unlucky.
- Clic = activar/quitar, arrastrar = varios, clic derecho = lucky/unlucky. "Activar todo"/"Quitar todo" afectan a lo que se ve.
- Presets de listas (con su clasificación): Guardar como…, clic para cargar, clic derecho para renombrar, ✕ para borrar.
- "Todo (por defecto)" vuelve a todos los ítems con la clasificación automática. Aplicar lo guarda en el servidor.
- `/luckyblock crazy true|false` cambia el modo loco sin abrir el editor.

Por defecto entran **todos** los ítems de la instancia, y los de mods que se instalen después entran solos.
Archivos: `config/justaluckyblock/config.json` y `config/justaluckyblock/presets/`.

## Mundo "Lucky Islands" y carreras
Tipo de mundo nuevo (Más opciones del mundo → Tipo de mundo). Vacío; apareces en un **lobby cerrado** en 0 100 0, separado del
circuito y protegido (no se rompe ni explota): planta baja de cuarzo con fuente, segundo piso de madera con balcón y biblioteca,
cúpula de cristal y faroles colgantes.
- Muro oeste: botones 1 a 8 jugadores (de izquierda a derecha) que generan un circuito nuevo.
- Muro este, en simetría: **Iniciar** (solo con el circuito al 100 %: reparte carriles al azar, lleva a cada uno a su salida,
  cuenta atrás desde 10 con una pared de cristal de lado a lado) y **Re-generar** (otro circuito con los mismos jugadores). Los bloques de comandos quedan escondidos.
- Comandos: `/luckyblock race <1-8> | start | regen | clear | map <x0> <x1>`, `/luckyblock lobby`.
- Circuito procedural de 1000, 1600 o 2250 bloques (botones del lobby), recta de 100 antes de la meta:
  - Carriles de 9 de ancho, borde de 1 bloque y decoración propia, la misma en todo el carril (farolas, muro de piedra, arbustos,
    macetas, láminas de cristal, valla con faroles de almas, arbolitos o varas del End). 2 de grosor: arriba color, abajo bedrock.
  - Todas las subidas y bajadas son escalones: 3 bloques planos + 1 losa por nivel; la decoración del borde
    sigue un patrón fijo y simétrico en los dos lados.
  - Lucky blocks cada ~20 bloques en la misma línea de lado a lado en todos los carriles (también en curvas, pendientes y la
    espiral), en el bloque más centrado del carril (en escalones, en el del medio), sin nada debajo; si una prueba lo impide, un poco
    antes o después. Misma cantidad en todos.
  - Parejas de carriles se cruzan en espiral; grandes cruces: todos los carriles pasan al lado contrario, unos subiendo y
    otros bajando por escalones a alturas distintas; variante rara: todos suben juntos en una espiral
    de 2 vueltas (rampa continua, cada vuelta 16 bloques encima de la anterior) alrededor de un faro.
  - Pruebas: loma, caída a 1 bloque de agua, caída a 1 bloque de slime, elytra, parkour (bordes rotos, cristales flotando), pasarela de
    1 bloque o de paneles, hielo/magma/miel con paredes de cristal, túneles de cristal con entradas de hormigón/terracota/lana.
  - Checkpoints en recta cada 500 bloques: 3 filas de placas de oro bajo un torii japonés. Meta: franja de 5 bloques a
    cuadros con 3 filas de placas de oro en medio (nada más).
- Alrededor: pixel art, tetris grandes, esferas, pirámides, islas, nubes con arcoíris, aros, hongos, cohete, ovni, dona,
  gema, cubo de alambre, muñeco de nieve, torre de castillo, isla con palmera y muchas luces flotando. Con margen entre
  figuras, nada grande dentro de la espiral y sin arena ni agua que caigan.
  El cielo y la niebla cambian por zonas.
- Al regenerar primero se BORRA TODO donde hubo circuitos (con 2 chunks de margen) y después se construye el nuevo; se limpia todo alrededor del circuito (estructuras de los lucky blocks, agua, lava, construcciones) y se
  quitan los mobs y entidades (menos jugadores y lo del lobby). Primero se construye el circuito nuevo (desde la salida) y
  luego se borran los restos del anterior;
  se puede iniciar en cuanto el nuevo está listo.
- Se aparece de pie sobre la magnetita del lobby (la primera vez y al morir sin checkpoint).
- En un servidor dedicado hace falta `enable-command-block=true`.

## Compilar
    ./gradlew build      # build/libs/JustALuckyBlock-1.21.1-<versión>.jar
Idiomas: `python3 tools/lang.py` (en_us + es_es/es_mx/es_ar).

## Portar
Ver [PORTING.md](PORTING.md).

## Lobby (plantilla)
El lobby es la plantilla `data/justaluckyblock/structure/lobby.nbt`. Se generó desde un mundo de prueba con
`tools/lobby_build.py` (lee las regiones del mundo, rehace la cúpula perfecta, añade los cristales flotantes y escribe
los carteles con brillo): `python3 tools/lobby_build.py tools <carpeta del mundo> src/main/resources/data/justaluckyblock/structure/lobby.nbt`.

## Opciones del lobby (muro este)
Largo del circuito (1000 / 1600 / 2250), **modo carrera** SÍ/NO y **conservar inventario** SÍ/NO. Los carteles muestran el estado.
Comandos: `/luckyblock option length <bloques> | race | keepinv | stopgame`.

## Modo carrera
- Tabla a la derecha: tiempo, largo, inventario, estrellas ★ y muertes ☠ de cada jugador.
- El primero en llegar a la meta gana una estrella; los demás tienen 5 minutos.
- Luego 3 minutos en una sala con todas las mesas y estaciones de trabajo (sin PvP), con cuenta atrás en la barra de arriba.
- Arena final (lejos): porción redonda de radio 30 y 10 de profundidad de un bioma en miniatura al azar (pradera, playa,
  islotes, nether, end, badlands, desierto, volcán, nieve, champiñones o cerezos), casi plana; `/luckyblock arena [0-10]`: cuenta atrás de 10 s y PvP; quien muere queda de
  espectador; el último en pie gana una estrella. En los lucky blocks también sale una estrella (1 de cada 100).
- Gana quien tenga más estrellas; si hay empate, DESEMPATE en una arena nueva solo con los empatados.
- `/luckyblock arena` construye la sala y la arena para verlas.

## Servidor dedicado
En `server.properties`: `level-type=justaluckyblock\:lucky` (o `justaluckyblock\:lucky_islands`) y `enable-command-block=true`.
