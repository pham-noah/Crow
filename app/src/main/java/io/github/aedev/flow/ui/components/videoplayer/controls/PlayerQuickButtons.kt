package io.github.aedev.flow.ui.components.videoplayer.controls

/**
 * The pills in the player's quick row, in the order the player lays them out.
 *
 * Fullscreen is not here: it is the way out of the row and stays on the far edge whatever the
 * user does with the rest.
 */
internal enum class PlayerQuickButton {
    COMMENTS,
    CAPTIONS,
    CHAPTER,
    SPEED,
    QUALITY,
}

/**
 * The order and visibility of the player's quick buttons, saved by name. A button a saved order has
 * never seen joins where the default puts it, so a button added in an update appears for people who
 * reordered the row long ago.
 */
internal object PlayerQuickButtonOrder {
    val DEFAULT: List<PlayerQuickButton> =
        listOf(
            PlayerQuickButton.COMMENTS,
            PlayerQuickButton.CAPTIONS,
            PlayerQuickButton.CHAPTER,
            PlayerQuickButton.SPEED,
            PlayerQuickButton.QUALITY,
        )

    private val byName = PlayerQuickButton.entries.associateBy { it.name }

    fun ordered(saved: String): List<PlayerQuickButton> {
        if (saved.isBlank()) return DEFAULT
        val order =
            saved
                .split(",")
                .mapNotNull { byName[it.trim()] }
                .distinct()
                .toMutableList()
        DEFAULT.forEachIndexed { index, button ->
            if (button in order) return@forEachIndexed
            val predecessor = DEFAULT.subList(0, index).lastOrNull { it in order }
            order.add(predecessor?.let { order.indexOf(it) + 1 } ?: 0, button)
        }
        return order
    }

    fun resolve(
        saved: String,
        hidden: Set<String>,
    ): List<PlayerQuickButton> = ordered(saved).filterNot { it.name in hidden }

    fun serialize(buttons: List<PlayerQuickButton>): String = buttons.distinct().joinToString(",") { it.name }
}
