package io.github.clacy44.creative.studio.picture.photoroom

import io.github.clacy44.creative.pipeline.generate.GeneratorName
import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.generate.photoroom.PHOTOROOM_KEY_SETTING
import io.github.clacy44.creative.pipeline.generate.photoroom.PhotoroomCall
import io.github.clacy44.creative.pipeline.generate.photoroom.PhotoroomStub
import io.github.clacy44.creative.pipeline.generate.placeholder.PlaceholderImageGenerator
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.photographExamples
import io.github.clacy44.creative.studio.production.FakeGenerator
import io.github.clacy44.creative.studio.stubTokens
import io.github.clacy44.creative.studio.testCatalog
import io.github.clacy44.creative.studio.workspace.Workspace
import io.github.clacy44.creative.studio.workspace.seed.seedIfNeeded
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking

/** The key of every Photoroom test: made up, and only ever sent to a server of this machine. */
const val PHOTOROOM_TEST_KEY = "7c4e1b9a-2f60-48d3-b5a1-e90d3c7f1a26"

/** The product whose photograph is a scene, which the studio's own cut-out refuses. */
const val SCENE_PRODUCT = "citrus-sparkling-water"

/** The color of an opaque pixel of a stand-in answer: nothing of it may reach a cut-out. */
const val ANSWER_COLOR = 0xFF00FF

/**
 * A studio on a workspace seeded from the photographs of the examples, whose calls to Photoroom go to [stub] (a server of
 * this machine) and whose picture providers are [make] (the real ones are never built, so nothing can call out). The
 * settings are [settings]: the made-up Photoroom key by default, none when an empty map is given. [examples] is the folder
 * the first start seeds from, and [workspace] is where the studio keeps what it makes.
 */
fun photoroomApp(
    dir: Path,
    stub: PhotoroomStub,
    settings: Map<String, String> = mapOf(PHOTOROOM_KEY_SETTING to PHOTOROOM_TEST_KEY),
    make: (GeneratorName) -> ImageGenerator = { FakeGenerator(id = it.flag) },
    examples: Path = photographExamples,
    workspace: Workspace = Workspace(dir.resolve("workspace"))
): StudioApp {
    val app = StudioApp(
        StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, examples),
        settings,
        workspace = workspace,
        catalog = testCatalog,
        tokensFor = ::stubTokens,
        generatorFactory = { name, _ -> if (name == GeneratorName.PLACEHOLDER || name == null) PlaceholderImageGenerator() else make(name) },
        layoutWriterFactory = { _, _, _ -> error("no layout writer in a Photoroom test") },
        photoroomCall = PhotoroomCall(stub.segmentUrl, 5.seconds)
    )
    runBlocking { seedIfNeeded(app) }

    return app
}

/** The size of the original of [asset]. */
fun StudioApp.sizeOf(asset: Asset): Pair<Int, Int> {
    val image = ImageIO.read(ByteArrayInputStream(assets.readOriginal(asset)))

    return image.width to image.height
}

/** The asset that is the photograph of [productId]. */
fun StudioApp.photographOf(productId: String = SCENE_PRODUCT): Asset = assets.all().first { it.productId == productId }

/**
 * A picture of [width] by [height] as Photoroom answers: one opaque block in the middle (the color of [ANSWER_COLOR]),
 * and nothing anywhere else.
 */
fun answerPng(width: Int, height: Int): ByteArray {
    val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    val g = image.createGraphics()
    g.color = Color(ANSWER_COLOR)
    g.fillRect(width * 3 / 10, height * 2 / 10, width * 4 / 10, height * 6 / 10)
    g.dispose()

    return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
}

/** A picture of [width] by [height] with nothing kept: every pixel see-through. */
fun transparentAnswerPng(width: Int, height: Int): ByteArray {
    val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)

    return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
}

/** A picture of [width] by [height] with no see-through part, as a 200 that cannot be a mask would hold. */
fun opaquePng(width: Int, height: Int): ByteArray {
    val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    val g = image.createGraphics()
    g.color = Color(ANSWER_COLOR)
    g.fillRect(0, 0, width, height)
    g.dispose()

    return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
}
