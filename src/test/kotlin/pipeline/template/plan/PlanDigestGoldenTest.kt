package io.github.clacy44.creative.pipeline.template.plan

import io.github.clacy44.creative.studio.store.templateDigest
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Written before the plan language gained the words circle, ring, archOutlined, circle and circleOutlined, and pinned to what the compiler
 * gave then. A stored layout is read again on every lookup and is unusable when the digest of its compiled template changes
 * (LayoutStore.kt), so every plan on file must keep compiling to the same bytes: the text [encodeTemplate] writes, and the digest the store
 * takes of the template. The four built-in plans are not here: they are changed on purpose to use the new words, and BuiltInPlanTest holds them.
 */
class PlanDigestGoldenTest {
    // good-arch-and-sun and owner-run-arch-window-three-rows-tall were re-pinned when the wide and strip shapes took the plan's landscape colours (PlanBanner.kt): their
    // landscape ground and button colours are not the arch family's (surface and accent), so only their wide and strip layouts changed (before the padding below).
    // Every plan here was pinned again when the compiler began to pad the words (PlanInsets.kt, a fifth of a cell: TEXT_PADDING_CELLS): each has a text, legal or button area whose side
    // lies inside the artboard on the line of a panel's or the picture window's edge, so that side of its text column, legal line or button box moved in (a fade counts by its solid edge
    // only, not by where its solid half ends). Measured: with the padding at 0.0 each plan compiles to the bytes it was pinned to before the padding, except the three named next.
    // decor-framed-print-with-offset-shadow-and-bands is the third plan whose wide and strip shapes took the plan's landscape colours (PlanBanner.kt, with good-arch-and-sun and
    // owner-run-arch-window-three-rows-tall above): its landscape ground is accent and its button primary, the diagonal family's own are primary and accent, so its wide and strip
    // layouts are drawn in the plan's colours. With the padding at 0.0 and the banner colours turned off its bytes are the pin of before (968492fe...).
    // Every plan here was pinned again when words that touch another area of words were padded (PlanInsets.kt, case (d)): in each plan the text column sits directly above the legal line
    // (or beside the button or the legal line), and the two now move the sides they share in by a fifth of a cell each, so the proof's spacing rule (copy too close: cta and legal) never finds
    // them a few pixels apart. The legal line keeps its own top and bottom: only the area above it (or the button) moves its side in. A stored design is read again against its digest, so each
    // stored plan of these shapes is proved again when it is next read.
    private val pinned = mapOf(
        "src/main/resources/layouts/example-plan.json" to ("60cc791cb8ce6a14c8ae4e7a89fc331ca896209d1aef74123a02e9534d2eade3" to "621b06c601891a2ceabce984f71beb78571cb15ccae59e599dfc619c6cea77ff"),
        "src/test/resources/layout-plans/good-arch-and-sun.json" to ("46fa3471212f23dd8c59fed6fc0fee63f83ce847e60661482319c63bdb5faf6c" to "2d27c01f22df1e988ed047c1804b5bb122ef2802b8069739cdcbc1e6b2d1eb9e"),
        "src/test/resources/layout-plans/good-edge-to-edge.json" to ("06d56b6020ed3f84efa47d403a2836e53029798452f915390750ff992258e70a" to "c7c97faf5384dfd83f9f8a6e0d5ecbf9586bd1e32d9a02ae859026d58677a1e9"),
        "src/test/resources/layout-plans/owner-run-arch-window-three-rows-tall.json" to ("b74e8bb7fa7c51e484745b4a9fdfab8e06d22ccc93482501ad94c97c55344bb8" to "9471446b64852310c513cf0969ca82606ce20caca39edf58142daf486c249068"),
        "src/test/resources/layout-plans/owner-run-opaque-panel-over-half-the-product.json" to ("a953b80c6ccddad5d6752679a19a8d6096bd78ea0c91cb6eac25065b61819572" to "4ed920783669ff11ef2b887aad6bfdded882db8dfc30d734b382d4e77a7e9fff"),
        "src/test/resources/layout-plans/owner-run-product-cut-to-a-strip.json" to ("36d645f10314a414f8e0f08b8af5b3b68482c93e9cd03992b9a53958045c531f" to "774c6bad1373d04c4ca4ef1699d3dbee669955d57454b8787a023cae5bf1f4a6"),
        // The two built-in plans as they were before they were changed to use the new words; pinned after the new words were added, with the compiler paths of the old words untouched.
        "src/test/resources/layout-plans/built-in-arch-before-the-new-words.json" to ("c14e65e99c873b394db9a69015a7d146d05305c7e33a8e8054ce395f83d174d4" to "7d92feecc210bfa3a641f269111cf79b4b09ff0f9853934486e47eba0bed2bf7"),
        "src/test/resources/layout-plans/built-in-orbit-before-the-new-words.json" to ("a297af78548c2e3c56ed6a2413121c04ed911ec2feea58e000a66120a34a9e79" to "5d4d12340c4e0b1375fefe124f87c50ff47e044d9a4dd6dfc703e788d03f465b"),
        "src/test/resources/layout-answers/real-2026-12-06-colour-frame.json" to ("1480f67dd8a6dedd1a64db99d78a41ca05f60648bc78da662cd799e0c416e924" to "7d6452bc308ebcb3cba4a3c493e582896a00dce4bd1684ba3fff9a1d55705c60"),
        "src/test/resources/layout-answers/real-2026-12-06-picture-lead.json" to ("c1dfcb7fd91b5f8ea843f6e824b9cf4291ef5d982e9aad6df960f247cf3f22db" to "b2716adf9d3433a2479c3861e001edaf0c27df0ef665cdb63e863339ba0397cb"),
        // The plans written by hand for the decoration words (PlanDecorTest): pinned when they were written. The outlines plan and the framed print were pinned again when a panel of each
        // that drew its line across the product (the line rule, PlanLineRuleTest) was moved or made smaller in the shapes that the rule refused; no other panel or shape changed.
        "src/test/resources/layout-plans/decor-diagonal-bands-corners-and-triangle.json" to ("eaf1ebe3167ccd4ccb8a394928f6f4424f62567e59f0500b50ee525d1380053b" to "43420ae7da9ef1671f70619bdf72e54a7dfe70ad38045162c790fd44588f152b"),
        "src/test/resources/layout-plans/decor-fade-under-words-over-a-tinted-photograph.json" to ("6c44b142f517cda664f911c702dccdc8fe0859127195a67728ad2cc7d3a7f581" to "6ffca7208ba84e6f6fb9b5b92135f03773a433db0273767fca56bfaede49aae0"),
        "src/test/resources/layout-plans/decor-outlines-and-concentric-arcs-on-a-cream-page.json" to ("96f43f7acab825d03972a78b4b1048b99da94aa928b231bbd634b3ce0b9bd848" to "c906397a24d0bf84b0a3612908ffe15a8316c3c3265224eed39e18768d186b9d"),
        "src/test/resources/layout-plans/decor-framed-print-with-offset-shadow-and-bands.json" to ("f4f1cee22020f83addbf8c077afdf90eaf84f4e8c5696226f186ee41e987e43b" to "cd794cdcde601e6b21bbdd3491631ce6ec62c0a1ea2487cf57dcb7e69c4ee41e"),
        // The plan that uses every texture mark word (leanRight, dots, hatch, ... chevrons; PlanMarksFixtureTest): pinned when it was merged with the padding of words, so that the marks it draws
        // compile to the same bytes from now on.
        "src/test/resources/layout-plans/marks-every-word.json" to ("618ef5b766b61290fc11239beeb825a9b4e95a3935828e8f5cfa9bd8dfef6203" to "574e603f7cd000edb92bdbeb39d3996b0916ba1aced3fc30b5a206ab4531052f"),
        "src/test/resources/layout-answers/real-2026-12-06-word-lead.json" to ("f9273c5a5c2f1840325408bcbcfe39b266a6a3d5279f3a5c1b2cf78860da0426" to "b8dbe69cd9109f2f54b9b611d1174b6d3ffffe33ec8f6071715a7d4851c98f24"),
    )

    private fun sha256(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    /** The plan text of a file: the file itself, or the answer a recorded answer file holds. */
    private fun planTextOf(file: String): String {
        val text = Files.readString(Path.of(file))
        return if ("layout-answers" in file) Json.parseToJsonElement(text).jsonObject.getValue("answer").jsonPrimitive.content else text
    }

    @Test
    fun `every plan on file compiles to the same bytes and the same digest as before the new words`() {
        for ((file, expected) in pinned) {
            val plan = (decodePlan(planTextOf(file)) as PlanOk).value
            val template = (compilePlan(plan, "made-test") as PlanOk).value
            assertEquals(expected.first, sha256(encodeTemplate(template)), "$file bytes")
            assertEquals(expected.second, templateDigest(template), "$file digest")
        }
    }

    @Test
    fun `every plan file in the test resources has its digest pinned`() {
        val onFile = Files.list(Path.of("src/test/resources/layout-plans")).use { s -> s.map { it.toString().replace('\\', '/') }.sorted().toList() }
        assertEquals(emptyList(), onFile.filter { it !in pinned }, "a plan file with no pinned digest: add it to the map above")
    }
}
