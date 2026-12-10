package br.com.iarobot

/** Keeps the visible status aligned with the listening service after transient replies. */
internal object VoiceStandbyStatus {
    fun text(
        name: String,
        mode: CompanionMode,
        sleeping: Boolean,
        voiceEnabled: Boolean,
        listening: Boolean,
        directListenOpen: Boolean,
        directListenRemainingMs: Long,
        microphoneSilenced: Boolean = false
    ): String = when {
        sleeping -> "Dormindo"
        mode == CompanionMode.TAMAGOTCHI -> "Tamagotchi · toque para brincar"
        microphoneSilenced -> "Microfone silenciado pelo Android"
        directListenOpen -> "Fale agora · ${((directListenRemainingMs.coerceAtLeast(0L) + 999L) / 1_000L).coerceAtLeast(1L)} s"
        !voiceEnabled -> "Modo IA · toque em Falar"
        listening -> "Escutando — diga Ei, ${name.ifBlank { "Nilo" }}"
        else -> "Iniciando escuta local contínua…"
    }
}
