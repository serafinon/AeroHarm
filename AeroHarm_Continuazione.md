# AeroHarm — come continuare

Guida di consegna. Serve a chiudere le questioni rimaste aperte quando
l'Aerophone AE-20 sarà disponibile. È autosufficiente: chi la legge non ha
bisogno della cronologia del progetto, ma deve avere accanto
`AeroHarm_Documentazione.md` per il contesto tecnico.

---

## 1. Stato

**Funziona ed è verificato senza strumento**: il motore di armonia (gradi non
semitoni, scala scelta per accordo, grafia sul circolo delle quinte), il
tracciamento voci, le macchine a stati, l'app Android completa — carosello,
selettore circolare, editor progressione, scaletta con richiamo scena, servizio
in primo piano, procedura guidata.

**Prima prova con lo strumento: 27/11/2026**, con l'AE-20 collegato via USB al
Mac e non al telefono. Il Mac ha mandato all'AE-20 gli stessi messaggi della
procedura guidata con gli script di `harmonizer/mac/` (§2.1), e Nic ha detto a
ogni passo cosa sentiva. L'app sul telefono con lo strumento collegato non è
ancora stata provata. Gli esiti sono in §4.0; sotto ogni test di §4 c'è la
riga «Esito 27/11/2026».

Progetto: `~/Downloads/aerofoni/harmonizer/` — APK pronto in `AeroHarm.apk`
Documentazione: `~/Downloads/aerofoni/AeroHarm_Documentazione.md`
Manuali Roland: `~/Downloads/aerofoni/*.pdf`

---

## 2. Ambiente

```bash
# build
cd ~/Downloads/aerofoni/harmonizer/android
export ANDROID_HOME=~/Library/Android/sdk
export JAVA_HOME=$(/usr/libexec/java_home)
gradle :app:assembleDebug

# installa (sostituire l'ID del dispositivo con quello di `adb devices`)
ADB=~/Library/Android/sdk/platform-tools/adb
$ADB install -r app/build/outputs/apk/debug/app-debug.apk
$ADB shell am start -n harmonizer.app/.MainActivity

# log
$ADB logcat | grep -i harmonizer

# schermata
$ADB shell screencap -p /sdcard/s.png && $ADB pull /sdcard/s.png /tmp/s.png
```

Verifica del core **senza Android e senza strumento** (utile dopo ogni modifica
alla logica musicale):

```bash
cd ~/Downloads/aerofoni/harmonizer
K="/Applications/Android Studio.app/Contents/plugins/Kotlin/kotlinc"
java -cp "$K/lib/kotlin-compiler.jar" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -nowarn -d out core/src/Harmony.kt core/src/Scales.kt core/src/DemoScale.kt
java -cp "out:$K/lib/kotlin-stdlib.jar" harmonizer.core.DemoScaleKt
```

Altri banchi: `DemoKt` (verifiche musicali), `DemoEstraneeKt` (note fuori scala),
`BenchKt` (costo per nota).

Banco degli **effetti** — armonizzatore a più voci, arpeggiatore e voicer
(doc §14, §15). Serve anche `Fx.kt`, `Voicing.kt`, `Runtime.kt` e
`Harmonizer.kt`, che di Android non sanno nulla:

```bash
cd ~/Downloads/aerofoni/harmonizer
K="/Applications/Android Studio.app/Contents/plugins/Kotlin/kotlinc"
java -cp "$K/lib/kotlin-compiler.jar" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -nowarn -d outfx core/src/Harmony.kt core/src/Scales.kt core/src/DemoFx.kt \
  android/app/src/main/java/harmonizer/app/Fx.kt \
  android/app/src/main/java/harmonizer/app/Voicing.kt \
  android/app/src/main/java/harmonizer/app/Runtime.kt \
  android/app/src/main/java/harmonizer/app/Harmonizer.kt
java -cp "outfx:$K/lib/kotlin-stdlib.jar" harmonizer.app.DemoFxKt
```

### 2.1 Prove dal Mac, con l'AE-20 collegato via USB

Con l'AE-20 collegato al Mac, CoreMIDI vede le porte `AE-20 MIDI IN1` (verso
lo strumento) e `AE-20 MIDI OUT1` (dallo strumento). Gli script in
`harmonizer/mac/` usano quelle due porte, che sono le stesse che apre l'app
(porta 0). Si compilano con `swiftc`, senza dipendenze:

```bash
cd harmonizer/mac
for f in prova ascolta sysex copia cc; do swiftc -O $f.swift -o $f; done
```

| Script | Cosa fa |
|---|---|
| `prova <prova>` | Manda all'AE-20 i messaggi di una prova della procedura guidata: `nota <ch> [cc val]`, `uno <ch>`, `canali`, `legato`, `poly`, `accordo`, `voicing`, `scala`, `mono`, `panic`. Prima delle note manda CC11 e CC2 a 100, perché senza CC2 il motore non suona (test 2). |
| `ascolta <secondi>` | Stampa cosa trasmette l'AE-20 mentre lo si suona, e alla fine un riepilogo per tipo di messaggio e canale. Serve a vedere su quale canale trasmette e quali CC manda. |
| `sysex leggi <a b c d> <size>` | Legge un parametro dello strumento con un RQ1 Roland (device ID `10`, model ID `00 00 00 7D`) e stampa il DT1 di risposta. Indirizzi in `AE-30_AE-20_MIDI_imple_eng06_W.pdf`, §3 «Parameter Address Map». |
| `sysex scrivi <a b c d> <valori>` | Scrive un parametro con un DT1. Scritto nella scena in uso (`01 00 …`), non cambia la scena salvata. |
| `copia <hi> <lo> [verifica]` | Copia la scena in uso nella scena utente all'indirizzo `<hi> <lo> 00 00`, blocco per blocco (56 blocchi, 3317 byte). Con `verifica` non scrive: rilegge le due scene e conta le differenze. |
| `cc <ch> <cc> <valore>` | Manda un solo Control Change. |
| `scena <comando>` | Prepara e salva una scena per l'app, senza toccare il sistema (§3.5). |

