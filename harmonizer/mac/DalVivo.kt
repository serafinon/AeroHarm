package harmonizer.app

import harmonizer.core.*
import java.io.File

/**
 * L'app senza il telefono: il motore vero ([Harmonizer]) gira sul Mac, collegato
 * all'AE-20 via USB. Sostituisce solo [MidiEngine] e MainActivity: smistamento
 * degli eventi, sequenza di collegamento, richiamo di scena e orologio sono
 * ricopiati da li'. NON prova: USB di Android, interfaccia, rotazione, latenza.
 *
 * Il MIDI passa da ponte.swift compilato, il cui percorso e' il primo argomento.
 *
 * Comandi da standard input, uno per riga:
 *   voci N | fisso N | arp | voicing N [TIPO] [REGISTRO 0-3] | muto | batt1 | stop | panic | bpm N
 *   magmin FONDAMENTALE | conta | scena MSB LSB PC | cc CANALE NUM VAL | fine
 */
class UscitaMac(private val ponte: java.io.Writer) : MidiOut {
    @Synchronized private fun send(s: Int, ch: Int, a: Int, b: Int) {
        ponte.write(if (s == 0xC0 || s == 0xD0) "%02X %02X\n".format(s or (ch - 1), a)
                    else "%02X %02X %02X\n".format(s or (ch - 1), a, b)); ponte.flush()
        // i CC continui sono troppi per il registro: si contano soltanto
        if (s == 0xB0 && a in intArrayOf(1, 2, 11)) { conta[ch][a]++; ultimo[ch][a] = b }
        else if (s != 0xE0 && s != 0xD0) riga("  ->  ch$ch ${nome(s, a)} ${if (s == 0xC0) "" else b}" +
            if (s == 0x90) "  (CC2 su ch$ch: ${ultimo[ch][2]})" else "")
    }
    val conta = Array(17) { IntArray(128) }
    val ultimo = Array(17) { IntArray(128) { -1 } }
    override fun noteOn(ch: Int, note: Int, vel: Int) = send(0x90, ch, note, vel.coerceIn(1, 127))
    override fun noteOff(ch: Int, note: Int) = send(0x80, ch, note, 0)
    override fun cc(ch: Int, num: Int, value: Int) {
        send(0xB0, ch, num, value.coerceIn(0, 127))
        if (num == 121) ultimo[ch].fill(-1)
    }
    override fun pitchBend(ch: Int, value14: Int) = send(0xE0, ch, value14 and 0x7F, value14 shr 7)
    override fun aftertouch(ch: Int, value: Int) = send(0xD0, ch, value, 0)
    override fun programChange(ch: Int, pc: Int) = send(0xC0, ch, pc - 1, 0)
}

val inizio = System.nanoTime()
fun riga(s: String) = println("%8.3f %s".format((System.nanoTime() - inizio) / 1e9, s))
fun nome(s: Int, a: Int) = when (s) {
    0x90 -> "nota ON  ${noteName(a)}($a)"; 0x80 -> "nota OFF ${noteName(a)}($a)"
    0xB0 -> "CC$a"; 0xC0 -> "PC ${a + 1}"; else -> "%02X %d".format(s, a)
}

