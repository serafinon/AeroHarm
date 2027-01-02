package harmonizer.app

import android.content.Context

/**
 * I nomi delle scene dell'AE-20, da mostrare accanto a `U03-01`.
 *
 * Quelli dei preset non cambiano e stanno in [NOMI_PRESET]. Quelli delle scene
 * utente stanno nello strumento: si chiedono via SysEx quando servono e si
 * ricordano nelle preferenze, cosi' si leggono anche a strumento staccato.
 */
class NomiScene(private val ctx: Context) {

    /** Manda allo strumento una richiesta RQ1. Collegata al livello MIDI. */
    var chiedi: (ByteArray) -> Unit = {}
    /** Un nome e' arrivato o cambiato. Chiamata dal thread MIDI. */
    var onCambia: () -> Unit = {}

    private val pref = ctx.getSharedPreferences("nomi_scene", Context.MODE_PRIVATE)

    fun nome(s: ScenaAE20): String? =
        if (!s.utente) NOMI_PRESET.getOrNull(s.banco)?.getOrNull(s.numero - 1)
        else pref.getString(chiave(indice(s)), null)

    /** "U03-01 (Taking Lead)", o solo "U03-01" se il nome non si sa ancora. */
    fun conNome(s: ScenaAE20): String = s.etichetta() + (nome(s)?.let { " ($it)" } ?: "")

    /** Chiede il nome attuale: potrebbe essere cambiato sullo strumento. */
    fun aggiorna(s: ScenaAE20) {
        if (s.utente) chiedi(richiesta(UTENTE + (indice(s) shl 14)))
    }

    /** Un SysEx completo, da F0 a F7. Si tengono solo i nomi di scene utente. */
    fun ricevi(m: ByteArray) {
        if (m.size != 30 || m[1].toInt() != 0x41 || m[7].toInt() != 0x12) return
        var a = 0
        for (i in 8..11) a = (a shl 7) or m[i].toInt()
        val n = (a - UTENTE) shr 14
        if (a and 0x3FFF != 0 || n !in 0 until SCENE_UTENTE) return
        val nome = String(m, 12, 16, Charsets.US_ASCII).trim()
        if (nome == pref.getString(chiave(n), null)) return
        pref.edit().putString(chiave(n), nome).apply()
        onCambia()
    }

    private fun indice(s: ScenaAE20) = s.banco * SCENE_PER_BANCO + s.numero - 1
    private fun chiave(i: Int) = "u$i"

    private fun richiesta(a: Int): ByteArray {
        val corpo = intArrayOf(a shr 21 and 0x7F, a shr 14 and 0x7F, a shr 7 and 0x7F, a and 0x7F,
                               0, 0, 0, 16)
        val somma = (128 - corpo.sum() % 128) % 128
        return (intArrayOf(0xF0, 0x41, 0x10, 0, 0, 0, 0x7D, 0x11) + corpo + intArrayOf(somma, 0xF7))
            .map { it.toByte() }.toByteArray()
    }

    private companion object {
        const val UTENTE = 0x40 shl 21
        const val SCENE_PER_BANCO = 50
        const val SCENE_UTENTE = 600
    }
}
