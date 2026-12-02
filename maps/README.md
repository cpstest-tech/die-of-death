# The Block HQ — mondo Minecraft

[Scarica il mondo completo](https://github.com/cpstest-tech/die-of-death/releases/download/v1.1.0/DieOfDeath-TheBlockHQ.zip) per **Minecraft Java 1.21.11**. È una costruzione originale ispirata a [The HQ di Die of Death](https://die-of-death.fandom.com/wiki/The_HQ), con due ali uffici, un corridoio centrale, seminterrato, fontana, parcheggio, coperture e lobby separata.

![Vista dei blocchi, con tetti rimossi solo nella visualizzazione](anteprima.png)

Il file contiene un mondo Java effettivo con `level.dat` e quattro regioni Anvil: non è uno schematic e non richiede WorldEdit. Estrai la cartella `DieOfDeath-TheBlockHQ` in `.minecraft/saves/` per aprirla in singolo, oppure caricala sul tuo server come mondo. Nel pacchetto trovi `LEGGIMI.txt` e il frammento di configurazione con tutti gli spawn per il plugin.

Per il server principale, il valore di `server.properties` è:

```properties
level-name=DieOfDeath-TheBlockHQ
```

Il minigioco richiede il plugin DieOfDeath su Paper. Il mondo da solo permette di esplorare la costruzione; round e abilità vengono dal plugin. Per esplorare in singolo puoi usare i comandi creativa/spettatore e `/tp @s 0 82 15`.

**Configurazione pronta:** [scarica config.yml](https://github.com/cpstest-tech/die-of-death/releases/download/v1.1.0/config.yml) e salvalo come `plugins/DieOfDeath/config.yml`. Include tutte le impostazioni del plugin e i punti della mappa. Per mantenere le tue impostazioni attuali, copia solo la sezione di [arena-config.yml](arena-config.yml). Il mondo caricato deve chiamarsi `DieOfDeath-TheBlockHQ`.

La lobby si trova a `0.5 81 -45.5`; il killer parte nel seminterrato a `-20.5 73 4.5`. Quattro spawn civili distribuiscono i giocatori nel cortile. Il mondo è composto da 42 chunk; l'arena occupa 73 × 71 blocchi, con la lobby separata a nord. Due scale indipendenti collegano il seminterrato alla superficie. Il confine contiene anche le abilità aeree.

![Pianta e spawn](pianta.png)

La costruzione è stata generata **interamente offline**, senza avviare processi Minecraft o server. `scripts/build_world.py` scrive direttamente NBT e regioni, verifica gli spawn e la percorribilità; `scripts/map_nbt.py` fornisce il codec NBT. I file sono stati controllati anche con un parser NBT indipendente, confrontando 516.096 celle con il progetto. I chunk riprendono dalla fase di calcolo della luce al primo caricamento. Il comportamento visivo e il bilanciamento in una partita restano da verificare con un client reale.

```bash
python3 scripts/build_world.py
```

L'output è `maps/DieOfDeath-TheBlockHQ.zip`. Nessun server viene avviato da questo comando.
