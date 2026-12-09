package io.github.clacy44.creative.studio.workspace.seed

import io.github.clacy44.creative.pipeline.model.Market
import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.pipeline.model.loadBrief
import io.github.clacy44.creative.studio.campaign.model.BriefFields
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.CampaignCopy
import java.nio.file.Path

/** The two demonstration campaigns (F.5 steps 3 and 4), as data: the code below is the same for any brand folder. */
internal class CampaignSeed(
    val campaign: (now: String, formatIds: List<String>) -> Campaign,
    val productNames: Map<String, String>
)

internal fun larkwellSeed(examples: Path): CampaignSeed {
    val brief = loadBrief(examples.resolve("larkwell").resolve("brief.json"))

    return CampaignSeed(
        productNames = brief.products.associate { it.id to it.name },
        campaign = { now, formatIds ->
            Campaign(
                id = brief.campaignId,
                name = "Summer Refresh",
                brandId = "larkwell",
                templateId = "diagonal",
                seeded = true,
                brief = BriefFields(
                    market = brief.market,
                    audience = brief.audience,
                    message = brief.message,
                    translations = brief.translations,
                    products = brief.products
                ),
                formatIds = formatIds,
                copy = mapOf(
                    "en" to CampaignCopy(
                        eyebrow = "Summer refresh",
                        subheadline = "Small treats for long summer days.",
                        cta = "Shop now",
                        legal = "Larkwell is a fictional brand."
                    ),
                    "es-MX" to CampaignCopy(
                        eyebrow = "Verano Larkwell",
                        subheadline = "Pequeños gustos para los largos días de verano.",
                        cta = "Compra ahora",
                        legal = "Larkwell es una marca ficticia."
                    )
                ),
                createdAt = now,
                updatedAt = now
            )
        }
    )
}

internal fun goldenMorningsSeed(examples: Path): CampaignSeed {
    val migasolBrief = loadBrief(examples.resolve("migasol").resolve("brief.json"))
    val syrup = migasolBrief.products.firstOrNull { it.id == "maple-style-syrup" }
        ?: throw SeedException(
            "examples/migasol/brief.json has no product maple-style-syrup, which the Golden Mornings campaign needs."
        )

    val products = listOf(
        Product(
            "hot-cake-mix",
            "MigaSol Classic Pancake Mix",
            "A classic pancake mix in a premium 500 g cream and golden-yellow retail carton."
        ),
        syrup
    )

    return CampaignSeed(
        productNames = products.associate { it.id to it.name },
        campaign = { now, formatIds ->
            Campaign(
                id = "migasol-golden-mornings",
                name = "Golden Mornings",
                brandId = "migasol",
                templateId = "arch",
                seeded = true,
                brief = BriefFields(
                    market = Market("Mexico", "es-MX"),
                    audience = "Adults aged 25 to 45 who enjoy convenient and comforting breakfast products",
                    message = "Make mornings golden",
                    translations = mapOf("es-MX" to "Dale un toque dorado a tus mañanas"),
                    products = products
                ),
                formatIds = formatIds,
                copy = mapOf(
                    "en" to CampaignCopy(
                        eyebrow = "New in Mexico",
                        subheadline = "Breakfast favorites, ready in minutes.",
                        cta = "Find a store",
                        legal = "MigaSol is a fictional brand created for this demonstration.",
                        badge = listOf("New")
                    ),
                    "es-MX" to CampaignCopy(
                        eyebrow = "Nuevo en México",
                        subheadline = "Tus favoritos del desayuno, listos en minutos.",
                        cta = "Encuentra tu tienda",
                        legal = "MigaSol es una marca ficticia creada para esta demostración.",
                        badge = listOf("Nuevo")
                    )
                ),
                createdAt = now,
                updatedAt = now
            )
        }
    )
}