Indirizzo di una scena utente: scena n (1–600) → `40 + (n−1)/128`, `(n−1) mod 128`.
Esempio: la scena utente 101 (banco 03, posizione 1) sta a `40 64 00 00`.

⚠️ `core/src/` e `android/app/src/main/java/harmonizer/core/` sono **due copie**
dello stesso modulo. Modificando l'una, riallineare l'altra.

---

## 3. Preparazione dello strumento

Da fare **prima** dei test, seguendo §10 della documentazione. In sintesi:
`MIDI CONTROL` on · `Tx Channel` 16 · `MIDI Speed` 1 · `Hold Mode` Off ·
`Breath_1` → CC11 · `Breath_2` → CC2 · `BiteDn_1`/`BiteUp_1` → Bend Down/Up ·
`S1_1` → CC86 Momentary 0/127 · `S2_1` → CC87 Momentary 0/127.

Scena, con Aerophone Pro Editor: Part 1 melodia; Parti 2–3 (e 4) con
`PartSW` On, `Mono/Poly` **MONO**, `Legato Switch` **ON**, `Unison Switch`
**Off**, tuning a 0; sul tone delle parti di armonia
`Legato Retrigger Interval` **OFF**.

### 3.1 Quando un'impostazione diventa effettiva (verificato il 27/11/2026)

- **Un valore cambiato nel menu dello strumento vale solo dopo l'uscita dal
  menu.** Con `MIDI Ctrl Sound` su Off nel display ma il menu ancora aperto,
  l'AE-20 rispondeva via SysEx `On` (`00 00 00 05` = `01`). Uscito dal menu,
  rispondeva `Off` (`00`).
- **`Tx Channel` non è nel menu dello strumento.** È un parametro della scena,
  blocco «MIDI Control Mode», all'indirizzo `01 00 60 00` della scena in uso
  (valore 0–15 = canale 1–16). La MIDI Implementation ha anche un blocco
  `01 00 61 00` con lo stesso campo, senza dire a cosa serva: il 27/11 sono
  stati scritti tutti e due a `0F`.
- **`Tx Channel` vale solo dopo aver spento e riacceso lo switch
  `[MIDI CONTROL]`.** Dopo la scrittura via SysEx l'AE-20 trasmetteva ancora
  sul canale 1; dopo off e on dello switch trasmetteva sul canale 16.
- Con lo stesso passaggio (switch off e on) anche `MIDI Ctrl Sound = Off` ha
  spento il suono dello strumento suonato a fiato. Prima del passaggio lo
  strumento suonava a fiato con `MIDI Ctrl Sound` Off letto via SysEx.

### 3.2 La scena preparata: scena utente 101 (banco 03, posizione 1)

Il 27/11/2026, su decisione di Nic, il Mac ha salvato nella scena utente 101
(banco 03, posizione 1, prima vuota: «INIT SCENE») la scena «Taking Lead» con
queste modifiche, scritte via SysEx:

| Parametro | Parti | Valore |
|---|---|---|
| `Tx Channel` (blocchi MIDI Control Mode 01 e 02) | — | 16 |
| `Part Switch` | 2, 3, 4, 5 | On (prima Off) |
| `Mono/Poly` | 2, 3, 4, 5 | Mono (prima «Tone») |
| `Legato Switch` | 2, 3, 4, 5 | On |
| `Unison Switch` | 2, 3, 4, 5 | Off |

Il timbro delle parti 2–5 non è stato scelto: è quello che la scena aveva.
`Legato Retrigger Interval` dei timbri non è stato letto né impostato. La
rilettura della scena utente 101 dà 0 differenze rispetto alla scena scritta,
e Nic l'ha richiamata dallo strumento. **Verificato il 02/01/2027**: la
scena resta salvata dopo lo spegnimento, **ma solo se la si scrive intera**. Due
blocchi scritti da soli nella scena utente (S1 e S2) si rileggevano giusti, e
dopo lo spegnimento erano tornati ai valori di prima; riscritta la scena intera
con `copia`, dopo un altro spegnimento c'erano ancora (0 differenze). Quindi una
scena utente si cambia così: si corregge la scena in uso, poi la si copia tutta.

### 3.3 Nic tocca solo lo switch `[MIDI CONTROL]` (decisione del 02/01/2027)

**Decisione di Nic, 02/01/2027:** Nic non controlla e non cambia impostazioni
nei menu. La scena va preparata con tutto quello che serve; l'unico comando
che Nic tocca è lo switch fisico `[MIDI CONTROL]`.

Non tutto sta nella scena: la MIDI Implementation mette alcuni parametri nel
blocco di sistema, uguale per tutte le scene. Quei valori non si toccano senza
una richiesta di Nic. Letti dall'AE-20 il 02/01/2027:

