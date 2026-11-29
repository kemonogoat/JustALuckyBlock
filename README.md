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
  cuenta atrás 3-2-1) y **Re-generar** (otro circuito con los mismos jugadores). Los bloques de comandos quedan escondidos.
- Comandos: `/luckyblock race <1-8> | start | regen | clear | map <x0> <x1>`, `/luckyblock lobby`.
- Circuito procedural de 1000 bloques, recta de 100 antes de la meta:
  - Carriles de 9 de ancho, borde de 1 bloque y decoración propia, la misma en todo el carril (farolas, muro de piedra, arbustos,
    macetas, láminas de cristal, valla con faroles de almas, arbolitos o varas del End). 2 de grosor: arriba color, abajo bedrock.
  - Subidas en escalinatas cortas (medio bloque por bloque) con descansos planos entre ellas; la decoración del borde
    sigue un patrón fijo y simétrico en los dos lados.
  - Lucky blocks centrados y alineados entre carriles (también en curvas), solo en suelo plano, la misma cantidad en todos.
  - Parejas de carriles se cruzan en espiral; variante rara: todos suben juntos en una espiral
    de 2 vueltas alrededor de un faro.
  - Pruebas: loma, caída a 1 bloque de agua, caída a slime, elytra, parkour (bordes rotos, cristales flotando), pasarela de
    1 bloque o de paneles, hielo/magma/miel con paredes de cristal, túneles de cristal con entradas de hormigón/terracota/lana.
  - Checkpoints en recta cada 500 bloques: placas de oro bajo un torii japonés. Meta a cuadros con placas de hierro.
- Alrededor: pixel art, tetris grandes, esferas, pirámides, islas, nubes con arcoíris, aros, hongos y muchas luces flotando.
  El cielo y la niebla cambian por zonas.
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
