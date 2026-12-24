package io.github.artcraftandroid.capcraft.engine

import android.content.Context
import java.io.File

/**
 * One recorded sound effect that comes with the app. [syncMs] is the moment inside it that should
 * meet the picture: the peak of a whoosh, the hit of an impact.
 */
data class Sfx(val id: String, val name: String, val category: String, val lengthMs: Int, val syncMs: Int)

/**
 * The sound effects packed in `assets/sfx`, chosen from the SFX Kit by Wyzowl (CC0) and turned into
 * AAC. The names are ours, in Portuguese.
 */
object SfxKit {
    val all: List<Sfx> = listOf(
        Sfx("whoosh-fast-hard", "Vento rápido forte", "Transições", 252, 92),
        Sfx("whoosh-fast-soft", "Vento rápido leve", "Transições", 250, 99),
        Sfx("whoosh-medium-medium", "Vento médio", "Transições", 517, 209),
        Sfx("whoosh-slow-hard", "Vento lento forte", "Transições", 1016, 403),
        Sfx("whoosh-slow-soft", "Vento lento leve", "Transições", 1049, 452),
        Sfx("swish-medium", "Chicote", "Transições", 201, 76),
        Sfx("zip-in-medium", "Zíper entrando", "Transições", 349, 233),
        Sfx("zip-out-medium", "Zíper saindo", "Transições", 256, 23),
        Sfx("swipe-medium-soft", "Deslizar", "Transições", 293, 0),
        Sfx("reverse-whoosh-short-strong", "Vento reverso curto", "Transições", 499, 340),
        Sfx("reverse-whoosh-long-strong", "Vento reverso longo", "Transições", 1358, 1165),
        Sfx("move-zoom-in", "Zoom aproximando", "Transições", 566, 489),
        Sfx("move-zoom-out", "Zoom afastando", "Transições", 547, 0),
        Sfx("move-spin", "Giro", "Transições", 1138, 7),
        Sfx("move-bounce", "Quique", "Transições", 926, 11),
        Sfx("move-spring", "Mola", "Transições", 899, 0),
        Sfx("riser-1s-strong", "Subida de 1 s", "Suspense", 1216, 984),
        Sfx("riser-2s-strong", "Subida de 2 s", "Suspense", 2195, 1978),
        Sfx("riser-4s-strong", "Subida de 4 s", "Suspense", 4191, 3977),
        Sfx("faller-2s-strong", "Queda de 2 s", "Suspense", 1882, 34),
        Sfx("time-clock", "Relógio", "Suspense", 3037, 0),
        Sfx("time-countdown", "Contagem regressiva", "Suspense", 3604, 0),
        Sfx("impact-light-firm", "Impacto leve", "Impactos", 99, 11),
        Sfx("impact-medium-hard", "Impacto médio", "Impactos", 162, 10),
        Sfx("impact-heavy-hard", "Impacto pesado", "Impactos", 300, 10),
        Sfx("impact-deep-hard", "Impacto grave", "Impactos", 1205, 10),
        Sfx("cinematic-drum-big", "Tambor de cinema", "Impactos", 2178, 11),
        Sfx("cinematic-metal-big", "Metal de cinema", "Impactos", 2115, 30),
        Sfx("cinematic-slam-big", "Pancada de cinema", "Impactos", 2225, 11),
        Sfx("cinematic-thunder-big", "Trovão", "Impactos", 3813, 11),
        Sfx("bass-808-medium", "Grave 808", "Impactos", 1469, 11),
        Sfx("bass-sub-drop-medium", "Queda de grave", "Impactos", 2154, 21),
        Sfx("boom-hit-strong", "Estrondo", "Impactos", 1693, 47),
        Sfx("pop-small-in", "Pop pequeno", "Estalos", 40, 10),
        Sfx("pop-medium-in", "Pop médio", "Estalos", 60, 11),
        Sfx("pop-large-bubble", "Bolha", "Estalos", 208, 11),
        Sfx("appear-poof", "Puf", "Estalos", 620, 26),
        Sfx("appear-burst", "Explosão mágica", "Estalos", 1005, 10),
        Sfx("shimmer-short-sparkle", "Brilho curto", "Estalos", 530, 12),
        Sfx("shimmer-long-bright", "Brilho longo", "Estalos", 2072, 10),
        Sfx("click-mouse-medium", "Clique de mouse", "Cliques", 92, 9),
        Sfx("click-button-medium", "Botão", "Cliques", 17, 9),
        Sfx("click-snap-medium", "Estalo de dedos", "Cliques", 128, 15),
        Sfx("click-clap-medium", "Palma", "Cliques", 166, 10),
        Sfx("mechanical-shutter-heavy", "Foto", "Cliques", 184, 10),
        Sfx("keyboard-typing-quick-medium", "Digitando", "Cliques", 1656, 0),
        Sfx("keyboard-return-firm", "Tecla Enter", "Cliques", 90, 9),
        Sfx("tone-ding-high", "Ding", "Avisos", 812, 0),
        Sfx("notification-success-chime", "Acerto", "Avisos", 963, 0),
        Sfx("notification-success-fanfare", "Vitória", "Avisos", 524, 0),
        Sfx("notification-error-clear", "Erro", "Avisos", 905, 0),
        Sfx("notification-failure-wobble", "Falhou", "Avisos", 535, 0),
        Sfx("notification-message-in-clear", "Mensagem recebida", "Avisos", 607, 41),
        Sfx("notification-alert-clear", "Alerta", "Avisos", 657, 0),
        Sfx("phone-vibrate-table", "Celular vibrando", "Avisos", 1116, 0),
        Sfx("props-doorbell", "Campainha", "Avisos", 1712, 0),
        Sfx("props-page-turn", "Virar página", "Cotidiano", 540, 0),
        Sfx("foley-paper-slide", "Papel", "Cotidiano", 492, 6),
        Sfx("props-splash", "Respingo", "Cotidiano", 673, 13),
        Sfx("props-drip", "Gota", "Cotidiano", 1417, 0),
        Sfx("writing-marker-write", "Escrevendo", "Cotidiano", 1341, 0),
        Sfx("money-register", "Caixa registradora", "Cotidiano", 912, 93),
        Sfx("money-coin-drop", "Moeda", "Cotidiano", 681, 10),
        Sfx("celebration-applause-big", "Aplausos", "Festa", 4577, 0),
        Sfx("celebration-confetti", "Confete", "Festa", 2050, 166),
        Sfx("celebration-fireworks", "Fogos", "Festa", 3334, 989),
        Sfx("digital-glitch-clear", "Falha digital", "Digital", 240, 18),
        Sfx("digital-static", "Estática", "Digital", 646, 0),
        Sfx("digital-power-up", "Ligando", "Digital", 1131, 0),
        Sfx("digital-power-down", "Desligando", "Digital", 882, 0),
        Sfx("digital-scan-clear", "Escaneando", "Digital", 837, 0),
        Sfx("data-countup-medium", "Contador subindo", "Digital", 1222, 0),
    )

    /**
     * [sfx] as a file in [folder]: the project's own `media` when it goes on the timeline, so that
     * the project keeps its sound, or the cache to hear it first. Off the main thread. A copy cut
     * short by a full disk or a killed app is never taken for the sound.
     */
    fun file(context: Context, sfx: Sfx, folder: File): File {
        folder.mkdirs()
        val file = File(folder, "${sfx.id}.m4a")
        if (file.length() > 0) return file
        val part = File.createTempFile(sfx.id, ".part", folder)
        try {
            context.assets.open("sfx/${sfx.id}.m4a").use { from -> part.outputStream().use { from.copyTo(it) } }
            check(part.renameTo(file) || file.length() > 0) { "The sound could not be saved." }
        } finally {
            part.delete()
        }
        return file
    }
}
