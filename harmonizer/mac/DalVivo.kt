package harmonizer.app

import harmonizer.core.*
import javax.sound.midi.*

/**
 * L'app senza il telefono: il motore vero ([Harmonizer]) gira sul Mac, collegato
 * all'AE-20 via USB. Sostituisce solo [MidiEngine] e MainActivity: smistamento
 * degli eventi, sequenza di collegamento, richiamo di scena e orologio sono
 * ricopiati da li'. NON prova: USB di Android, interfaccia, rotazione, latenza.
 *
 * Comandi da standard input, uno per riga:
 *   voci N | fisso N | arp | voicing N | muto | batt1 | stop | panic | bpm N
 *   scena MSB LSB PC | cc CANALE NUM VAL | nota TESTO (segnalibro) | fine
 */
class UscitaMac(private val rx: Receiver) : MidiOut {
    @Synchronized private fun send(s: Int, ch: Int, a: Int, b: Int) {
        rx.send(ShortMessage(s, ch - 1, a, b), -1)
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

fun main() {
    val tutti = MidiSystem.getMidiDeviceInfo().filter { "AE-20" in (it.name + it.description) }
        .map { MidiSystem.getMidiDevice(it) }
    val verso = tutti.first { it.maxReceivers != 0 }.apply { open() }
    val da = tutti.first { it.maxTransmitters != 0 }.apply { open() }
    riga("porte: scrivo su '${verso.deviceInfo.name}', leggo da '${da.deviceInfo.name}'")
    val out = UscitaMac(verso.receiver)
    val harm = Harmonizer(out)
    val visti = HashMap<String, Int>()

    da.transmitter.receiver = object : Receiver {
        override fun close() {}
        override fun send(m: MidiMessage, ts: Long) {
            val e = m as? ShortMessage ?: return
            val now = System.nanoTime()
            if (e.status >= 0xF0) return
            val k = e.command
            val continuo = k == 0xE0 || k == 0xD0 || (k == 0xB0 && e.data1 in intArrayOf(1, 2, 11))
            synchronized(visti) { visti.merge("ch${e.channel + 1} " + if (k == 0xB0) "CC${e.data1}" else "%02X".format(k), 1, Int::plus) }
            if (!continuo) riga("AE-20 ch${e.channel + 1} ${nome(k, e.data1)} ${e.data2}")
            when (k) {
                0x90 -> if (e.data2 > 0) harm.onNoteOn(e.data1, e.data2, now) else harm.onNoteOff(e.data1, now)
                0x80 -> harm.onNoteOff(e.data1, now)
                0xB0 -> { val prima = harm.muted
                    harm.onControlChange(e.data1, e.data2, now)
                    if (prima != harm.muted) riga("** FX ${if (harm.muted) "MUTO" else "ACCESO"}") }
                0xE0 -> harm.onPitchBend(e.data1 or (e.data2 shl 7))
                0xD0 -> harm.onAftertouch(e.data1)
            }
        }
    }

    // come MainActivity.onCollegato
    for (c in 1..5) { out.cc(c, 123, 0); out.cc(c, 121, 0) }
    harm.riallineaStrumento()

    Thread {
        while (true) {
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
                "voicing" -> harm.applicaFx(FxTipo.VOICING, c.harm, c.arp, c.voicing.copy(voci = n(1)))
                "muto" -> harm.setMuted(!harm.muted)
                "batt1" -> harm.resync(System.nanoTime())
                "stop" -> harm.stopAll(System.nanoTime())
                "panic" -> harm.panic()
                "bpm" -> harm.transport.bpm = p[1].toDouble()
                "scena" -> { out.cc(1, 0, n(1)); out.cc(1, 32, n(2)); out.programChange(1, n(3)); harm.riallineaStrumento() }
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
    verso.close(); da.close(); System.exit(0)
}
