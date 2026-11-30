# Just a Lucky Block (NeoForge 1.21.1)

Un solo bloque: el **Lucky Block**. Se rompe con la mano a la velocidad del cristal y al romperlo pasa algo bueno (55 %) o malo (45 %).

## Qué puede pasar
Al romperlo solo suena el sonido de siempre: no dice qué fue ni si es bueno o malo; simplemente pasa. ¡La gracia es el caos!
- **Caos y nostalgia:** estructuras que aparecen (casas de aldea, iglú, barcos hundidos, portales en ruinas, torre de
  saqueadores, barco del End…, con sus cofres), fuente de los deseos (tira pepitas de oro al agua: premios, o nada, o un
  pececillo), comerciante con ofertas buenísimas (tierra → diamantes, semillas → lucky blocks, pluma → élitros…), ovejas
  jeb_ que cambian de color, Dinnerbones boca abajo, enjambres de bichos raros, el gigante clásico y un zombi gigante que
  sí camina, mobs gigantes y ejércitos diminutos, illagers (también los de Illager Invasion), laberinto de obsidiana de 3 de
  alto que reemplaza el carril (no puedes poner ni romper bloques hasta cruzarlo), Herobrine, conejos asesinos, jinetes de
  pollo, calabaza maldita en la cabeza, diamantes falsos, lluvia de flechas, teletransporte, el susto del creeper, espada
  de la suerte, cerdo de carreras y fiesta de jukebox con loros bailando. Y más: ¡MLG! (te lanza al cielo con un cubo de
  agua), torre de lucky blocks, toque de Midas, fiesta de slimes, camino arcoíris, portal del Nether, piñata (una llama que
  suelta premios al morir), patata caliente (explota a los 10 s si aún la tienes: ¡pásala!), intercambio de sitio con
  otro jugador, inventario revuelto, lluvia de patatas, fiesta de pasteles, ghasts, cerdos voladores y muro de cristal.
  Y también: apocalipsis zombi, colmillos del evocador, levitación, cristales del End, vexes, el Warden (rarísimo), lluvia
  de huevos, lluvia de oro, un faro encendido y lucky blocks que caen del cielo.
- **Ítems chistosos** (nombre y colores propios, descripción, encantamientos imposibles y atributos): Palo del Empujón
  (empuje X), Pescado Bofetada, Zapatillas Turbo, Botas Saltarinas, Casco de Gigante (te hace enorme), Gorrito Diminuto,
  Varita de Fuego, Hacha del Leñador Loco, Pico de Cartón (un solo uso), Plumero Mortal, Galleta de la Fortuna, Tridente
  de Zeus, Arco Chistoso (retroceso X), Escudo de Cartón, Manzana Prohibida, Brazos de Mono (alcance enorme), Pluma
  Antigravedad (en la otra mano), Bola de Nieve Furiosa y Jugo de Coraje.
- **Minijuegos** (de mapas de dominio público, cortados con `tools/maps_extract.py`):
  - **Habitación de parkour:** te lleva lejos a una de las 100 habitaciones de "100 Rooms Parkour" al azar; al salir
    de ella vuelves donde estabas (y ganas un lucky block).
  - **Dropper:** arriba de uno de los 18 niveles de "The Furious Dropper 2" y "Just The Beginning"; si te golpeas
    vuelves arriba sin daño; al caer en el agua (o en algo seguro) del fondo vuelves donde estabas.
  - Mientras dura no se pueden poner ni romper bloques y ningún daño cuenta (4 minutos como máximo).
- **Con mobs e ítems de otros mods:** monstruos con nombres ridículos, un monstruo gigante, mascotas, lluvia de ítems,
  rodeo (te subes a lomos de algo salvaje), fiesta de mobs con gorritos y transmutación (los mobs se convierten en otros).
- **Más malos:** hambre, suelo de magma, ladrón (un zombi bebé se lleva dos cosas tuyas), lluvia ácida, manos de
  mantequilla, torre de mobs, creepers invisibles, yunque en la cabeza, piglins brutos, endermans furiosos y ovejas bomba.