| Parametro | Indirizzo | Dove sta | Valore |
|---|---|---|---|
| `MIDI Ctrl Sound` | `00 00 00 05` | sistema | Off, già così |
| `MIDI Ctrl PC` / `MIDI Ctrl BS` | `00 00 01 03` / `04` | sistema | Off, già così |
| `MIDI Speed` / `Hold Mode` | `00 00 00 52` / `53` | sistema | 1 / Off, già così |
| fiato, uscita MIDI | `00 00 1E 00` | sistema e scena | CC11 e CC2, già così |
| morso, uscita MIDI | `00 00 20 00` / `21 00` | sistema | Bend Down / Up, già così |
| S1, S2, uscita MIDI | `00 00 14 00` / `15 00` | sistema | Off (decisione sotto) |
| S1, S2, uscita MIDI | `13 00` / `14 00` della scena | scena 101 | erano CC80 e CC81, Latch; **scritti CC86 e CC87**, Momentary |

**Decisione di Nic, 02/01/2027:** S1 e S2 si impostano nelle scene create dalla
skill, non nel sistema. Per questo `Asgn Src S1/S2` (sistema, `00 00 00 7A`) è
stato portato da System a **Scene**, con il sì di Nic: confrontando 764 byte di
sistema prima e dopo, è cambiato solo quello, e resta anche dopo lo spegnimento. S1 e S2, uscita MIDI di sistema,
restano Off. Effetto sulle altre scene: anche lì S1 e S2 seguono la scena.

`Asgn Src Breath` e `Bite` restano su System, dove i valori sono già giusti.

Verificato il 02/01/2027: premendo S1 l'AE-20 trasmette CC86 (127, poi 0) e
premendo S2 CC87, sul canale 16.

### 3.4 Il motore dell'app sul Mac, senza telefono

Telefono e Mac non possono stare collegati insieme all'AE-20.
`harmonizer/mac/DalVivo.kt` fa girare sul Mac il motore vero dell'app collegato
allo strumento e registra tutti i messaggi. Non prova USB di Android,
interfaccia, rotazione e latenza.

`DalVivo.kt` passa dal programma `ponte.swift`: con il MIDI di Java il Mac a un
certo punto non riceveva più nulla dall'AE-20, causa non trovata.

Esiti del 02/01/2027, scena banco 3 posizione 1, `MIDI Ctrl Sound` Off:

| Prova | Esito |
|---|---|
| melodia più una voce | Nic le sente entrambe, e il volume segue il fiato; 49 note accese e 49 spente, nessuna appesa |
| quattro voci | Nic sente l'accordo pieno; nessuna nota appesa |
| voicer a otto voci | Nic sente restare tutte le voci; otto voci più la melodia, sulle parti 1–4 |
| richiamo di scena | Bank Select e Program Change funzionano sul canale 1. Richiamare la scena già in uso non la ricarica |
| Mono/Poly dopo il richiamo | **difetto trovato e corretto**: l'AE-20 ignora un `CC127` attaccato al Program Change, quindi la quarta voce si perdeva. Con 20 ms di attesa lo prende, rientrando da cinque scene diverse. L'app ora aspetta 150 ms (`ATTESA_SCENA_MS`) |
| S1 | l'armonia sparisce e ritorna; la melodia resta |
| S2 tenuto premuto | la progressione si ferma; la melodia e l'armonia suonano ancora |
| S2 | la progressione parte dalla battuta 1 e l'armonia di una nota tenuta cambia con l'accordo (maggiore / minore). Con la progressione predefinita, tutta in Do maggiore, il cambio non si sente |
| parte spenta | `CC127` a una parte spenta non ha effetto: le scene per l'app devono avere le parti accese |

**App sul telefono collegata all'AE-20, 02/01/2027** (POCO X6 Pro). L'adattatore
USB va **dal lato del telefono**: dall'altro lato il telefono non vede l'AE-20.
Nic sente melodia e armonia, nessun ritardo fastidioso, e il suono continua
girando il telefono a testa in giù. Difetti trovati e corretti:

- **Cavo staccato**: l'app restava «collegata», muta e senza il pulsante
  «collega». Ora `MidiEngine` ascolta `DeviceCallback`, spegne le note e si
  ricollega da sola quando torna lo stesso strumento. Provato da Nic.
- **Collegamento automatico** (richiesta di Nic, 02/01/2027): l'app si collega da
  sola all'AE-20, sia se lo si attacca ad app aperta sia se è già attaccato
  all'avvio. «collega» resta come riserva e per altri strumenti MIDI.
  Nic ha visto il collegamento automatico attaccando l'AE-20.
- **Copie dell'app**: ogni attacco del cavo apriva un'altra `MainActivity` (ne
  erano vive tre). Ora `launchMode="singleTask"`; dopo la correzione una sola.
- **S1 dallo strumento**: l'armonia si spegneva ma il pulsante FX restava
  acceso. Ora il pulsante segue lo stato del motore.
- **S2 dallo strumento**: sullo schermo non si vedeva niente. Ora BATT. 1 si
  accende finché S2 è premuto. Nic ha visto reagire tutti e due i pulsanti.

Anche il richiamo di scena dalla scaletta funziona: toccando un brano con la
scena `U03-01` il timbro passa a «Taking Lead».

**Scollegamenti col voicing a molte voci: è il contatto del connettore.** Nic
vedeva l'AE-20 scollegarsi con molte voci e note basse. Dal Mac, close e spread
a otto voci con note basse: nessuno scollegamento. Dal telefono appoggiato e non
toccato, spread a otto voci: nessuno. Dal telefono, senza suonare, muovendo
piano il connettore: si scollega. Serve un adattatore USB più stabile.

**L'arpeggiatore suona solo a progressione avviata** (BATT. 1 o S2): Nic ha
confermato il 02/01/2027 che va bene così.