fun main(args: Array<String>) {
    val proc = ProcessBuilder(File(args[0]).absolutePath).redirectErrorStream(true).start()
    val righe = proc.inputStream.bufferedReader()
    check(righe.readLine() == "PRONTO") { "AE-20 non collegato" }
    val out = UscitaMac(proc.outputStream.bufferedWriter())
    val harm = Harmonizer(out)
    val visti = HashMap<String, Int>()

    fun evento(k: Int, ch: Int, d1: Int, d2: Int) {
        val now = System.nanoTime()
        val continuo = k == 0xE0 || k == 0xD0 || (k == 0xB0 && d1 in intArrayOf(1, 2, 11))
        synchronized(visti) { visti.merge("ch$ch " + if (k == 0xB0) "CC$d1" else "%02X".format(k), 1, Int::plus) }
        if (!continuo) riga("AE-20 ch$ch ${nome(k, d1)} $d2")
        when (k) {
            0x90 -> if (d2 > 0) harm.onNoteOn(d1, d2, now) else harm.onNoteOff(d1, now)
            0x80 -> harm.onNoteOff(d1, now)
            0xB0 -> { val prima = harm.muted
                harm.onControlChange(d1, d2, now)
                if (prima != harm.muted) riga("** FX ${if (harm.muted) "MUTO" else "ACCESO"}") }
            0xE0 -> harm.onPitchBend(d1 or (d2 shl 7))
            0xD0 -> harm.onAftertouch(d1)
        }
    }
    // stessa lettura byte per byte di MidiEngine.Receiver
    Thread {
        var status = 0; var d1 = -1
        for (l in righe.lineSequence()) for (x in l.split(" ")) {
            val b = x.toIntOrNull(16) ?: continue
            if (b >= 0xF8) continue
            if (b >= 0x80) {
                if (b == 0xF0) synchronized(visti) { visti.merge("SysEx", 1, Int::plus) }
                status = if (b >= 0xF0) 0 else b; d1 = -1; continue
            }
            if (status == 0) continue
            val k = status and 0xF0; val ch = (status and 0x0F) + 1
            if (k == 0xC0 || k == 0xD0) evento(k, ch, b, 0)
            else if (d1 < 0) d1 = b else { evento(k, ch, d1, b); d1 = -1 }
        }
        riga("!! ponte chiuso")
    }.apply { isDaemon = true; start() }

    // come MainActivity.onCollegato
    for (c in 1..5) { out.cc(c, 123, 0); out.cc(c, 121, 0) }
    harm.riallineaStrumento()

    Thread {
        var passo = -1
        while (true) {
            if (harm.transport.running) harm.currentStepIndex(System.nanoTime()).let {
                if (it != passo) { passo = it; riga("-- accordo ${it + 1}") } }
            harm.tick(System.nanoTime())
            Thread.sleep(if (harm.config.fx == FxTipo.ARPEGGIATOR) 2L else 20L)
        }
    }.apply { isDaemon = true; start() }

    riga("PRONTO")
    while (true) {
        val p = (readlnOrNull() ?: break).trim().split(" ").filter { it.isNotEmpty() }
        if (p.isEmpty()) continue
        riga("## ${p.joinToString(" ")}")
        try {
            val c = harm.config
            fun n(i: Int) = p[i].toInt()
            when (p[0]) {
                "voci" -> harm.applicaFx(FxTipo.HARMONIZER, c.harm.copy(voci = n(1), modo = SelectionMode.VOICE_LEADING), c.arp)
                "fisso" -> harm.applicaFx(FxTipo.HARMONIZER, c.harm.copy(voci = n(1), modo = SelectionMode.FIXED), c.arp)
                "arp" -> harm.applicaFx(FxTipo.ARPEGGIATOR, c.harm, c.arp)
                "voicing" -> harm.applicaFx(FxTipo.VOICING, c.harm, c.arp, c.voicing.copy(voci = n(1),
                    tipo = p.getOrNull(2)?.let { s -> TipoVoicing.values().first { it.name.equals(s, true) } } ?: c.voicing.tipo,
                    registro = p.getOrNull(3)?.toInt() ?: c.voicing.registro))
                "muto" -> harm.setMuted(!harm.muted)
                "batt1" -> harm.resync(System.nanoTime())
                "stop" -> harm.stopAll(System.nanoTime())
                "panic" -> harm.panic()
                // maggiore e minore sulla stessa fondamentale (0 = Do, 3 = Mib): con la progressione
                // predefinita, tutta in Do maggiore, il cambio non si sente
                "magmin" -> harm.progression = Progression("maggiore / minore", listOf(
                    ChordStep.battute(Chord(n(1), ChordQuality.MAJ), Scales.IONICA, 1),
                    ChordStep.battute(Chord(n(1), ChordQuality.MIN), Scales.DORICA, 1)))
                "bpm" -> harm.transport.bpm = p[1].toDouble()
                "scena" -> { out.cc(1, 0, n(1)); out.cc(1, 32, n(2)); out.programChange(1, n(3)); harm.riallineaStrumento()
                    Thread.sleep(ATTESA_SCENA_MS); harm.rimandaPolifonia() }
                "cc" -> out.cc(n(1), n(2), n(3))
                "conta" -> synchronized(visti) {
                    riga("ricevuti: " + visti.toSortedMap()); visti.clear()
                    for (ch in 1..5) riga("mandati ch$ch: CC2=${out.conta[ch][2]} CC11=${out.conta[ch][11]} CC1=${out.conta[ch][1]}")
                }
                "fine" -> { harm.panic(); break }
            }
        } catch (e: Exception) { riga("errore: $e") }
    }
    harm.panic(); Thread.sleep(200)
    proc.destroy(); System.exit(0)
}