- `/luckyblock event <id>` (operadores) lanza un evento concreto para probarlo.
- **Bueno:** ítems de la suerte, lluvia de minerales, lluvia de comida, cofre del tesoro, fuente de experiencia, bendición (efectos buenos),
  mascotas domadas, golems guardianes, pilar de menas, más lucky blocks, equipo de batalla encantado, fiesta de fuegos artificiales.
- **Malo:** basura, trampa de yunques, encierro (caja que hay que romper para salir), TNT por todos lados, anillo de mobs hostiles,
  tormenta de rayos, salir volando, maldición (efectos malos), nido de arañas, creepers cargados, plaga de pececillos, lluvia de meteoritos,
  cofre trampa, derrumbe de grava.
- Todo usa lo que haya en la instancia: mobs hostiles, efectos, menas, gemas, comida, armaduras y armas de cualquier mod.
- **Con mods** (si el mod no está, sale otro premio):
  - **Arsenal:** un arma de fuego cargada con su munición (TACZ: cualquier arma de los paquetes, con su bala y a veces su
    caja de munición llena; Scorched Guns: la bala de cada arma y la caja que le corresponde).
  - **Caja de munición:** cofre con balas y cajas para las armas que llevas encima.
  - **Reliquia legendaria** (encantada): armas de Celestisynth, armas y escudos de Cataclysm, Mowzie's Mobs, BOMD,
    Mutant Monsters, o un artefacto de Incendium.
  - **Torreta** de Scorched Guns con módulo de objetivo, 1-3 módulos más y munición.
  - **Pociones** de todos los mods (normales, arrojadizas y persistentes) y elixires de Incendium (inmortalidad incluida).
  - **Huevos generadores**; muy rara vez, el **huevo de un jefe** (Cataclysm, Mowzie's, Mutant Monsters…).
  - `/luckyblock gifts` (operadores) muestra qué daría cada premio.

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
- Muro oeste: botones 1 a 8 jugadores: marcan la cantidad (cartel en verde, "✔ elegido"); el circuito se genera al
  pulsar **Re-generar**, con todo lo marcado (jugadores, largo y opciones).
- Muro este, en simetría: **Iniciar** (solo con el circuito al 100 %: reparte carriles al azar, lleva a cada uno a su salida,
  cuenta atrás desde 10: quietos en la salida, se puede mirar y saltar pero no moverse hasta el 0) y **Re-generar** (otro circuito con los mismos jugadores). Los bloques de comandos quedan escondidos.
- Comandos: `/luckyblock race <1-8> (elegir) | build <1-8> (generar ya) | start | regen | clear | map <x0> <x1>`, `/luckyblock lobby`. Para todos: `/lobby`
  (volver al lobby; en una partida, te rindes).
- El circuito empieza lejos del lobby (x = 1500). Trazado: rectas alineadas a los ejes (nunca de más de 100 bloques) unidas
  por curvas de 90°; las subidas y bajadas van en rectas (escalones perfectos) y las curvas son planas. Espiral cuadrada.
- Cruces de carriles: todo al revés, los extremos opuestos que se cambian por encima y por debajo de todos, todos se corren
  un sitio y el último cruza a la otra punta, mezcla al azar o parejas. Un cruce puede repartirse entre varias rectas y
  curvas; dos carriles que se cortan siempre van a 6 o más de altura.
- Checkpoints y meta son plantillas fijas: 3 filas de placas de oro siempre; 10 bloques tranquilos antes y después.
- Quien toque cualquier placa de la meta va directo a la sala de preparación (en partida o no). Se revisa cada tick y todo
  el tramo recorrido, así que corriendo no se salta.
- Circuito procedural de 1000, 1600 o 2250 bloques (botones del lobby), recta de 100 antes de la meta:
  - Carriles de 9 de ancho, borde de 1 bloque y decoración propia, la misma en todo el carril (farolas, muro de piedra, arbustos,
    macetas, láminas de cristal, valla con faroles de almas, arbolitos o varas del End). 2 de grosor: arriba color, abajo bedrock.
  - Todas las subidas y bajadas son escalones: 3 bloques planos + 1 losa por nivel; la decoración del borde
    sigue un patrón fijo y simétrico en los dos lados.
  - Todos los bordes tienen luz: farolas o faroles en la decoración y, donde no hay (túneles, pruebas, escalones, estilos sin
    farol), un bloque de luz dentro del borde cada 8 bloques. De noche todo queda iluminado.
  - Lucky blocks cada 15 bloques: en las rectas, en la misma línea en todos los carriles; en las curvas, según lo que
    recorre cada carril (misma densidad para todos: el de dentro lleva menos, el de fuera más).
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
- Tabla "Leaderboard" (siempre visible en el mundo; se pone a cero en cuanto acaba la partida; muestra los jugadores
  elegidos en el lobby o los que están jugando): keepInventory true/false y Race mode / Normal mode; el tiempo; y una fila por jugador conectado
  (siempre, aunque tenga 0) con ★ estrellas, ☠ muertes, lucky blocks rotos de su carril y su tiempo de llegada, toda
  del color de su carril.
- El primero en llegar a la meta gana una estrella. Quien rompa todos los lucky blocks de su carril, otra.
- En cuanto CUALQUIER jugador entra a la sala de preparación (por la meta o como sea) empiezan 2 minutos para todos,
  con aviso en pantalla y en el chat; después todos van a la arena, como estén.
- Luego 3 minutos en la **sala de preparación** (sin PvP, cuenta atrás en la barra de arriba), cerca del lobby (0 100 -52) y
  protegida como él. Se coloca desde la plantilla `prep_room.nbt` (hecha a mano, con mesas de otros mods: si un mod no está,
  su bloque no se pone). Está desde que se crea el mundo y nunca se sobrescribe; en cada partida solo se rellenan los barriles.
  `tools/room_build.py` la vuelve a escanear desde un mundo. Diseño original: óvalo de pizarra, cuarzo cincelado y madera con cúpula de cristal y sensores de luz en modo luna. Apareces
  en el centro sobre una magnetita entre escaleras de cuarzo y una alfombra arcoíris. Encantamientos con barriles de lapislázuli,
  pociones con agua infinita y barriles de verrugas, cocina con los 3 hornos y barriles de carbón, crafteo, cartografía, telar,
  afilador, herrería, cortapiedras y 3 yunques apilados (no se gastan). El lado este queda libre para objetos de mods, con un
  gran ventanal al vacío. Estandartes, velas, arbustos y lámparas colgantes. Al colocarla se añaden alfombras de colores
  en anillos, simétricas respecto al centro, solo en suelo libre (no quitan ni tapan nada).
- En la arena es de día siempre (el ciclo se para y vuelve al acabar la partida).
- Arena final (lejos): porción redonda de radio 40 y 10 de profundidad, con lomas, árboles, picos o rocas, de un bioma en miniatura al azar (pradera, playa,
  islotes, nether, end, badlands, desierto, volcán, nieve, champiñones, cerezos, selva, pantano, abismo (sculk), hielo que
  resbala, cueva frondosa, golosinas, templo del océano, panal, granja, cristal, cobre que se oxida, cementerio, templo, sabana, nubes, bosque distorsionado o cantera), casi plana; `/luckyblock arena [0-27]`: cuenta atrás de 10 s y PvP; quien muere queda de
  espectador; el último en pie gana una estrella. En los lucky blocks también sale una estrella (1 de cada 100).
- Al terminar la partida se vacía el inventario de todos.
- Gana quien tenga más estrellas; si hay empate, DESEMPATE en la misma arena (tal como quedó) solo con los empatados,
  con otra cuenta atrás de 10 s. Estrella en un lucky block: muy rara (1 de cada 150).
- La barra de carga del circuito cambia de color (morada al borrar; roja, amarilla, verde y azul al construir).
- `/luckyblock arena` construye la sala y la arena para verlas.

## Servidor dedicado
En `server.properties`: `level-type=justaluckyblock\:lucky` (o `justaluckyblock\:lucky_islands`) y `enable-command-block=true`.