**Volume, lasciato così per decisione di Nic (02/01/2027).** Con «Taking Lead» e
il modo «movimento minimo» Nic sente la sua nota più bassa delle voci; negli
altri modi no. Causa non trovata: con le impostazioni predefinite i modi danno
alle voci lo stesso volume e quasi gli stessi unisoni. Non sono state lette le
impostazioni dell'armonizzatore sul telefono di Nic.

**Trasposizione.** Gli accordi dell'app valgono in note reali. Durante le prove
l'AE-20 aveva `System Transpose` +3 (`00 00 00 77` = `43`) e il Do di Nic usciva
Mi bemolle. Il 02/01/2027 Nic dice di aver cambiato l'accordatura e che il suo Do
non suona più Mi bemolle: l'app non va adattata. Riletto dal
Mac: `40`, cioè 0.

### 3.5 Nuove scene: la skill `nuova-scena`

**Decisione di Nic, 02/01/2027:** le impostazioni che servono all'app valgono
per tutte le scene che verranno create; le crea una skill, che **non tocca le
impostazioni di sistema** dell'AE-20.

**Decisioni di Nic, 02/01/2027:** le scene nuove vanno nel **banco 3**, senza
mai sovrascrivere scene esistenti. Nessuna ricerca per nome: più scene hanno lo
stesso nome, quindi una scena si indica con banco e posizione.

La skill è `.claude/skills/nuova-scena/SKILL.md` e usa `harmonizer/mac/scena.swift`
(`stato`, `elenco`, `libera`, `prepara`, `voci`, `nome`, `salva`, con `--simula` per provare senza
scrivere). Il programma rifiuta ogni scrittura fuori dalla scena in uso e dalle
scene utente. `salva` usa la prima posizione vuota del banco 3, cioè una che si chiama
«INIT SCENE» e ha lo stesso contenuto di un'altra «INIT SCENE» del banco. Il
programma confronta 1404 byte di sistema prima e dopo ogni scrittura.

Provato il 02/01/2027 in simulazione, leggendo dall'AE-20 la scena preset 200
«Pipa Tremolo»: 16 valori corretti su 26, salvataggio simulato e riletto
identico. Lo stesso giorno la skill ha scritto la prima scena vera (sotto).

`scena voci` dà alle parti 2–4 suono, EQ ed effetto della parte 1: nelle scene
Roland le parti spente hanno un suono diverso, e le voci non somiglierebbero
alla melodia. La parte 5 non accetta un altro tipo di effetto (scritto, si
rilegge quello di prima) e l'app non la usa. Dopo un cambio di suono l'AE-20 può
rimettere Mono/Poly e Legato della parte: `prepara` riscrive e rilegge dopo una
pausa.

Scene create:

| Banco, posizione | Nome | Partenza | Data |
|---|---|---|---|
| 3, 1 | Taking Lead | «Taking Lead», prima della skill (§3.2) | 27/11/2026 |
| 3, 2 | SimpleSquare App | preset P02, 14 «Simple Square MT», con `scena voci` | 02/01/2027 |
| 3, 3 | Sine Lead App | preset P02, 9 «Sine Lead KI», con `scena voci` | 02/01/2027 |
| 3, 4 | Warm Saw App | preset P02, 33 «Warm Saw Lead», con `scena voci` | 02/01/2027 |
| 3, 5 | Soft Lead App | preset P02, 3 «B Soft Lead», con `scena voci` | 02/01/2027 |
| 3, 6 | Flute App | preset P05, 16 «Flute», con `scena voci` | 02/01/2027 |
| 3, 7 | Clarinet App | preset P05, 23 «Clarinet», con `scena voci` | 02/01/2027 |
| 3, 8 | Trumpet App | preset P06, 1 «Trumpet», con `scena voci` | 02/01/2027 |
| 3, 9 | Biggie Brass App | preset P06, 10 «Biggie Brass», con `scena voci` | 02/01/2027 |
| 3, 10 | Mute Trumpet App | preset P06, 4 «Mute Trumpet 2», con `scena voci` | 02/01/2027 |

`prepara` mette a zero anche trasposizione e ottava della scena: i fiati Roland
traspongono (Clarinet e Trumpet −2), e l'app ragiona in note reali.

### 3.6 La scaletta di prova (02/01/2027)

Su richiesta di Nic: brani jazz e funk, ognuno legato a una scena del banco 3.
Suoni estratti a sorte fra synth semplici e fiati, più la tromba con sordina
chiesta da Nic. Stanno nelle preferenze del telefono di Nic, non nell'app.

| Brano | Battute | BPM | Scena |
|---|---|---|---|
| The Chicken | 16 | 104 | U03-09 Biggie Brass App |
| Chameleon | 2 | 98 | U03-04 Warm Saw App |
| Cantaloupe Island | 16 | 115 | U03-08 Trumpet App |
| Watermelon Man | 16 | 130 | U03-05 Soft Lead App |
| Song for My Father | 24 | 127 | U03-07 Clarinet App |
| So What | 32 | 136 | U03-10 Mute Trumpet App |
| Autumn Leaves | 32 | 112 | U03-10 Mute Trumpet App |
| Blue Bossa | 16 | 162 | U03-06 Flute App |
| Maiden Voyage | 32 | 120 | U03-03 Sine Lead App |

