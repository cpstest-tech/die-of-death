# Die of Death — Paper

[Scarica il plugin dalla release più recente](https://github.com/cpstest-tech/die-of-death/releases/latest) · [Build e test](https://github.com/cpstest-tech/die-of-death/actions)

Plugin per **Paper 1.21.11 e Java 21**, senza mod da installare sui client. Una singola arena, almeno due giocatori. Porta in Minecraft il ciclo di gioco di Die of Death con **11 abilità classiche dei civili e i 5 killer classici**: Pursuer, Badware, Artful, Killdroid e Harken.

È una reinterpretazione delle meccaniche per Minecraft: distanze, danni, animazioni, stamina, trappole e bilanciamento sono adattati. Include un resource pack con grafica e audio originali e il [mondo The Block HQ](maps/README.md), ispirati al gioco. Il negozio di Roblox resta fuori da questa versione. Include un'API per aggiungere game mode.

![Anteprima degli oggetti del resource pack](art/preview.png)

## Installazione rapida

1. Copia `build/libs/DieOfDeath-1.1.1.jar` nella cartella `plugins/` del server Paper **1.21.11**.
2. Avvia il server. Da operatore, posizionati nella lobby e usa `/dod setlobby`.
3. Posizionati nello spawn del killer e usa `/dod setkiller`.
4. Posizionati negli spawn dei civili e usa `/dod addspawn` per ciascuno. Killer e civili devono essere nello stesso mondo. Gli spawn richiedono pavimento solido e spazio libero sopra.
5. Almeno due giocatori usano `/dod join`. L’intervallo automatico dura almeno 30 secondi. `/dod start` lo anticipa. Durante il draft, lo stesso comando fa partire il round usando le carte già scelte o la carta predefinita.

La lobby può essere in un altro mondo. Il plugin non costruisce un'arena: prepara una mappa con nascondigli, passaggi e ostacoli. Per nove giocatori, configura diversi spawn civili distanziati dallo spawn del killer. Usa preferibilmente un server dedicato alla modalità.

Nella lobby gli NPC aprono il menu e la selezione del killer. Il tabellone alterna le classifiche delle vittorie da civile e da killer, salvate in `players.yml`. Il pannello `/dod adminpanel` può assegnare il killer del prossimo draft e aggiungere abilità ai partecipanti del round in corso.

I round che partono con un solo civile danno 15 secondi di movimento e preparazione prima della LMS. La LMS rivela i civili per 10 secondi, con pause di 5 secondi, e il killer per i primi 10 secondi. L’invisibilità sospende il reveal per chi la usa. Showtime richiede Banana Peel contro Artful, Vigilante Shootdown richiede Revolver contro Killdroid e Careless richiede Caretaker contro un solo killer. Le prime due varianti hanno precedenza su Careless.

## Resource pack e suoni

Scarica **plugin e pack abbinati** dalla [release v1.1.0](https://github.com/cpstest-tech/die-of-death/releases/tag/v1.1.0). Il pack è `DieOfDeath-Pack-1.1.0.zip`, per Minecraft Java **1.21.11**; il formato risorse è 75.0, verificato nella [documentazione ufficiale Mojang](https://www.minecraft.net/en-us/article/minecraft-java-edition-1-21-11).

- **Installazione automatica:** con il plugin aggiornato, `/dod join` propone il download del pack pubblicato nella stessa release. Accetta la richiesta di Minecraft. `/dod pack` ripropone il download.
- **Installazione manuale:** copia lo ZIP, senza estrarlo, in `.minecraft/resourcepacks/` e attivalo dalle opzioni risorse. Se disattivi il download automatico e tutti usano il pack manualmente, imposta `resource-pack.assume-installed: true` per attivare l'audio personalizzato.
- **Compatibilità vanilla:** gli oggetti usano stringhe CustomModelData con fallback alle definizioni vanilla originali. Senza pack restano gli oggetti Minecraft e i suoni vanilla; rifiutare il download non impedisce di giocare con la configurazione predefinita. Il pack viene aggiunto agli eventuali pack del server già presenti.

Le icone coprono le 11 abilità civili e i cinque killer; le varianti includono le speciali selezionate, le carte del draft, le cinque maschere e otto utilità. Armi, maschere, computer, muri, pad, music box, killbot e pupazzi hanno modelli dedicati. I modelli delle utilità usano ItemDisplay, con hitbox separate.

L'audio comprende effetti e **9 musiche originali**: un tema per killer, lobby, draft, ambientazione e Last Man Standing. Il plugin cambia musica in base al round e alla vicinanza del killer, riproduce gli effetti per abilità, danni, cure, parate e avvisi, e interrompe la propria musica all'uscita. I sottotitoli sono inclusi. Sono ricreazioni originali, non le registrazioni o le canzoni del gioco Roblox.

Per associare brani specifici alle LMS, imposta gli ID dei suoni e le loro durate in `resource-pack.lms-music`. Il pack distribuito usa il tema LMS incluso nel progetto. [Showtime, di AximSC](https://www.youtube.com/watch?v=YTVdCfu250U) · [Careless (V2), di TheEpikGamers](https://www.youtube.com/watch?v=oRmQaqpOd9k) · [Vigilante Shootdown, di theonlywhitesofa](https://www.youtube.com/watch?v=khCNTNQba0U)

La sezione `resource-pack` di `config.yml` controlla invio automatico, obbligatorietà, suoni, musica, volume e outfit dei killer. URL e SHA-1 vuoti selezionano il pack della release del plugin, il cui hash è incorporato in compilazione. Per un hosting diverso, imposta sia `url` HTTPS sia `sha1` dello ZIP. `required: true` attiva il comportamento di Minecraft che disconnette chi rifiuta il pack.

I sorgenti sono in `resource-pack/`, l'atlante originale e la provenienza in `art/`. Per rigenerare gli asset servono Python 3, Pillow e ffmpeg:

```bash
python3 scripts/build_assets.py
./gradlew build
```

La normale compilazione non rigenera immagini o audio: usa gli asset già presenti e crea lo ZIP riproducibile in `build/resource-pack/`. `scripts/verify_pack.py` controlla riferimenti di modelli e texture, fallback vanilla, file PNG, Ogg Vorbis, sottotitoli e contenuto dello ZIP.

## Controlli

| Ruolo | Controllo | Azione |
| --- | --- | --- |
| Civile | Click destro sull'oggetto | Usa l'abilità assegnata a quell'oggetto |
| Killer | Click sinistro con il suo oggetto | Attacco base; Eject per Killdroid |
| Killer | Click destro | Usa l'abilità speciale selezionata |
| Killer | Shift + click destro, oppure F | Seleziona la speciale successiva |
| Civile | Colpisci un computer, muro, music box o killbot | Danneggia l'oggetto del killer |

Il killer riceve **un solo oggetto**. Il suo nome mostra la speciale selezionata e la descrizione ricorda i controlli. La barra XP mostra la stamina; la barra azioni mostra stamina, cooldown e Noise per Harken. La bossbar mostra stato e tempo del round.

## Round ed Evilness

`WAITING → INTERMISSION → DRAFT → ACTIVE → ENDING → WAITING`

- Intervallo di 30 secondi; scelta delle carte di 15 secondi; round di 180 secondi.
- Chi ha più Evilness diventa killer. Le parità vengono risolte casualmente. L'Evilness del killer si azzera quando il round diventa attivo; una scelta carte annullata non la consuma.
- Ogni civile riceve tre carte, ognuna con due abilità diverse. Se non sceglie, riceve la prima carta. Può usare anche `/dod choose 1`, `2` o `3`.
- Sopravvivere, stordire il killer, bloccare un colpo, aiutare i compagni e distruggere computer assegnano Evilness. I valori sono in `config.yml`; gli accumuli sono frazionari.
- L'eliminazione di un civile aggiunge 20 secondi al timer. Quando resta un solo civile, il timer passa una sola volta a 60 secondi. Un round a due giocatori entra in LMS dopo i 15 secondi di preparazione.
- I civili vincono se il tempo finisce o tutti i killer vengono eliminati/disconnessi. I killer vincono se non rimangono civili. Un'uscita durante la scelta carte annulla il round.
- I nuovi arrivi durante un round aspettano il successivo in lobby. Si gioca con un massimo di nove partecipanti per round; gli altri restano in coda.
- I giocatori eliminati diventano spettatori e restano in coda. `/dod leave` ripristina lo stato originale e rimuove dalla coda.

Evilness e killer preferito sono salvati per UUID in `plugins/DieOfDeath/players.yml`, con scrittura su file temporaneo e sostituzione. Gli aggiornamenti periodici avvengono ogni dieci secondi e ai passaggi di round.

## Oggetti dei civili

| Abilità | Oggetto | Funzione |
| --- | --- | --- |
| Adrenaline | Zucchero | Scatto prolungato, poi recupero; blocca le altre abilità |
| Banana Peel | Colorante giallo | Trappola che fa scivolare il killer e chi l'ha piazzata |
| Block | Scudo | Finestra di parata; annulla un colpo e cura |
| BonusPad | Pedana a pressione d'oro | Pad temporaneo che accelera i civili |
| Caretaker | Fetta di anguria scintillante | Cura alleati davanti al giocatore, con recupero nel tempo |
| Cloak | Membrana di fantasma | Invisibilità temporanea ai killer; i danni la interrompono |
| Dash | Piuma | Scatto direzionale che consuma stamina |
| Hotdog | Manzo cotto | Cura dopo una preparazione; aumenta HP massimi e riduce stamina massima |
| Punch | Mattone | Colpo ravvicinato che danneggia e stordisce |
| Revolver | Bardatura di ferro | Proiettile stordente; richiede una successiva ricarica |
| Taunt | Corno di capra | Provoca un killer vicino, lo rivela e concede breve protezione |

Caretaker riduce di 5 HP la salute massima, BonusPad di 2 HP e Revolver di 10 la stamina massima. **2 HP Minecraft = 1 cuore**; la scala predefinita è 100 HP Roblox → 20 HP Minecraft.

Sinergie: **CarePad** (BonusPad + Caretaker) cura invece di accelerare; **Loveshot** (Revolver + Caretaker) cura chi spara quando colpisce. In Last Man Standing contro Artful, Banana diventa un lancio offensivo rapido; contro Killdroid, Revolver diventa più rapido, più potente e non richiede ricarica.

## Killer

| Killer | Oggetto unico | Attacco base | Speciali |
| --- | --- | --- | --- |
| Pursuer | Ascia di ferro | Swing | Cleave: affondo e sanguinamento; Howl: rallentamento ad area; Stalk: invisibilità e ricognizione |
| Badware | Osservatore | Swing | Firewall Bypass: computer distruttibili; Bolt: carica potenziata dai computer; Rift: teletrasporto consumando un computer |
| Artful | Verga di blaze | Swing | Implement: muri temporanei; Copywrite: music box; Repurpose: conserva e riutilizza muro, music box o impronta di un civile |
| Killdroid | Carica di fuoco | Eject | Flight: volo direzionale con aiuto alla mira; Deploy: killbot a prossimità; Detonate: corsa ed esplosione con danno a sé stesso |
| Harken | Frammento di eco | Stab / Swing | Repress o Pummel, Agitation o Light Piercer, Immolate |

In stato Calm, Harken genera Noise con la zona di Repress, le onde di Agitation e i civili colpiti da Stab. Anche Punch, Revolver e Taunt generano Noise. Con almeno 35 Noise, **Shift + F** attiva Enrage e sostituisce le prime tre mosse con Swing, Pummel e Light Piercer. Un Pummel mancato lancia Tangle. Immolate consuma salute e funziona in stato Calm. Tempi, collisioni e danni sono adattati a Paper. [Trailer di Fashionably Late](https://www.youtube.com/watch?v=7yZOZxStDBo) · [Dimostrazione del kit](https://www.youtube.com/watch?v=bKX5-02kIbU)

I muri di Artful sono barriere di movimento rappresentate da entità, non blocchi modificati nella mappa. I killer e i civili sotto Cloak possono attraversarli. Le utilità sono temporanee, distruttibili e rimosse a fine round o all'uscita del proprietario. Esplosioni e proiettili non distruggono blocchi. Le rivelazioni usano particelle visibili al destinatario, senza un contorno attraverso i muri; la visuale di Minecraft resta differente da Roblox.

## Comandi

| Comando | Permesso | Uso |
| --- | --- | --- |
| `/dod join` | `dod.play` | Entra in coda |
| `/dod leave` | `dod.play` | Esce e ripristina il giocatore |
| `/dod killer [nome]` | `dod.play` | Sceglie il killer preferito; senza nome apre il menu |
| `/dod choose [1-3]` | `dod.play` | Sceglie la carta durante il draft |
| `/dod status` | `dod.play` | Stato del round e propria Evilness |
| `/dod abilities` | `dod.play` | Promemoria dei controlli |
| `/dod pack` | `dod.play` | Propone di nuovo il resource pack |
| `/dod setlobby` | `dod.admin` | Imposta la lobby |
| `/dod setkiller` | `dod.admin` | Imposta lo spawn killer |
| `/dod addspawn` | `dod.admin` | Aggiunge uno spawn civile |
| `/dod clearspawns` | `dod.admin` | Svuota gli spawn civili |
| `/dod menu` | `dod.play` | Apre il menu del giocatore |
| `/dod adminpanel` | `dod.admin` | Apre i controlli del round, la selezione prioritaria del killer e l’assegnazione delle abilità |
| `/dod start` | `dod.admin` | Anticipa l’intervallo o conclude il draft già aperto |
| `/dod finish` | `dod.admin` | Termina il round come scadenza del timer, senza vittorie in classifica |
| `/dod stop` | `dod.admin` | Annulla il round e ferma i round automatici fino a start |
| `/dod mode <id>` | `dod.admin` | Sceglie una modalità registrata |
| `/dod evilness <giocatore-online> <valore>` | `dod.admin` | Imposta l'Evilness |

`dod.play` è concesso a tutti; `dod.admin` agli operatori. La configurazione dell'arena si modifica nello stato WAITING. Le altre impostazioni vengono lette all'avvio: dopo aver modificato `config.yml`, riavvia il server.

## Ripristino del giocatore

Prima dell'ingresso in coda, il plugin salva inventario, armatura, seconda mano, posizione, modalità, salute, fame, XP, effetti e flag di volo/invulnerabilità in `plugins/DieOfDeath/recovery/<UUID>.yml`. Ripristina lo stato all'uscita e alla disattivazione; dopo un arresto imprevisto tenta il recupero al successivo ingresso. Il backup resta sul disco se il giocatore deve ancora rinascere o il mondo originale non è caricato. Non cancellare `recovery/` mentre ci sono ripristini pendenti.

I partecipanti usano il combattimento del minigioco: armatura vanilla, critici, rigenerazione naturale e attacchi normali dei civili non determinano il danno. Fame, spostamento degli oggetti, raccolta, blocchi e interazioni normali sono bloccati mentre si è in coda. I danni ambientali vengono gestiti dal minigioco. Plugin che cambiano inventari, teletrasporti o combattimento possono richiedere un'integrazione.

## Compilazione e verifiche

Con un **JDK 21 completo** e accesso ai repository Maven:

```bash
./gradlew build
```

I risultati sono `build/libs/DieOfDeath-1.1.1.jar` e `build/resource-pack/DieOfDeath-Pack-1.1.1.zip`. Le dipendenze Paper sono `compileOnly`: sono fornite dal server, non richiedono altri plugin. MockBukkit è usato esclusivamente dai test. La build richiede anche Python 3 per validare il pack, senza pacchetti Python aggiuntivi.

```bash
./gradlew coreTest smokeTest
# Solo regole dei round, senza download:
bash scripts/test-core.sh
```

I test includono selezione Evilness e parità, timer, abbandoni, annullamenti del draft, Last Man Standing, cooldown, modalità con più killer, avvio Paper simulato, consegna degli oggetti, proprietà degli oggetti, asset selezionati, hash dello ZIP, stati del download e ripristino dell'inventario. Il test MockBukkit modella un pavimento piatto perché la libreria non implementa `Block.isPassable`. La versione 4.116.3 di MockBukkit perde CustomModelDataComponent nel clone di ItemMeta: i test controllano il componente prima di quel clone e la chiave persistente di aspetto dopo il clone.

Le verifiche automatiche non sostituiscono una partita con client reali: mira, collisioni, sensazione del movimento, anti-cheat e bilanciamento vanno provati sul server.

## Aggiungere game mode

Il motore puro Java si trova in `dev.dieofdeath.core`. I game mode implementano `GameMode` e possono cambiare numero di killer, durata, tempo aggiunto alle eliminazioni, Last Man Standing e consumo di Evilness. Ricevono snapshot immutabili ai callback di inizio, eliminazione e fine. L'adattatore Paper gestisce già più killer.

Da un altro plugin che dichiara `depend: [DieOfDeath]`, registra sul thread principale:

```java
DieOfDeathPlugin dod = (DieOfDeathPlugin)
    getServer().getPluginManager().getPlugin("DieOfDeath");
dod.registerGameMode(new GameMode() {
    public String id() { return "double_trouble"; }
    public int killerCount(int players) { return players >= 3 ? 2 : 1; }
    public int durationSeconds(int configured) { return 240; }
    public boolean resetKillerEvilness() { return false; }
});
```

Poi `/dod mode double_trouble`, oppure `round.default-mode: double_trouble` per il prossimo avvio. Il callback `onStart` del motore precede l'equipaggiamento Paper: per effetti sul mondo o sugli equipaggiamenti, pianifica l'azione al tick successivo. Per modalità con obiettivi completamente diversi, estendi `RoundEngine` e i suoi test; l'API attuale mantiene le condizioni di vittoria killer/civili.

## Riferimenti delle meccaniche

Riferimenti consultati per le meccaniche classiche: [abilità civili](https://die-of-death.fandom.com/wiki/Abilities), [killer ed Evilness](https://die-of-death.fandom.com/wiki/Killers), [Pursuer](https://die-of-death.fandom.com/wiki/Pursuer), [Badware](https://die-of-death.fandom.com/wiki/Badware), [Artful](https://die-of-death.fandom.com/wiki/Artful), [Killdroid](https://die-of-death.fandom.com/wiki/Killdroid), [Harken](https://die-of-death.fandom.com/wiki/Harken). Configurazione tecnica: [documentazione ufficiale Paper](https://docs.papermc.io/paper/dev/project-setup/). Il codice del plugin è un'implementazione originale delle meccaniche adattate.
