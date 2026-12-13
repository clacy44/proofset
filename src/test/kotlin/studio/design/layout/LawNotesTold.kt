package io.github.clacy44.creative.studio.design.layout

/** A law's note about a device: the class, then what it does with which device ("The tall format draws the dots ..."). */
private val deviceNote = Regex("^The (?<shape>skyscraper|tall|portrait|square|landscape|wide|strip)(?: format)? (?:draws|leaves out|moves) the (?:seam's )?(?<device>dots|swath|stroke|band|ghost|outline|echo)\\b")

/** The words a sentence names [device] by: the stroke is the swath's. */
private fun namesOf(device: String): String = if (device == "stroke" || device == "swath") "swath|stroke" else device

/** Whether [told] says something of [device] for the class [shape]: a sentence of the class, or the plan's own sentence that a rider was taken out. */
private fun tellsDevice(told: String, shape: String, device: String): Boolean {
    val names = namesOf(device)
    val said = Regex("(?i)\\bthe $shape(?: format)? (?:draws|leaves out|moves) the (?:seam's )?(?:$names)\\b|\\b$shape: rider \\d+, the (?:$names),")

    return said.containsMatchIn(told)
}

/**
 * The notes of the laws that the job leaves untold: a note is told when it stands word for word among [told], or, where it is about a device,
 * when [told] holds a sentence for the same class and the same device (the job tells what every creative of the class draws, in the sentence that
 * stands in the place of a note that is not true of all of them). A note about anything else must be told word for word.
 */
internal fun untoldNotes(notes: List<String>, told: List<String>): List<String> = notes.filter { note ->
    val device = deviceNote.find(note)

    note !in told && (device == null || told.none { tellsDevice(it, device.groups["shape"]?.value.orEmpty(), device.groups["device"]?.value.orEmpty()) })
}
