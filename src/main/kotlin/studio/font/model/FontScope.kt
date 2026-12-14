package io.github.clacy44.creative.studio.font.model

/** Where an added font lives and whom it serves: every brand kit of the studio, or one brand kit alone. */
sealed interface FontScope {

    /** The source name its families carry in the font lists: "studio" or "kit". */
    val source: String

    /** Fonts added for every brand kit: workspace/fonts. */
    data object Studio : FontScope {
        override val source = "studio"
    }

    /** Fonts added for the brand kit [brandId] alone: brands/<brandId>/fonts. */
    data class Kit(val brandId: String) : FontScope {
        override val source = "kit"
    }
}
