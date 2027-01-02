package com.zenlink.hydra.feature.chat

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Today's date in the form SmolLM3's own chat template injects ("01 January 2027").
 *
 * Every system prompt carries it so the model does not invent a date. It is the device's date,
 * not knowledge of current events: the models still run fully offline.
 */
object Today {

    private val FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd MMMM yyyy", Locale.ENGLISH)

    fun formatted(date: LocalDate = LocalDate.now()): String = date.format(FORMAT)
}