Accordi presi battuta per battuta da pagine pubbliche (guitarcomposerstoolbox.com;
per The Chicken premierguitar.com e jazz-guitar-licks.com, che concordano). La
scala su ogni accordo l'ha scelta Claude. I BPM vengono da analisi di incisioni,
con fonti non sempre concordi; quello di Maiden Voyage (120) non ha fonte.
L'effetto è quello predefinito: armonizzatore a una voce.

**Nome della scena in scaletta** (richiesta di Nic): `U03-01 (Taking Lead)`. I nomi
dei 290 preset stanno in `NomiPreset.kt`; quelli delle scene utente l'app li
chiede all'AE-20 via SysEx (`NomiScene.kt`) quando si collega e mentre si sceglie
la scena, e li ricorda anche a strumento staccato.
Provato da Nic con l'AE-20: toccando The Chicken parte il suono Biggie Brass, e
`U01-07`, mai letto prima dall'app, compare col suo nome.

---

## 4. I test e cosa fare di ogni esito

Il pulsante `test` è nascosto (decisione di Nic, 02/01/2027): per rifare le prove
mettere `MOSTRA_TEST = true` in `MainActivity.kt`. Aprire l'app, `test` → `avvia`. Sette domande sì/no. Sotto, per ciascuna, cosa
cambiare nel codice a seconda della risposta.

### 4.0 Esiti delle prove del 27/11/2026

Prove fatte dal Mac (§2.1) sulla scena utente 101 (§3.2), con prova e
contro-prova dove indicato.

| Test | Esito | Prova e contro-prova |
|---|---|---|
| 1 — `MIDI Ctrl Sound` | Con **Off** effettivo (§3.1) l'AE-20 suonato a fiato è muto, e le note mandate dal Mac sul canale 1 si sentono. **"Off" è un local off: topologia §3 della documentazione valida.** | Off letto via SysEx (`00`); a fiato muto; nota dal Mac udita. |
| 2 — espressione | Il motore suona una nota ricevuta via MIDI **solo se preceduta da CC2**. Nota nuda: no. Con CC11 = 100: no. Con CC2 = 100: sì. | Tre prove con `MIDI Ctrl Sound` On. |
| 3 — canali e parti | I canali **1, 2, 3, 4** suonano, il **canale 5 no**. Il canale 3 suona la parte 3. | Parte 3 spenta via SysEx: il canale 3 tace; riaccesa: suona. Le parti 2 e 5 hanno gli stessi parametri (99 byte letti via SysEx): il silenzio del canale 5 non dipende dalla parte 5. La corrispondenza canale *n* → parte *n* è verificata solo per la parte 3. |
| 4 — legato | **Sì** (02/01/2027): con `Legato Switch` On l'armonia di una nota tenuta cambia nota senza riattaccare. | Suono di clavicembalo (preset P09, 14) sulle parti 1–4, accordo che alterna maggiore e minore. Legato On: Nic non risente il pizzico; Off, sola differenza: lo risente. Con «Taking Lead» e con l'onda quadra la differenza non si sente. |
| 5 — polifonia su una parte | `CC127` mette la parte in poly: quattro note insieme sulla parte 2 si sentono. **`CC126` rimette la parte in mono solo con valore 1; con valore 0 l'AE-20 lo ignora.** | Il parametro `Mono/Poly` della parte 2 (`01 00 31 24`) letto via SysEx dopo ogni messaggio, due volte: CC126=0 → resta `01` (Poly); CC126=1 → `00` (Mono); CC127 → `01`. A orecchio: con CC127 accordo, con CC126=1 una nota sola. |
| 6 — voci del voicer | **Sei** note sulle parti 2–4, due per parte, suonano insieme. otto voci più la melodia provate il 02/01/2027. | Otto note insieme non si contano a orecchio: le note sono entrate una al secondo e nessuna è sparita. |

Il canale 5 non è stato provato oltre quanto
scritto sopra. Un indizio, **non verificato**: la Parameter Address Map ha
cinque «Scene Tone» per scena ma quattro «Temporary Tone PCM»
(`02 00 00 00` … `02 03 00 00`).

### Test 1 — `MIDI Ctrl Sound`, priorità massima

Decide l'intera architettura. **Farlo per primo.**

**1a**: con `MIDI Ctrl Sound = ON` la nota inviata dall'app si sente?
**1b**: con `MIDI Ctrl Sound = OFF` si sente **ancora**?

| Esito 1b | Significato | Azione |
|---|---|---|
| **sì** | "off" è un local off: il motore risponde ancora al MIDI in ingresso | Nessuna modifica. Topologia §3 valida, lasciare `MIDI Ctrl Sound = Off`. |
| **no** | il motore è muto del tutto | Serve la topologia alternativa: vedi §4.1. |

**Esito 27/11/2026: 1b = sì.** Nessuna modifica. Attenzione a §3.1: la prima
volta il test aveva dato esiti invertiti perché le impostazioni non erano
ancora effettive.

### 4.1 Se il test 1b fallisce

Occorre `MIDI Ctrl Sound = On`, il che comporta due problemi.

**Problema A — la melodia verrebbe raddoppiata.** Con il motore acceso la
melodia la suona già lo strumento. Va tolta la ri-emissione: in
`Harmonizer.kt`, funzioni `onNoteOn` e `onNoteOff`, rimuovere le righe
`out.noteOn(config.leadChannel, ...)` e `out.noteOff(config.leadChannel, ...)`.
Mettere la scelta dietro un flag `HarmConfig.reemitLead` invece di cancellarla.

**Problema B — le parti di armonia sono in layer**, quindi suonano anche la nota
che il musicista preme, non solo quelle iniettate. Due strade, entrambe da
valutare al banco:

