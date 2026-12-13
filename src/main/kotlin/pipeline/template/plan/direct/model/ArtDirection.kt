package io.github.clacy44.creative.pipeline.template.plan.direct.model

import io.github.clacy44.creative.pipeline.template.plan.model.Role
import kotlinx.serialization.Serializable

/**
 * The art direction a model writes for one design: where the photograph goes and how much it takes ([arrangement],
 * [photo]), the shape of the edge where photograph and ground meet ([seam], split only; null is a straight edge), up to
 * [MAX_RIDERS] devices that ride that edge ([riders]), the role the words sit on ([ground]; secondary is refused), how
 * the type is set ([type]), the [button], the [logo] and an optional [badge]. [system] names a system whose defaults
 * fill what the direction leaves out. [style] and [density] are stamped by the studio from the request and never
 * written by the model. Every property has a default, so a key may be left out, and a value that is its default is not
 * written: a direction that says only the defaults is written as {}.
 */
@Serializable
data class ArtDirection(
    val arrangement: Arrangement = Arrangement.SPLIT,
    val photo: PhotoDirection = PhotoDirection(),
    val seam: SeamDirection? = null,
    val riders: List<RiderDirection> = emptyList(),
    val ground: Role = Role.SURFACE,
    val type: TypeDirection = TypeDirection(),
    val button: ButtonDirection = ButtonDirection(),
    val logo: LogoDirection = LogoDirection(),
    val badge: BadgeDirection? = null,
    val system: String? = null,
    val style: Style? = null,
    val density: Density? = null
)
