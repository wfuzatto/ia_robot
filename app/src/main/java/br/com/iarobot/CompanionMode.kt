package br.com.iarobot

enum class CompanionMode(val label: String) {
    TAMAGOTCHI("Tamagotchi"),
    IA("IA");

    companion object {
        fun fromSaved(value: String?): CompanionMode = entries.firstOrNull { it.name == value } ?: IA
    }
}
