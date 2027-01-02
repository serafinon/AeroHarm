package harmonizer.app

import harmonizer.core.*

/**
 * Il runtime che lega motore, transport, mute e voci.
 *
 * Non conosce Android né il MIDI: emette attraverso [out], quindi è
 * collaudabile su JVM senza strumento. Spec §6, §7, §8.
 */

/** Destinazione dei messaggi. Implementata dal livello MIDI. */
interface MidiOut {
    fun noteOn(ch: Int, note: Int, vel: Int)
    fun noteOff(ch: Int, note: Int)
    fun cc(ch: Int, num: Int, value: Int)
    fun pitchBend(ch: Int, value14: Int)
    fun aftertouch(ch: Int, value: Int)
    fun programChange(ch: Int, pc: Int) {}
}

/**
 * Attesa fra il richiamo di una scena e il rinvio di Mono/Poly. L'AE-20 ignora
 * un CC127 attaccato al Program Change e lo prende gia' dopo 20 ms (misurato il
 * 02/01/2027); il resto e' margine.
 */
const val ATTESA_SCENA_MS = 150L

/** Breath: il controller senza il quale l'AE-20 non suona. */
const val CC_FIATO = 2

data class HarmConfig(
    var leadChannel: Int = 1,
    var voices: List<VoiceConfig> = listOf(
        VoiceConfig("armonia 1", listOf(Degrees.THIRD), SelectionMode.VOICE_LEADING, 48, 96, 2)
    ),
    /** Quale effetto e' attivo. Uno solo alla volta: spec §14. */
    var fx: FxTipo = FxTipo.HARMONIZER,
    /** Configurazioni di tutti gli effetti: memorizzate sempre, tutte. */
    var harm: HarmonizerCfg = HarmonizerCfg(),
    var arp: ArpCfg = ArpCfg(),
    var voicing: VoicingCfg = VoicingCfg(),
    /**
     * Imposta Mono/Poly via CC126/127 sulle parti di armonia. Serve al
     * voicing quando le voci sono piu' delle parti disponibili, e a
     * ripristinare il mono quando si torna agli altri effetti.
     * [DA VERIFICARE] con lo strumento.
     */
    var impostaPolifonia: Boolean = true,
    /** Registro delle voci di armonia e dell'arpeggio. */
    var voiceLow: Int = 48,
    var voiceHigh: Int = 96,
    /** CC inoltrati alla melodia e alle voci: spec §8.5. */
    var mirrorCCs: IntArray = intArrayOf(2, 11, 1),
    /** CC2 mandato prima di una nota se il canale non ne ha ancora; 0 = mai. */
    var initialExpression: Int = 100,
    var expressionScalePercent: Int = 85,
    var thinMs: Int = 5,
    var minDurationMs: Int = 0,
    var breathGate: Int = 0,
    var resyncMode: ResyncMode = ResyncMode.TO_BAR_1,
    /** CC di controllo, consumati e mai inoltrati: spec §6.1. */
    var ccMute: Int = 86,
    var ccResync: Int = 87,
    var longPressMs: Int = 800
)

