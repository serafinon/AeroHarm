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
- Mai sovrascrivere una scena senza il sì di Nic su **quel** nome e **quella**
  posizione. `--sovrascrivi` si usa solo dopo quel sì.
- Suono, nome e posizione li decide Nic. Fare una domanda alla volta.

## Passi

L'AE-20 è collegato al Mac via USB. Dalla radice del repository, compilare in
una cartella temporanea:

```bash
swiftc -O harmonizer/mac/scena.swift -o "$TMPDIR/scena"
```

1. **Suono.** Chiedere a Nic di richiamare sullo strumento la scena da cui
   partire. `scena stato` mostra il nome della scena in uso e cosa va corretto:
   confermare con Nic che sia quella giusta.
2. **Nome e posizione.** `scena elenco <banco>` mostra le posizioni libere
   («INIT SCENE»). Chiedere a Nic il nome (al massimo 16 caratteri, senza
   accenti) e la posizione.
3. **Simulare**, senza scrivere sullo strumento:
   `scena --simula prepara + nome <nome> + salva <banco> <pos>`
4. **Scrivere**: `scena prepara`, `scena nome <nome>`, `scena salva <banco> <pos>`.
   Nic non deve cambiare scena sullo strumento durante questi tre comandi.
5. **Far suonare.** Nic richiama la scena salvata, poi spegne e riaccende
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
| parte 1 | accesa, tuning 0 | melodia |
| parti 2–5 | accese, tuning 0, Mono, Legato On, Unison Off | voci; come nella scena 101 |
| S1 / S2, uscita MIDI | CC86 / CC87, Momentary 0–127 | armonia accesa o spenta / riallineamento |
| fiato, uscita MIDI | CC11 e CC2 | senza CC2 l'AE-20 non suona |
| morso, uscita MIDI | Bend Down / Up | intonazione |

## Limiti da dire a Nic quando contano

- `Asgn Src` è un'impostazione di sistema. Finché è su System, S1/S2, fiato e
  morso seguono il sistema e non la scena: `scena stato` controlla il valore
  che vale davvero.
- `MIDI Ctrl Sound`, `MIDI Ctrl PC/BS`, `MIDI Speed` e `Hold Mode` sono di
  sistema: non si possono salvare in una scena.
- Con le parti 2–5 accese, la scena suonata **senza** `[MIDI CONTROL]` può
  suonare diversa da quella di partenza: le parti prima spente ora sono accese.
- `Legato Retrigger Interval` sta nel timbro, non nella scena: non viene letto
  né impostato.
- I timbri e i volumi delle parti restano quelli della scena di partenza.
