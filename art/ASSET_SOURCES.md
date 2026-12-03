# Provenienza e sorgenti degli asset

`source/items-atlas.png` è l'atlante originale prodotto con lo strumento integrato **imagegen**, con sfondo trasparente. `PROMPTS.md` conserva il prompt completo. Le 16 celle vengono separate e ridimensionate dal generatore per ottenere icone leggibili nell'inventario.

I modelli cubici, i materiali pixel, le maschere, le carte e la cornice dei tooltip sono generati dal codice originale in `scripts/build_assets.py`. La stessa sorgente contiene sintesi degli effetti e composizione delle nove musiche. Gli Ogg sono mono, 22050 Hz, Vorbis, codificati con ffmpeg. Non contengono registrazioni, campioni o musiche scaricati da Roblox.

`source/vanilla-item-fallbacks.json` conserva le definizioni di oggetti Minecraft necessarie a mantenere il rendering originale quando un oggetto non ha una stringa CustomModelData del plugin. Sono metadati di compatibilità estratti dal client ufficiale **Minecraft Java 1.21.11**, distribuito da Mojang: [client.jar](https://piston-data.mojang.com/v1/objects/ba2df812c2d12e0219c489c4cd9a5e1f0760f5bd/client.jar), SHA-1 `ba2df812c2d12e0219c489c4cd9a5e1f0760f5bd`. Le texture e l'audio vanilla non vengono redistribuiti nel pack.

Per sostituire effetti con altri asset, mantieni i percorsi Ogg indicati in `resource-pack/assets/dieofdeath/sounds.json`; per la grafica, modifica le PNG o i modelli sotto `assets/dieofdeath/`. Esegui `./gradlew build` per rigenerare ZIP e hash incorporato. Pubblica plugin e ZIP insieme, alla versione riportata in `build.gradle.kts`.

Le maschere e le armature di Minecraft sono disegni originali del progetto. I riferimenti indicati sugli oggetti sono MeQuot, Cookieware, Devesto, JetDroid e Mr. Screwy. La selezione segue questa rassegna della community. [Gameplay con le cinque skin](https://www.youtube.com/watch?v=cGo2iCcbsJI)