class Harmonizer(
    private val out: MidiOut,
    var config: HarmConfig = HarmConfig()
) {
    val transport = Transport()
    val tapTempo = TapTempo()
    private val tracker = VoiceTracker(maxNotes = 8, maxVoices = 4)
    private val cache = AllowedCache()
    private val engine = HarmonyEngine(snapMode = SnapMode.SCALE)
    private val states = Array(4) { VoiceState() }

    var progression: Progression = progressioneDefault()
        set(v) { field = v; lastStepIndex = -1 }

    var muted = false
        private set

    private var lastStepIndex = -1
    private var lastBreath = 0
    private val lastCcSent = Array(17) { IntArray(128) { -1 } }
    private val lastCcTime = Array(17) { LongArray(128) }
    private var pendingResyncPressAt = 0L
    private var mutePressAt = 0L

    // ---- stato dell'arpeggiatore ----
    private val arpSeq = ArpSequenza()
    /** Nota da cui parte l'arpeggio: l'ultima suonata, priorita' all'ultima. */
    private var arpSorgente = -1
    private var arpVel = 100
    /** Nota dell'arpeggio in suono, o -1. */
    private var arpNota = -1
    private var arpOffAt = 0L
    private var arpUltimoStep = Long.MIN_VALUE
    private var arpSeqNota = -1
    private var arpSeqPasso = -2

    // ---- melodia: puo' tacere mentre suona l'arpeggio ----
    private val melodiaLock = Any()
    /** Note tenute dal musicista, e quali di queste suonano sul canale 1. */
    private val leadTenuta = BooleanArray(128)
    private val leadInSuono = BooleanArray(128)
    private var leadZitta = false

    // ---- stato del voicing ----
    private val voicer = Voicer()
    /** Nota in suono per ogni posizione strutturale del voicing, -1 se tace. */
    private val vocNote = IntArray(MAX_VOCI_VOICING + 2) { -1 }
    private var vocLead = -1
    private var vocLeadPrec = -1
    private var vocLeadVel = 100
    private var vocLeadAt = 0L
    private var vocRifatto = false
    private var vocCanali = 1
    /** Mono/Poly mandato a ogni parte: 0 mono, 1 poly, -1 non si sa. */
    private val statoPoly = IntArray(PARTI_ARMONIA) { -1 }
    /**
     * Quante voci tengono ogni nota, per canale. Due voci sulla stessa parte
     * possono arrivare alla stessa nota: si accende una volta sola e si spegne
     * quando non la tiene piu' nessuna, altrimenti la prima che se ne va
     * spegnerebbe anche l'altra.
     */
    private val tenute = Array(17) { IntArray(128) }

    /** Statistiche per la diagnostica. */
    var lastProcessNanos = 0L
        private set
    var messagesIn = 0L
        private set

    // ------------------------------------------------------------- ingresso

    fun onNoteOn(note: Int, vel: Int, now: Long) {
        val t0 = System.nanoTime()
        messagesIn++

        synchronized(melodiaLock) {
            leadTenuta[note] = true
            leadZitta = melodiaMuta()
            if (!leadZitta) accendiLead(note, vel, now)
        }

        val slot = tracker.open(note, vel)
        when {
            config.fx == FxTipo.ARPEGGIATOR -> {
                // l'arpeggio non nasce qui: parte sulla griglia, nel tick
                arpSorgente = note
                arpVel = vel
                arpSeqNota = -1
            }
            config.fx == FxTipo.VOICING -> onLeadVoicing(note, vel, now)
            slot >= 0 && !muted && lastBreath >= config.breathGate ->
                emitHarmony(slot, note, vel, now)
        }
        lastProcessNanos = System.nanoTime() - t0
    }

    fun onNoteOff(note: Int, now: Long) {
        val t0 = System.nanoTime()
        messagesIn++

        synchronized(melodiaLock) {
            leadTenuta[note] = false
            // se taceva non c'e' niente da spegnere
            if (leadInSuono[note] || !melodiaMuta()) {
                leadInSuono[note] = false
                out.noteOff(config.leadChannel, note)
            }
        }

        val slot = tracker.indexOf(note)
        if (slot >= 0) {
            for (v in config.voices.indices) {
                val h = tracker.harmonyAt(slot, v)
                if (h >= 0) spegniVoce(config.voices[v].channel, h)
            }
            tracker.close(slot)
        }

        // arpeggiatore: si passa a un'altra nota tenuta, se c'e'; altrimenti tace
        if (config.fx == FxTipo.ARPEGGIATOR && note == arpSorgente) {
            arpSorgente = altraTenuta()
            arpSeqNota = -1
            if (arpSorgente < 0) spegniArp()
        }

        // voicing: la lead e' l'ultima nota tenuta, come sull'arpeggiatore
        if (config.fx == FxTipo.VOICING && note == vocLead) {
            val altra = altraTenuta()
            vocLeadPrec = vocLead
            vocLead = altra
            if (altra < 0) spegniVoicing()
            else {
                vocLeadAt = now
                vocRifatto = false
                if (!muted) emettiVoicing(now)
            }
        }
        lastProcessNanos = System.nanoTime() - t0
    }

    fun onControlChange(num: Int, value: Int, now: Long) {
        messagesIn++

        // CC di controllo: consumati, mai inoltrati (spec §6.1)
        if (num == config.ccMute) { handleMuteCc(value, now); return }
        if (num == config.ccResync) { handleResyncCc(value, now); return }

        if (num == 2 || num == 11) lastBreath = value

        // specchio dell'espressione verso la melodia e le voci
        if (config.mirrorCCs.contains(num)) {
            forwardCc(num, value, now)
        }
    }

    fun onPitchBend(value14: Int) {
        messagesIn++
        out.pitchBend(config.leadChannel, value14)
        for (i in 0 until canaliInUso()) out.pitchBend(CANALE_VOCE_BASE + i, value14)
    }

    fun onAftertouch(value: Int) {
        messagesIn++
        out.aftertouch(config.leadChannel, value)
        for (i in 0 until canaliInUso()) out.aftertouch(CANALE_VOCE_BASE + i, value)
    }

    // -------------------------------------------------------------- comandi

    private fun handleMuteCc(value: Int, now: Long) {
        if (value >= 64) {                       // solo fronte di salita
            mutePressAt = now
            setMuted(!muted)
        }
    }

    private fun handleResyncCc(value: Int, now: Long) {
        if (value >= 64) {
            pendingResyncPressAt = now
            resync(now)
        } else {
            val held = (now - pendingResyncPressAt) / 1_000_000
            if (held >= config.longPressMs) stopAll(now)
        }
    }

    fun setMuted(m: Boolean) {
        if (m == muted) return
        muted = m
        if (m) { flushHarmony(); spegniArp(); spegniVoicing() }
        allineaMelodia(System.nanoTime())
    }

    /**
     * S2: "questo istante e' la battuta 1". Passa dal runtime e non dal
     * transport perche' l'arpeggiatore deve ripartire dal primo step: il
     * riallineamento sposta l'origine, e la griglia dell'arpeggio ci sta
     * sopra.
     */
    fun resync(now: Long) {
        transport.resync(now, config.resyncMode)
        arpUltimoStep = Long.MIN_VALUE
    }

    /** Salto diretto a un passo della progressione, in quarti. */
    fun jump(now: Long, quarto: Int) {
        transport.jumpToQuarto(now, quarto)
        arpUltimoStep = Long.MIN_VALUE
    }

    /** Spec §6.3. Ferma progressione e armonia, MAI la melodia. */
    fun stopAll(now: Long) {
        transport.stop()
        flushHarmony()
        spegniArp()
        spegniVoicing()
        muted = false
        lastStepIndex = -1
        arpUltimoStep = Long.MIN_VALUE
        for (s in states) s.reset()
        allineaMelodia(now)
    }

    // ------------------------------------------------------------- effetti

    private fun ruota(l: List<Int>, di: Int): List<Int> {
        if (l.size < 2) return l
        val k = ((di % l.size) + l.size) % l.size
        return l.subList(k, l.size) + l.subList(0, k)
    }

    /**
     * Applica la configurazione degli effetti del brano. Le voci di armonia
     * si ricostruiscono da qui: numero, grado e modo non sono piu' scritti
     * nel codice.
     *
     * Con l'arpeggiatore attivo resta **una** parte, la 2: e' su quella che
     * viaggiano l'arpeggio, lo specchio dell'espressione e il bend.
     */
    fun applicaFx(tipo: FxTipo, h: HarmonizerCfg, a: ArpCfg,
                  v: VoicingCfg = config.voicing) {
        flushHarmony()
        spegniArp()
        spegniVoicing()
        h.normalizza(); a.normalizza(); v.normalizza()
        config.fx = tipo
        config.harm = h
        config.arp = a
        config.voicing = v
        vocCanali = minOf(v.voci, PARTI_ARMONIA).coerceAtLeast(1)
        config.voices = if (tipo == FxTipo.ARPEGGIATOR)
            listOf(VoiceConfig("arpeggio", listOf(Degrees.UNISON), SelectionMode.FIXED,
                               config.voiceLow, config.voiceHigh, CANALE_VOCE_BASE))
        else if (tipo == FxTipo.VOICING)
            // una voce per parte finche' le parti bastano; oltre, piu' note
            // sulla stessa parte, che e' l'unico modo di superare il tre
            List(vocCanali) { i ->
                VoiceConfig("voicing ${i + 1}", listOf(Degrees.UNISON), SelectionMode.FIXED,
                            config.voiceLow, config.voiceHigh, CANALE_VOCE_BASE + i)
            }
        else List(h.voci) { i ->
            // a grado fisso ogni voce tiene il suo; negli altri modi ognuna
            // pesca nel **proprio** intervallo. L'insieme e' ruotato per voce:
            // due voci con lo stesso intervallo, col movimento minimo,
            // partirebbero altrimenti dallo stesso grado — all'unisono
            val insieme = if (h.modo == SelectionMode.FIXED) listOf(h.gradi[i])
                          else ruota(h.insiemeGradi(i), i)
            VoiceConfig("armonia ${i + 1}", insieme, h.modo,
                        config.voiceLow, config.voiceHigh,
                        CANALE_VOCE_BASE + i % PARTI_ARMONIA)
        }
        for (s in states) s.reset()
        arpSeqNota = -1
        arpSeqPasso = -2
        impostaPolifonia(tipo, v)
        allineaMelodia(System.nanoTime())
    }

    /**
     * Una parte va in POLY solo se deve portare piu' voci insieme: tutte quelle
     * del voicing quando le voci superano le parti, e nell'armonizzatore la
     * sola parte che la quarta voce condivide con la prima. Le altre restano
     * in MONO, che e' quello che il legato senza retrigger richiede (spec §5).
     * Si invia solo quello che cambia, non a ogni tocco.
     *
     * CC126 va mandato con valore 1: con 0 l'AE-20 lo ignora.
     */
    private fun impostaPolifonia(tipo: FxTipo, v: VoicingCfg) {
        if (!config.impostaPolifonia) return
        val noteMax = v.voci + (if (v.tipo.raddoppiaLead) 1 else 0)
        for (p in 0 until PARTI_ARMONIA) {
            val serve = when (tipo) {
                FxTipo.VOICING -> noteMax > vocCanali
                FxTipo.HARMONIZER -> config.voices.size > PARTI_ARMONIA + p
                else -> false
            }
            val stato = if (serve) 1 else 0
            if (statoPoly[p] == stato) continue
            statoPoly[p] = stato
            if (serve) out.cc(CANALE_VOCE_BASE + p, 127, 0)
            else out.cc(CANALE_VOCE_BASE + p, 126, 1)
        }
    }

    /**
     * Da chiamare quando lo strumento puo' non essere piu' come l'app lo
     * ricorda: appena collegato, dopo il richiamo di una scena (che riporta il
     * suo Mono/Poly) e dopo la procedura guidata. Spegne le voci e rimanda.
     */
    fun riallineaStrumento() {
        flushHarmony()
        spegniArp()
        spegniVoicing()
        for (c in lastCcSent) c.fill(-1)
        statoPoly.fill(-1)
        impostaPolifonia(config.fx, config.voicing)
    }

    /**
     * Rimanda solo Mono/Poly, senza toccare le note in suono: da chiamare
     * [ATTESA_SCENA_MS] dopo il richiamo di una scena.
     */
    fun rimandaPolifonia() {
        statoPoly.fill(-1)
        impostaPolifonia(config.fx, config.voicing)
    }

    private fun flushHarmony() {
        for (i in 0 until tracker.capacity) {
            if (!tracker.isActive(i)) continue
            for (v in config.voices.indices) {
                val h = tracker.harmonyAt(i, v)
                if (h >= 0) {
                    spegniVoce(config.voices[v].channel, h)
                    tracker.setHarmony(i, v, -1)
                }
            }
        }
    }

    // ------------------------------------------------------------- armonia

    private fun accendiVoce(ch: Int, nota: Int, vel: Int) {
        if (tenute[ch][nota]++ == 0) out.noteOn(ch, nota, vel)
    }

    private fun spegniVoce(ch: Int, nota: Int) {
        if (tenute[ch][nota] > 0 && --tenute[ch][nota] == 0) out.noteOff(ch, nota)
    }

    private fun applyStep(quarto: Int) {
        val idx = progression.stepIndexAt(quarto)
        if (idx == lastStepIndex) return
        lastStepIndex = idx
        val step = progression.steps[idx]
        val cached = cache.get(step.chord.root, step.scale)
        engine.setContext(step.chord, step.scale)
        if (cached != null) engine.useAllowed(cached)
    }

    private fun emitHarmony(slot: Int, note: Int, vel: Int, now: Long) {
        applyStep(transport.quarto(now))
        for (v in config.voices.indices) {
            val cfg = config.voices[v]
            val h = engine.harmonize(note, cfg, states[v], newPhrase = false) ?: continue
            garantisciFiato(cfg.channel, config.expressionScalePercent, now)
            accendiVoce(cfg.channel, h, vel)
            tracker.setHarmony(slot, v, h)
        }
    }

    /**
     * Spec §7. Da chiamare periodicamente: se la battuta ha cambiato passo,
     * le voci già in suono si spostano conservando il proprio grado.
     */
    fun tick(now: Long) {
        if (config.fx == FxTipo.ARPEGGIATOR) { tickArp(now); return }
        if (config.fx == FxTipo.VOICING) { tickVoicing(now); return }
        if (!transport.running) return
        val q = transport.quarto(now)
        val idx = progression.stepIndexAt(q)
        if (idx == lastStepIndex) return
        applyStep(q)
        if (muted) return

        for (i in 0 until tracker.capacity) {
            if (!tracker.isActive(i)) continue
            val melody = tracker.melodyAt(i)
            val vel = tracker.velocityAt(i)
            for (v in config.voices.indices) {
                val old = tracker.harmonyAt(i, v)
                if (old < 0) continue
                val cfg = config.voices[v]
                val neu = engine.retune(melody, cfg, states[v]) ?: continue  // null = invariata
                // legato: nuova nota PRIMA del note-off, spec §7.1
                accendiVoce(cfg.channel, neu, vel)
                spegniVoce(cfg.channel, old)
                tracker.setHarmony(i, v, neu)
            }
        }
    }

    // ------------------------------------------------------- arpeggiatore

    /**
     * Spec §14.2. L'arpeggio sta sulla griglia del transport, non sulla nota:
     * la nota suonata dice solo *da dove* partire. Quindi vale tutta
     * l'architettura di prima — la progressione scorre a tempo d'esecuzione,
     * BATT. 1 riallinea, STOP ferma, e il tasto FX silenzia l'effetto
     * lasciando scorrere la progressione.
     *
     * A transport fermo non c'e' griglia e l'arpeggio tace: la melodia passa
     * comunque, come sempre.
     */
    private fun tickArp(now: Long) {
        val ch = config.voices[0].channel
        allineaMelodia(now)

        // gate: la durata della nota e' l'articolazione, e scade anche a fermo
        if (arpNota >= 0 && now >= arpOffAt) {
            out.noteOff(ch, arpNota); arpNota = -1
        }
        if (!transport.running) return

        val pos = transport.quartoDouble(now)
        applyStep(Math.floor(pos).toInt())
        if (muted || arpSorgente < 0 || lastBreath < config.breathGate) return

        val cfg = config.arp
        val npq = cfg.notePerQuarto.coerceIn(1, 16)
        val x = pos * npq
        val step = Math.floor(x).toLong()
        // swing: gli step dispari partono in ritardo di una frazione di step
        if (step % 2L != 0L && (x - step) < cfg.swing / 100.0) return
        if (step == arpUltimoStep) return
        arpUltimoStep = step

        if (arpSeqNota != arpSorgente || arpSeqPasso != lastStepIndex) {
            val ammesse = ammesseArp() ?: return
            arpSeq.costruisci(arpSorgente, ammesse, cfg)
            arpSeqNota = arpSorgente
            arpSeqPasso = lastStepIndex
        }
        val len = arpSeq.lunghezza
        if (len == 0) return

        val i = if (cfg.pattern == ArpPattern.CASUALE)
                    (Math.random() * len).toInt().coerceIn(0, len - 1)
                else (((step % len) + len) % len).toInt()
        val nota = arpSeq.note[i]

        // retrigger: note-off PRIMA del note-on, altrimenti con Legato
        // Retrigger Interval = OFF la parte cambierebbe intonazione senza
        // riattaccare — che per l'armonia serve, per l'arpeggio no
        if (arpNota >= 0) out.noteOff(ch, arpNota)
        garantisciFiato(ch, config.expressionScalePercent, now)
        out.noteOn(ch, nota, arpVel)
        arpNota = nota
        val durataStep = transport.nanosPerQuarto() / npq
        arpOffAt = now + (durataStep * cfg.gate.coerceIn(5, 100) / 100.0).toLong()
    }

    /** Note su cui sale l'arpeggio: i chord tone, oppure la scala del passo. */
    private fun ammesseArp(): AllowedNotes? {
        val steps = progression.steps
        if (steps.isEmpty()) return null
        val step = steps[lastStepIndex.coerceIn(0, steps.size - 1)]
        return if (config.arp.soloAccordo) cache.getAccordo(step.chord)
               else cache.get(step.chord.root, step.scale)
    }

    /**
     * La nota suonata tace solo se l'arpeggio al suo posto si sente: a effetto
     * muto o a progressione ferma passa sempre, altrimenti lo strumento
     * resterebbe zitto (spec §6.3: ne' mute ne' stop toccano la melodia).
     */
    private fun melodiaMuta(): Boolean =
        config.fx == FxTipo.ARPEGGIATOR && config.arp.mutaMelodia && transport.running && !muted

    private fun accendiLead(note: Int, vel: Int, now: Long) {
        garantisciFiato(config.leadChannel, 100, now)
        leadInSuono[note] = true
        out.noteOn(config.leadChannel, note, vel)
    }

    /** Se il muto cambia a nota tenuta, la nota si spegne o si riaccende subito. */
    private fun allineaMelodia(now: Long) = synchronized(melodiaLock) {
        val muta = melodiaMuta()
        if (muta == leadZitta) return@synchronized
        leadZitta = muta
        if (muta) {
            for (n in 0..127) if (leadInSuono[n]) {
                leadInSuono[n] = false
                out.noteOff(config.leadChannel, n)
            }
        } else {
            // la melodia e' una voce sola: torna l'ultima nota ancora tenuta
            val n = if (arpSorgente >= 0) arpSorgente else altraTenuta()
            if (n >= 0 && leadTenuta[n] && !leadInSuono[n]) accendiLead(n, arpVel, now)
        }
    }

    private fun spegniArp() {
        if (arpNota >= 0) {
            out.noteOff(config.voices[0].channel, arpNota)
            arpNota = -1
        }
    }

    // ------------------------------------------------------------- voicing

    /**
     * Spec §15. Qui il musicista e' la **lead**: le voci generate stanno
     * sempre sotto la sua nota, e vengono dai gradi dell'accordo previsti dal
     * tipo di voicing. Non serve ai soli — quello e' l'armonizzatore — ma agli
     * stacchi di sezione e agli accompagnamenti.
     */
    private fun onLeadVoicing(note: Int, vel: Int, now: Long) {
        vocLeadPrec = vocLead
        vocLead = note
        vocLeadVel = vel
        vocLeadAt = now
        vocRifatto = false
        if (muted || lastBreath < config.breathGate) return

        applyStep(transport.quarto(now))
        val cfg = config.voicing
        val fuori = voicer.estranea(note, passoCorrente(), cfg.tipo)
        val muto = !qualcosaInSuono()

        // niente da tenere: al primo attacco si costruisce comunque, anche se
        // la nota e' di passaggio
        if (!fuori || muto) { emettiVoicing(now); return }

        when (cfg.passaggio) {
            ModoPassaggio.RIVOICING -> emettiVoicing(now)
            ModoPassaggio.PLANING -> planing()
            ModoPassaggio.TIENI -> {}                 // il voicing resta fermo
            ModoPassaggio.AUTO -> {}                  // decide la soglia, nel tick
        }
    }

    /**
     * Cambio di accordo con la lead tenuta, e scadenza della soglia nel modo
     * automatico: sotto soglia sei di passaggio, sopra ti stai fermando.
     */
    private fun tickVoicing(now: Long) {
        if (vocLead < 0 || muted) return

        if (transport.running) {
            val q = transport.quarto(now)
            if (progression.stepIndexAt(q) != lastStepIndex) {
                applyStep(q)
                emettiVoicing(now)
                return
            }
        }

        val cfg = config.voicing
        if (cfg.passaggio != ModoPassaggio.AUTO || vocRifatto) return
        if ((now - vocLeadAt) / 1_000_000 < cfg.sogliaMs()) return
        if (!voicer.estranea(vocLead, passoCorrente(), cfg.tipo)) return
        vocRifatto = true
        emettiVoicing(now)
    }

    /**
     * Ricostruisce e manda **solo la differenza fra i due insiemi**: una nota
     * che c'era e c'e' ancora non si riarticola, qualunque posizione occupi nel
     * nuovo voicing.
     *
     * E' la differenza fra il movimento minimo calcolato e quello che si sente.
     * Su `Dm7 -> G7` un rootless A tiene la `E` e sposta la `C` sulla `B`: se
     * confrontassi posizione per posizione riattaccherei quattro note per
     * spostarne una.
     */
    private fun emettiVoicing(now: Long) {
        val lead = vocLead
        if (lead < 0) { spegniVoicing(); return }
        val passo = passoCorrente()
        val n = voicer.costruisci(lead, passo, config.voicing, vocNote, vocLeadPrec)

        // 1. spegni quello che non fa piu' parte dell'insieme
        for (i in vocNote.indices) {
            val v = vocNote[i]
            if (v < 0) continue
            if (!nelNuovoVoicing(v, n)) {
                out.noteOff(canaleVoc(i), v)
                vocNote[i] = -1
            }
        }
        // 2. accendi quello che non c'era, su una posizione libera
        for (k in 0 until n) {
            val nuova = voicer.note[k]
            if (nuova < 0 || inSuono(nuova)) continue
            val slot = slotLibero()
            if (slot < 0) continue
            garantisciFiato(canaleVoc(slot), config.expressionScalePercent, now)
            out.noteOn(canaleVoc(slot), nuova, vocLeadVel)
            vocNote[slot] = nuova
        }
    }

    private fun nelNuovoVoicing(nota: Int, n: Int): Boolean {
        for (k in 0 until n) if (voicer.note[k] == nota) return true
        return false
    }

    private fun inSuono(nota: Int): Boolean {
        for (v in vocNote) if (v == nota) return true
        return false
    }

    private fun slotLibero(): Int {
        for (i in vocNote.indices) if (vocNote[i] < 0) return i
        return -1
    }

    /**
     * Planing: tutto il voicing si muove parallelo alla lead, anche fuori
     * dall'accordo. E' il suono soli da big band, e l'unico modo che sospende
     * la regola dei gradi — per questo e' una scelta dichiarata.
     */
    private fun planing() {
        val d = vocLead - vocLeadPrec
        if (d == 0 || vocLeadPrec < 0) return
        for (i in vocNote.indices) {
            val v = vocNote[i]
            if (v < 0) continue
            val nuova = (v + d).coerceIn(0, 127)
            if (nuova == v) continue
            out.noteOff(canaleVoc(i), v)
            out.noteOn(canaleVoc(i), nuova, vocLeadVel)
            vocNote[i] = nuova
        }
    }

    private fun spegniVoicing() {
        for (i in vocNote.indices) if (vocNote[i] >= 0) {
            out.noteOff(canaleVoc(i), vocNote[i])
            vocNote[i] = -1
        }
    }

    private fun qualcosaInSuono(): Boolean {
        for (v in vocNote) if (v >= 0) return true
        return false
    }

    /** Le voci possono essere piu' dei canali: bend e aftertouch vanno per canale. */
    private fun canaliInUso(): Int = minOf(config.voices.size, PARTI_ARMONIA)

    private fun canaleVoc(i: Int): Int =
        CANALE_VOCE_BASE + (i % vocCanali.coerceAtLeast(1))

    /** Il passo della progressione a cui il motore e' sintonizzato adesso. */
    private fun passoCorrente(): ChordStep {
        val steps = progression.steps
        if (steps.isEmpty()) return ChordStep(Chord(0, ChordQuality.MAJ), Scales.IONICA, 4)
        return steps[lastStepIndex.coerceIn(0, steps.size - 1)]
    }

    /** Un'altra nota ancora tenuta, per la priorita' all'ultima. */
    private fun altraTenuta(): Int {
        for (i in 0 until tracker.capacity)
            if (tracker.isActive(i)) return tracker.melodyAt(i)
        return -1
    }

    /** Le note del voicing in suono, col loro grado. Per il monitor. */
    fun voicingInSuono(): String = voicer.descrizione(passoCorrente())

    // ------------------------------------------------------------ utilità

    private fun forwardCc(num: Int, value: Int, now: Long) {
        // la melodia segue il fiato com'e': ne' scalata ne' diradata
        inviaCc(config.leadChannel, num, value, now)
        for (v in config.voices) {
            val scaled = if (num == 11 || num == 2)
                value * config.expressionScalePercent / 100 else value
            sendCcThinned(v.channel, num, scaled, now)
        }
    }

    /** Spec §8.5: solo se il valore è cambiato e non più di una volta ogni thinMs. */
    private fun sendCcThinned(ch: Int, num: Int, value: Int, now: Long) {
        val c = ch.coerceIn(0, 16)
        val n = num.coerceIn(0, 127)
        val v = value.coerceIn(0, 127)
        if (lastCcSent[c][n] == v) return
        if (now - lastCcTime[c][n] < config.thinMs * 1_000_000L) return
        inviaCc(c, n, v, now)
    }

    private fun inviaCc(ch: Int, num: Int, value: Int, now: Long) {
        lastCcSent[ch][num] = value
        lastCcTime[ch][num] = now
        out.cc(ch, num, value)
    }

    /**
     * L'AE-20 suona una nota ricevuta via MIDI solo dopo un CC2 sul suo canale
     * (misurato il 27/11/2026; CC11 non basta). Se il canale non ne ha ancora
     * uno, lo si manda prima della nota: il fiato in corso, o
     * [HarmConfig.initialExpression] se non e' arrivato. Se il canale lo ha
     * gia' non si tocca, per non coprire la dinamica del fiato. Non passa dal
     * diradamento, che potrebbe scartarlo proprio all'attacco.
     */
    private fun garantisciFiato(ch: Int, scalaPercento: Int, now: Long) {
        if (config.initialExpression <= 0 || lastCcSent[ch][CC_FIATO] > 0) return
        val base = if (lastBreath > 0) lastBreath else config.initialExpression
        inviaCc(ch, CC_FIATO, (base * scalaPercento / 100).coerceIn(1, 127), now)
    }

    fun panic() {
        spegniArp()
        spegniVoicing()
        arpSorgente = -1
        vocLead = -1
        for (i in 0 until tracker.capacity) tracker.close(i)
        synchronized(melodiaLock) { leadTenuta.fill(false); leadInSuono.fill(false) }
        for (ch in intArrayOf(config.leadChannel, *config.voices.map { it.channel }.toIntArray())) {
            out.cc(ch, 123, 0)
            out.cc(ch, 121, 0)
            // il 121 azzera i controller: quello che si credeva inviato non vale piu'
            lastCcSent[ch].fill(-1)
            tenute[ch].fill(0)
        }
    }

    fun activeVoices(): Int = tracker.activeCount()

    fun currentStep(now: Long): ChordStep =
        progression.stepAt(transport.quarto(now))

    fun currentStepIndex(now: Long): Int =
        progression.stepIndexAt(transport.quarto(now))

    fun nextStep(now: Long): ChordStep {
        val idx = currentStepIndex(now)
        return progression.steps[(idx + 1) % progression.steps.size]
    }
}

/**
 * Progressione predefinita: IV-II-V-I in Do maggiore, una battuta per accordo,
 * con il **modo relativo** di ciascun grado come scala.
 *
 *   F   lidia (4o modo)      D-  dorica (2o modo)
 *   G7  misolidia (5o modo)  C   ionica (1o modo)
 *
 * Sono tutte la scala di Do maggiore lette da gradi diversi: le voci di
 * armonia restano dentro la tonalita' e si muovono di poco, che e' proprio
 * quello che serve per sentire il meccanismo funzionare.
 */
fun progressioneDefault(): Progression = Progression(
    "IV-II-V-I in Do",
    listOf(
        ChordStep.battute(Chord(5, ChordQuality.MAJ), Scales.LIDIA, 1),      // F
        ChordStep.battute(Chord(2, ChordQuality.MIN), Scales.DORICA, 1),     // D-
        ChordStep.battute(Chord(7, ChordQuality.DOM7), Scales.MISOLIDIA, 1), // G7
        ChordStep.battute(Chord(0, ChordQuality.MAJ), Scales.IONICA, 1)      // C
    )
)
