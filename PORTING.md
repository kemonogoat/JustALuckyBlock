# Just a Lucky Block: guía para portar

Base: NeoForge 1.21.1, Java 21, ModDevGradle. Sin dependencias.

| Archivo | Qué hace | ¿Depende de versión/loader? |
|---|---|---|
| `JustALuckyBlock` | Registro del bloque/ítem, pestaña creativa, eventos | **Sí** (DeferredRegister, buses) |
| `LuckyBlock` | `playerWillDestroy` → lanza el evento | Poco |
| `LuckyEvents` | Todos los eventos, encantamientos, tareas con retraso, comando | Medio: entidades, componentes de ítems (1.20.5+), encantamientos como registro (1.21+) |
| `LuckyPool` | Lista compacta (base + excepciones + clasificación), presets en JSON | Poco (Gson, tags `c:`) |
| `LuckyNet` | Paquetes con JSON comprimido | **Sí** (API de red) |
| `LuckyWorld` | Calle de Lucky Islands al crear el mundo | `LevelEvent.CreateSpawnPosition` |
| `client/LuckyScreen` | Editor (GUI inmediata) | **Sí**: `GuiGraphics`, `CreativeModeTabs.tryRebuildTabContents` |
| `resources/data/.../world_preset`, `biome` | Tipo de mundo y bioma | Formato JSON por versión |

## Otra versión de NeoForge
- 1.21.2+: `ItemStack` y encantamientos casi iguales; revisar `ArmorItem` (en 1.21.2 pasa a componentes `EQUIPPABLE`) y `MobSpawnType` → `EntitySpawnReason`.
- 1.20.5–1.20.6: encantamientos no son registro dinámico: usar `BuiltInRegistries.ENCHANTMENT` e `Enchantment.canEnchant`.

## Forge 1.20.1
- Ítems con NBT: `ItemStack.enchant(Enchantment, int)` (en NBT el nivel admite hasta 32767: el modo loco puede subir más).
- Fuegos artificiales y otros componentes → NBT (`Fireworks`, `Explosions`).
- Red: `SimpleChannel`. Comandos y eventos con los mismos nombres en `MinecraftForge.EVENT_BUS`.
- El tipo de mundo: JSON igual en `data/<mod>/worldgen/world_preset` + tag `minecraft:normal`.

## Fabric
- `ModInitializer` + `ClientModInitializer`; registro con `Registry.register`.
- Romper: `PlayerBlockBreakEvents.AFTER` (o el mismo override de `playerWillDestroy`).
- Ticks: `ServerTickEvents.END_SERVER_TICK`; comandos: `CommandRegistrationCallback`.
- Red: `PayloadTypeRegistry` reutilizando los records de `LuckyNet`.
- Spawn del mundo: mixin a `MinecraftServer.setInitialSpawn` (Fabric no tiene `CreateSpawnPosition`).
- Botón de config: `ModMenuApi` (Mod Menu).
- Tags comunes: Fabric usa los mismos `c:` desde 1.21 (`ConventionalItemTags`).