- **Filtro per Key Range**. Su ciascuna parte di armonia impostare
  `Key Range` in una zona che il musicista non suona mai (p.es. `C0`–`B1`) e
  compensare con `Part Octave Shift`. L'app trasporta le note iniettate in
  quella zona e la parte le rialza. Limite: `Part Octave Shift` arriva a ±3
  ottave, quindi la zona utile è stretta — verificare che copra l'estensione
  che usi davvero.
- **Filtro per Velocity Range**. Iniettare le note di armonia con una velocity
  in una banda che il tonguing non produce mai, e impostare
  `Velocity Range` delle parti di armonia su quella banda. Più semplice, ma
  dipende da quali velocity genera davvero il tuo tonguing: guardarle prima nel
  monitor MIDI.

Se nessuna delle due regge, resta la topologia con motore acceso e melodia non
ri-emessa, accettando il flam fra melodia (immediata) e armonia (dal loop).
Misurarlo prima di scartarlo: potrebbe essere tollerabile.

### Test 2 — serve l'espressione?

**2**: nota nuda. **2b**: preceduta da `CC11 = 100`. **2c**: da `CC2 = 100`.

| Esito | Azione in `HarmConfig` (`Harmonizer.kt`) |
|---|---|
| suona già nuda | `initialExpression = 0` |
| suona con CC11 | `initialExpression = 100`, `mirrorCCs = intArrayOf(11, 2, 1)` |
| suona con CC2 | `initialExpression = 100`, `mirrorCCs = intArrayOf(2, 11, 1)` |
| non suona mai | non toccare il codice: rivedere canale e configurazione della parte, poi ripetere |

Se serve l'espressione, verificare anche che `emitHarmony` la invii **prima**
del note-on — lo fa già, ma il diradamento (`thinMs`) potrebbe sopprimerla se il
valore non è cambiato. In quel caso forzare l'invio al primo note-on di una
voce, bypassando `sendCcThinned`.

**Esito 27/11/2026: suona solo con CC2.** `initialExpression = 100` e
`mirrorCCs = intArrayOf(2, 11, 1)` erano gia' nel codice, ma non bastavano: il
fiato non arrivava al canale 1 della melodia, e il valore iniziale partiva come
CC11.

**Decisione, 29/12/2026.** Nic vuole che melodia e armonie suonino come definito
in origine e ha lasciato a Claude il modo. Corretto in `Harmonizer.kt`:
- `forwardCc` inoltra CC2, CC11 e CC1 anche al canale della melodia, senza
  scalarli e senza diradarli;
- `garantisciFiato` manda un CC2 prima della nota se il canale non ne ha ancora
  uno, per melodia, armonia, arpeggio e voicer. Non passa dal diradamento;
- dopo `panic`, che manda CC121, l'app considera azzerati i controller.

Verificato con `DemoFx`, che riproduce la regola dell'AE-20: prima della
correzione la melodia risultava muta, dopo non c'e' nessuna nota muta. **Non
ancora verificato con lo strumento.**

La procedura guidata è corretta dal 29/12/2026: le prove mandano CC2 prima delle
note (doc §11).

### Test 3 — mappa canali e parti

Lo scan suona la stessa nota su ch1…ch4 (fino al 29/12/2026 anche ch5). Annotare quali rispondono e con quale
timbro.

Azione: aggiornare in `HarmConfig` il campo `leadChannel` e il `channel` di
ciascun `VoiceConfig`. Se rispondono meno di quattro parti melodiche, ridurre il
numero di voci.

**Esito 27/11/2026: rispondono i canali 1–4, il canale 5 no.** Restano tre
parti di armonia (canali 2, 3, 4).

**Decisione di Nic, 29/12/2026: l'armonizzatore resta a quattro voci su tre
parti.** La quarta voce sta sul canale 2 insieme alla prima; solo in quel caso
l'app mette la parte 2 in poly, e lì i cambi di accordo riattaccano la nota
invece di legarla. Il voicer distribuisce le sue voci sui canali 2–4
(`PARTI_ARMONIA = 3`). Verificato con `DemoFx`, **non ancora con lo strumento**.

### Test 4 — legato senza retrigger

Due note sovrapposte sulla parte di armonia: si sente un nuovo attacco?

| Esito | Azione |
|---|---|
| **no**, cambia solo l'intonazione | Nessuna modifica: `Harmonizer.tick()` già manda la nuova nota prima del note-off. |
| **sì**, riattacca | Implementare la via a pitch bend: §4.2. |

**Esito 02/01/2027: sì.** Con `Legato Switch` On il cambio di nota non riattacca;
con Off riattacca (§4.0). La scena deve avere `Legato Switch` On sulle parti 2–4,
e la skill `nuova-scena` lo imposta.

### 4.2 Se il legato riattacca — implementare il bend

In `Harmonizer.kt`:

1. All'avvio, impostare il range di bend sui canali di armonia con
   `RPN 00 00`: inviare `cc(ch,101,0)`, `cc(ch,100,0)`, `cc(ch,6,N)`,
   `cc(ch,38,0)`, `cc(ch,101,127)`, `cc(ch,100,127)` con `N` = semitoni
   (2 basta: i movimenti fra accordi vicini stanno in uno o due semitoni).
2. Memorizzare l'ultimo pitch bend ricevuto dal morso in un campo
   `bendMorso` dentro `onPitchBend`, e smettere di inoltrarlo tale e quale ai
   canali di armonia.
