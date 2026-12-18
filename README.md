# Just a Lucky Block

Mod para **NeoForge 1.21.1** centrado en un único bloque: el **Lucky Block**. Al romperlo se desencadena un evento aleatorio, favorable (55 %) o desfavorable (45 %), sin aviso previo. Incluye además un tipo de mundo propio, **Lucky Islands**, con carreras multijugador en circuitos procedurales.

## Características

### Eventos
- **Más de un centenar de eventos:** estructuras con botín, comerciantes con ofertas excepcionales, mobs gigantes o diminutos, lluvias de objetos, trampas, jefes, teletransportes, fuegos artificiales y muchos más.
- **Objetos únicos** con nombre, atributos y encantamientos propios: Palo del Empujón, Tridente de Zeus, Casco de Gigante, Brazos de Mono, Pluma Antigravedad, entre otros.
- **Minijuegos:** salas de parkour y niveles de dropper (procedentes de mapas de dominio público), tras los cuales el jugador regresa a su posición original.
- **Integración automática con otros mods:** los eventos utilizan los mobs, efectos, menas, comida, armas y armaduras de toda la instancia.
- **Contenido específico para mods populares:** armas y munición de TACZ y Scorched Guns, reliquias de Cataclysm, Mowzie's Mobs, Celestisynth, BOMD, Mutant Monsters e Incendium, torretas, pociones y huevos de jefe. Si un mod no está instalado, se otorga otro premio.

### Encantamientos
El 50 % de los objetos aparece sin encantar y el resto con encantamientos compatibles aleatorios. El **modo loco** permite niveles de hasta 255 e ignora las incompatibilidades.

### Editor (operadores)
Disponible en **Mods → Just a Lucky Block → Config** o con `/luckyblock`.
- Selección de los objetos que pueden aparecer, organizados por pestañas del inventario creativo, con buscador (`@mod` filtra por mod) y filtros.
- Clasificación de cada objeto como lucky o unlucky.
- Presets guardables y modo loco activable (`/luckyblock crazy true|false`).
- Por defecto se incluyen todos los objetos de la instancia, también los de mods añadidos más adelante.

### Mundo Lucky Islands y carreras
Tipo de mundo vacío con un **lobby protegido** desde el que se configuran y lanzan las partidas.
- **Carreras de 1 a 8 jugadores** en circuitos procedurales de 1000, 1600 o 2250 bloques, con un carril decorado por jugador y Lucky Blocks repartidos equitativamente.
- **Trazado variado:** rectas y curvas, escalones, cruces de carriles a distintas alturas, espirales y pruebas (parkour, elytra, caídas a agua o slime, superficies de hielo, magma o miel, túneles de cristal).
- **Checkpoints** cada 500 bloques y meta con detección precisa en cada tick.
- **Entorno decorado** con figuras, islas flotantes y cielo y niebla que cambian por zonas; iluminación completa del circuito.
- **Modo carrera:** marcador con estrellas, muertes, Lucky Blocks rotos y tiempos; sala de preparación de 3 minutos con estaciones de crafteo, encantamiento y pociones; y **arena final PvP** en uno de 28 biomas en miniatura, con desempate automático.
- **Opciones del lobby:** longitud del circuito, modo carrera y conservar inventario.

## Comandos

- `/luckyblock event <id>`: lanza un evento concreto.
- `/luckyblock gifts`: muestra los premios posibles.
- `/luckyblock race <1-8> | build <1-8> | start | regen | clear | map <x0> <x1>`: gestión de carreras.
- `/luckyblock option length <bloques> | race | keepinv | stopgame`: opciones de partida.
- `/luckyblock arena [0-27]`: construye la sala de preparación y la arena.
- `/luckyblock lobby` y `/lobby`: regreso al lobby (durante una partida equivale a rendirse).

## Servidor dedicado

En `server.properties`:

```
level-type=justaluckyblock\:lucky
enable-command-block=true
```

(`justaluckyblock\:lucky_islands` también es válido).

## Configuración

`config/justaluckyblock/config.json` y `config/justaluckyblock/presets/`.

## Desarrollo

```
./gradlew build      # build/libs/JustALuckyBlock-1.21.1-<versión>.jar
```

- Idiomas: `python3 tools/lang.py` (en_us, es_es, es_mx, es_ar).
- Minijuegos: extraídos de los mapas con `tools/maps_extract.py`.
- Lobby: plantilla `data/justaluckyblock/structure/lobby.nbt`, generada con `python3 tools/lobby_build.py tools <carpeta del mundo> src/main/resources/data/justaluckyblock/structure/lobby.nbt`.
- Sala de preparación: plantilla `prep_room.nbt`, regenerable con `tools/room_build.py`.
- Para portar el mod a otra versión o modloader, consulta [PORTING.md](PORTING.md).

## Licencia

Distribuido bajo la [Apache License 2.0](LICENSE). El software se proporciona «tal cual», sin garantías de ningún tipo.
