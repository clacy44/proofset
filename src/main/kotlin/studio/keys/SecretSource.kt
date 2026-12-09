package io.github.clacy44.creative.studio.keys

/** What a class that removes or refuses keys needs: the values of every provider key the studio has held. */
interface SecretSource {
    /**
     * The values of every provider key this studio has held since it started (the ones set at start, and every one
     * saved here since, replaced or removed ones included), so that a message can have them removed. Never log or send
     * these.
     */
    fun secretValues(): List<String>
}