3. In `tick()`, invece di `out.noteOn(neu)` + `out.noteOff(old)`, calcolare
   `offsetSemitoni = neu - notaBaseDellaVoce` e inviare
   `pitchBend(ch, 8192 + bendMorso + offsetSemitoni * 8192 / N)`.
4. `notaBaseDellaVoce` è la nota con cui la voce è entrata: va memorizzata nel
   `VoiceTracker` accanto alla nota corrente, perché il bend è relativo a
   quella.

Attenzione: il bend è **per canale**, quindi ogni voce deve stare su un canale
proprio. Se il test 3 ha mostrato meno canali disponibili del previsto, ridurre
le voci di conseguenza.

### Test 5 e 6 — polifonia e voicing (ora nel wizard)

Doc §15.5. Sono gli ultimi due passi della procedura guidata.

**Test 5**: l'app manda `CC127` sulla parte 2 e poi quattro note insieme.

| Esito | Significato | Azione |
|---|---|---|
| **sì** | la parte accetta la polifonia via CC | niente. Il voicer può superare le tre voci |
| **no** | la parte resta mono | controllare `Unison Switch` = Off (con ON forza il mono, doc §2.5). Se non basta, preparare la scena con `Mono/Poly` = POLY, oppure tenere il voicer a 3 voci — una per parte |

**Test 6**: otto note di voicing su ch2–ch4, distribuite come le
distribuisce l'effetto.

| Esito | Azione |
|---|---|
| **sì** | il massimo di 8 voci è utilizzabile |
| **no** | contare quante se ne sentono e abbassare il massimo nella vista effetti. Annotare il numero qui |

Alla fine il wizard rimette le parti nel Mono/Poly che serve al brano attivo.

**Esito 27/11/2026** (prove dal Mac, §4.0):
- Test 5 = **sì**: `CC127` mette una parte in poly, e una sola parte suona
  quattro note insieme.
- `CC126` rimette la parte in mono **solo con valore 1**: con valore 0 l'AE-20
  non cambia niente. Dal 29/12/2026 l'app manda il valore 1.
- Test 6: otto note insieme non si contano a orecchio. Sei note sulle parti
  2–4, due per parte, entrate una al secondo, suonano tutte insieme. otto voci più la melodia provate il 02/01/2027. Dal 29/12/2026 la prova distribuisce le otto note sui
  canali 2–4 (tre, tre e due).

### Test 7 — polifonia dell'armonizzatore (non nel wizard, da fare a mano)

Non documentata da Roland. Suonare tenendo più note con tutte le voci attive e
verificare a quante voci simultanee le note iniziano a essere tagliate. Impostare
`VoiceTracker(maxNotes, maxVoices)` in `Harmonizer.kt` di conseguenza.

Con la vista effetti il numero di voci si cambia dall'app (1–4), quindi la
taratura è immediata: alzare le voci finché qualcosa si taglia.

### Test 6 — arpeggiatore (non nel wizard, da fare a mano)

Doc §14.3. Tre cose che solo lo strumento può dire:

| Cosa | Come | Se va male |
|---|---|---|
| **il riattacco suona** | `fx` → `arpeggiator`, 1/8, `BATT. 1`, tenere una nota | se le note dell'arpeggio si legano senza attacco, allungare la pausa fra note-off e note-on: in `Harmonizer.tickArp` il note-off precede immediatamente il note-on, servirebbe qualche ms in mezzo — cioè anticipare lo spegnimento al tick prima |
| **fino a dove si può spingere** | salire di articolazione: 1/16, sestine, settimine, 1/32 | se compaiono note mangiate o timing sporco, il limite è quello: annotarlo. Prima di dare la colpa all'app, guardare i µs nella riga di stato |
| **il gate giusto** | provare 25%, 55%, 85% | col gate alto le code si sovrappongono e l'arpeggio impasta; col gate basso, con un tone a release lunga, non cambia niente |

Se il **timing è irregolare** e non è l'articolazione: il clock sta a 2 ms
(`Clock.kt`), quindi la colpa non è della risoluzione. Sospettare l'ottimizzazione
batteria (doc §9.3) e il trasporto USB.

---

## 5. Invarianti da non rompere

Sono vincoli derivati dai manuali o dal comportamento voluto. Chi tocca il codice
li deve conoscere.

1. **Mai trasmettere Active Sensing (`FEH`).** Se l'AE-20 lo riceve e poi passano
   più di 420 ms senza messaggi, esegue da solo All Sound Off, All Notes Off e
   Reset All Controllers. Se un framework lo invia d'ufficio, disattivarlo.
2. **Lo stop non deve fermare la melodia.** Con `MIDI Ctrl Sound = Off` la
   melodia esiste solo perché l'app la ri-emette: uno stop scritto come "smetti
   di trasmettere" lascia lo strumento muto. Vedi `Harmonizer.stopAll`.
3. **Il mute non deve toccare il transport.** La progressione continua a
   scorrere, così alla riaccensione l'armonia rientra sull'accordo giusto.
4. **La voice map ha slot separati per voce.** Il mute agisce sulle voci di
   armonia, la melodia resta. Senza, sulle linee legato restano note appese.
5. **I CC di controllo (86, 87) sono consumati, mai inoltrati.**
6. **Percorso caldo senza allocazioni**: `AllowedCache` precalcola gli insiemi,
   `VoiceTracker` usa array fissi, il buffer MIDI è preallocato. Non introdurre
   `HashMap`, liste o stringhe dentro `onNoteOn`/`onNoteOff`/`onControlChange`.
7. **Gesti riconosciuti solo sul fronte di salita**: in Momentary il rilascio
   manda anche il Release Value.
