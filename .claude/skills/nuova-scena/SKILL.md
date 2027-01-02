---
name: nuova-scena
description: Crea e salva sull'AE-20 una nuova scena da suonare con AeroHarm, con canale, parti, S1/S2, fiato e morso già impostati nella scena. Usala quando Nic vuole creare, preparare, controllare o salvare una scena dell'Aerophone per l'app. Non modifica mai le impostazioni di sistema dello strumento.
---

# Nuova scena dell'AE-20 per AeroHarm

Nic sceglie il suono; Claude prepara tutto il resto. Nic non apre menu e non
controlla impostazioni: tocca solo lo switch fisico `[MIDI CONTROL]`.

## Regole

- **Mai scrivere impostazioni di sistema** (indirizzi `00 …`), con nessuno
  strumento, neanche per correggere un avviso. Scrivere solo con `scena`, che
  rifiuta quegli indirizzi. Non usare `sysex scrivi` in questa skill.
- Se `scena stato` segnala un valore di sistema sbagliato, riferirlo a Nic
  dicendo cosa comporta mentre suona, e fermarsi lì: decide Nic.
- Le scene nuove vanno **sempre nel banco 3**, nella prima posizione vuota. La
  sceglie `scena salva`.
- **Mai sovrascrivere** una scena esistente. Il programma non ha un'opzione per
  farlo: non aggirarlo con altri strumenti (`copia`, `sysex scrivi`).
- **Mai cercare scene per nome**: più scene hanno lo stesso nome. Una scena si
  indica solo con banco e posizione. Quella delle prove è banco 3, posizione 1.
- Suono e nome li decide Nic. Fare una domanda alla volta.

## Passi

L'AE-20 è collegato al Mac via USB. Dalla radice del repository, compilare in
una cartella temporanea:

```bash
swiftc -O harmonizer/mac/scena.swift -o "$TMPDIR/scena"
```

1. **Suono.** Chiedere a Nic di richiamare sullo strumento la scena da cui
   partire. `scena stato` mostra il nome della scena in uso e cosa va corretto:
   confermare con Nic che sia quella giusta. Se Nic lascia scegliere a Claude,
   prendere un preset da `AE-20_Scene_List_multi05_W.pdf` e dire quale.
   Le voci di armonia suonano come la melodia se si usa `scena voci` al posto di
   `scena prepara`: nelle scene Roland le parti spente hanno un altro suono.
2. **Nome.** Chiedere a Nic il nome (al massimo 16 caratteri, senza accenti).
   `scena libera` dice in quale posizione del banco 3 finirà la scena.
3. **Simulare**, senza scrivere sullo strumento:
   `scena --simula prepara + nome <nome> + salva`
4. **Scrivere**: `scena prepara`, `scena nome <nome>`, `scena salva`.
   Nic non deve cambiare scena sullo strumento durante questi tre comandi.
5. **Far suonare.** Dire a Nic la posizione stampata da `salva`. Nic richiama
   la scena da lì, poi spegne e riaccende
   `[MIDI CONTROL]`: prima di quel passaggio `Tx Channel` non ha effetto.
6. **Documentare** in `AeroHarm_Continuazione.md` §3.5: nome, banco, posizione,
   scena di partenza, data. Commit e push su `main`.

`salva` rilegge tutta la scena e confronta; `prepara`, `nome` e `salva`
controllano che il sistema sia identico prima e dopo. Se un comando stampa
`ERRORE`, fermarsi e riferirlo.

## Cosa imposta `prepara`

L'elenco vero è `richiesti` in `harmonizer/mac/scena.swift`.

| Parametro della scena | Valore | Perché |
|---|---|---|
| `Tx Channel` | 16 | le note suonate non fanno scattare le parti 1–5 |
| trasposizione e ottava della scena | 0 | i fiati Roland traspongono, l'app usa note reali |
| parte 1 | accesa, tuning 0 | melodia |
| parti 2–5 | accese, tuning 0, Mono, Legato On, Unison Off | voci; come nella scena 101 |
| S1 / S2, uscita MIDI | CC86 / CC87, Momentary 0–127 | armonia accesa o spenta / riallineamento |
| fiato, uscita MIDI | CC11 e CC2 | senza CC2 l'AE-20 non suona |
| morso, uscita MIDI | Bend Down / Up | intonazione |

## Limiti da dire a Nic quando contano

- `Asgn Src` è un'impostazione di sistema. Dal 02/01/2027 `Asgn Src S1/S2` è su
  Scene: S1 e S2 valgono come scritti nella scena. Fiato e morso sono su System.
  `scena stato` controlla il valore che vale davvero.
- `MIDI Ctrl Sound`, `MIDI Ctrl PC/BS`, `MIDI Speed` e `Hold Mode` sono di
  sistema: non si possono salvare in una scena.
- Con le parti 2–5 accese, la scena suonata **senza** `[MIDI CONTROL]` può
  suonare diversa da quella di partenza: le parti prima spente ora sono accese.
- `Legato Retrigger Interval` sta nel timbro, non nella scena: non viene letto
  né impostato.
- Una scena utente resta dopo lo spegnimento solo se scritta **intera**, come fa
  `salva`. Scrivere singoli valori in una scena utente non basta: si perdono.
- Con `prepara` i timbri e i volumi delle parti restano quelli della scena di
  partenza; con `voci` le parti 2–4 prendono quelli della parte 1.
