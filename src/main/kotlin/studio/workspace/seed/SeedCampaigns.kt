package io.github.clacy44.creative.studio.workspace.seed

import io.github.clacy44.creative.pipeline.model.Market
import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.pipeline.model.loadBrief
import io.github.clacy44.creative.studio.campaign.model.BriefFields
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.CampaignCopy
import io.github.clacy44.creative.studio.design.DEFAULT_STANDARD_DESIGN
import java.nio.file.Path

/**
 * The demonstration campaigns, as data: the code below is the same for any brand folder. A campaign that is
 * [finishedLater] is seeded on its brand's standard design, with its pictures and no creatives; a step after the first
 * start gives it the design a model made for it and its creatives (SeedFinish.kt).
 */
internal class CampaignSeed(
    val campaign: (now: String, formatIds: List<String>) -> Campaign,
    val productNames: Map<String, String>,
    val finishedLater: Boolean = false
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
        ?: throw SeedException("examples/migasol/brief.json has no product maple-style-syrup, which the Golden Mornings campaign needs.")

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

internal fun turnItUpSeed(examples: Path): CampaignSeed {
    val folder = examples.resolve("scorchline")
    val brief = loadBrief(folder.resolve("brief.json"))

    return CampaignSeed(
        productNames = brief.products.associate { it.id to it.name },
        finishedLater = true,
        campaign = { now, formatIds ->
            Campaign(
                id = brief.campaignId,
                name = "Turn It Up",
                brandId = "scorchline",
                objective = "Get two new small-batch sauces onto grill tables for the summer season.",
                templateId = DEFAULT_STANDARD_DESIGN,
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
                        eyebrow = "Small batch, big heat",
                        subheadline = "Fermented chilies and nothing else to hide behind.",
                        cta = "Grab a bottle",
                        legal = "Scorchline is a fictional brand. Handle with respect.",
                        badge = listOf("Fermented 30 days")
                    ),
                    "pt-BR" to CampaignCopy(
                        eyebrow = "Pequenos lotes, muito calor",
                        subheadline = "Pimentas fermentadas e nada para esconder o sabor.",
                        cta = "Pegue sua garrafa",
                        legal = "A Scorchline é uma marca fictícia. Use com moderação.",
                        badge = listOf("Fermentado por 30 dias")
                    )
                ),
                createdAt = now,
                updatedAt = now
            )
        }
    )
}

internal fun ownTheClimbSeed(examples: Path): CampaignSeed {
    val folder = examples.resolve("strideon")
    val brief = loadBrief(folder.resolve("brief.json"))

    return CampaignSeed(
        productNames = brief.products.associate { it.id to it.name },
        finishedLater = true,
        campaign = { now, formatIds ->
            Campaign(
                id = brief.campaignId,
                name = "Own the Climb",
                brandId = "strideon",
                objective = "Launch the new season trail shoes to committed runners.",
                templateId = DEFAULT_STANDARD_DESIGN,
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
                        eyebrow = "New season",
                        subheadline = "Grip that holds on wet rock and a ride built for the last kilometer.",
                        cta = "Find your pair",
                        legal = "Strideon is a fictional brand.",
                        badge = listOf("New 2027")
                    ),
                    "de-DE" to CampaignCopy(
                        eyebrow = "Neue Saison",
                        subheadline = "Halt auf nassem Fels und ein Laufgefühl für den letzten Kilometer.",
                        cta = "Dein Paar finden",
                        legal = "Strideon ist eine fiktive Marke.",
                        badge = listOf("Neu 2027")
                    )
                ),
                createdAt = now,
                updatedAt = now
            )
        }
    )
}

internal fun skinSimplifiedSeed(examples: Path): CampaignSeed {
    val folder = examples.resolve("veil-lab")
    val brief = loadBrief(folder.resolve("brief.json"))

    return CampaignSeed(
        productNames = brief.products.associate { it.id to it.name },
        finishedLater = true,
        campaign = { now, formatIds ->
            Campaign(
                id = brief.campaignId,
                name = "Skin Simplified",
                brandId = "veil-lab",
                objective = "Introduce two single-active serums to buyers who distrust long ingredient lists.",
                templateId = DEFAULT_STANDARD_DESIGN,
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
                        eyebrow = "Dermatologist tested",
                        subheadline = "One active, one purpose, nothing you do not need.",
                        cta = "Discover the serum",
                        legal = "Veil Lab is a fictional brand. Results vary.",
                        badge = listOf("Fragrance free")
                    ),
                    "es-ES" to CampaignCopy(
                        eyebrow = "Probado dermatológicamente",
                        subheadline = "Un activo, un propósito y nada que no necesites.",
                        cta = "Descubre el sérum",
                        legal = "Veil Lab es una marca ficticia. Los resultados pueden variar.",
                        badge = listOf("Sin perfume")
                    )
                ),
                createdAt = now,
                updatedAt = now
            )
        }
    )
}