8. **La voce conserva il proprio grado alla riaccordatura**, e se la nota
   risultante è invariata non si invia nulla.
9. **Il voicer manda solo la differenza fra i due insiemi.** Una nota che c'era
   e c'è ancora non si riarticola, qualunque posizione occupi nel nuovo
   voicing. Confrontare posizione per posizione fa riattaccare quattro note per
   spostarne una: vedi doc §15.3.
10. **Nel voicer nessuna voce sta sopra o pari alla tua nota**, e due voci non
    stanno mai sulla stessa nota. La prima è la definizione di lead, la seconda
    è garantita dall'ordine strettamente discendente della DP — non da una
    deduplica dopo.
11. **L'arpeggio manda il note-off prima del note-on.** È l'unico modo di ottenere
   un riattacco con `Legato Retrigger Interval = OFF`, che all'armonia serve
   invece per spostarsi senza attaccare. Invertire l'ordine trasforma
   l'arpeggio in un glissando.
12. **Un effetto solo alla volta, tutti memorizzati.** Due catene in serie
    raddoppiano il lavoro sul percorso della nota; le configurazioni però
    stanno tutte nel brano, e cambiare effetto non ne perde nessuna.
13. **`CC126/127` si inviano solo quando una parte cambia stato**, non a ogni
    tocco, e solo sui canali 2–4. `CC126` va mandato con valore 1.
14. **Dopo il collegamento e dopo il richiamo di una scena si chiama
    `Harmonizer.riallineaStrumento`**: quello che l'app manda prima di essere
    collegata va perso, e la scena riporta il suo Mono/Poly. Dopo il
    richiamo serve una pausa: `rimandaPolifonia` va chiamata dopo
    `ATTESA_SCENA_MS` (§3.4).
15. **Due voci sulla stessa parte possono tenere la stessa nota**: si accende
    una volta e si spegne quando la lascia l'ultima (`accendiVoce`,
    `spegniVoce`).

---

## 6. Cosa resta da fare, oltre ai test

- `minDurationGate` e `breathGate` esistono in `HarmConfig` ma non hanno
  interfaccia: aggiungere due controlli in una schermata impostazioni.
- Nella vista effetti si configurano voci, modo e gradi; il **registro
  dell'armonizzatore** (`voiceLow`/`voiceHigh`, oggi 48–96) e i canali restano
  nel codice. Il voicer ha il suo registro nell'interfaccia.
- L'unico vincolo fra tipo e altri parametri è `TipoVoicing.vociMin`, e serve ai
  drop. Attenzione a non rimetterne altri per gusto: sono già stati tolti due
  volte. Un tetto alle voci vieta i raddoppi d'ottava, che sono musica
  legittima; un limite all'apertura vieta di spaziare un ordine di gradi che
  nessun altro tipo offre (doc §15.4).
- **I nomi dei tipi**: «shell stretto/largo» e «corale stretto/largo» si
  chiamano come una spaziatura ma differiscono per ordine dei gradi. Accanto a
  un parametro di apertura la coppia si legge male. Rinominarli per l'ordine
  toglierebbe l'ambiguità — è una decisione da prendere, non un bug.
- **Rootless auto**: alternare A e B scegliendo quella che si voice-leada
  meglio. Oggi la scelta è manuale, e con la lead sul grado alto la struttura è
  costretta un'ottava sotto (doc §15.6).
- Il voicer non ha ancora una prova a schermo sul telefono: compila e passa il
  banco su JVM, ma il pannello non è stato guardato.
- Nei modi non fissi ogni voce ha il proprio intervallo di gradi, quindi con
  fasce disgiunte non si incrociano. Se invece si sovrappongono di proposito,
  due voci possono capitare sullo stesso grado: ognuna decide da sé, non c'è
  una scelta coordinata.
- Il pulsante `test` è nascosto dal 02/01/2027 (`MOSTRA_TEST` in
  `MainActivity.kt`): con lui spariscono procedura guidata, monitor MIDI e panic.
- La scaletta non ha import/export: vive solo nelle preferenze del telefono.
- Nella striscia qualità del selettore, `triade` viene prima di `7`: in contesto
  jazz converrebbe l'ordine inverso (`ChordPicker.qualitaDisponibili`).
- Device Max for Live: non iniziato. Il core è già isolato, servirebbe solo il
  guscio `midiin`/`midiout`.

---

## 7. Se qualcosa non funziona

**Nessun dispositivo MIDI trovato**: verificare che il cavo USB-C sia dati e non
solo ricarica, che il telefono supporti USB OTG host, e che l'AE-20 sia acceso
con `USB Driver = Generic`.

**Note appese**: `panic` nella schermata test. Se ricorre, è quasi sempre la
voice map: controllare che ogni percorso che spegne una voce azzeri anche lo slot.

**Un'impostazione cambiata non ha effetto**: uscire dal menu dello strumento;
per `Tx Channel` e `MIDI Ctrl Sound` spegnere e riaccendere lo switch
`[MIDI CONTROL]` (§3.1). Il valore vero si legge dal Mac con `sysex leggi`.

**Nessun suono ma i messaggi arrivano**: quasi certamente il test 2 —
l'espressione. Provare a mano `initialExpression = 100`.

**Note doppie**: il motore interno è acceso mentre l'app ri-emette la melodia.
Vedi §4.1.

**L'app viene sospesa a metà pezzo**: escludere l'app dall'ottimizzazione
batteria nelle impostazioni di sistema e verificare che `HarmService` sia attivo
(notifica persistente presente).
