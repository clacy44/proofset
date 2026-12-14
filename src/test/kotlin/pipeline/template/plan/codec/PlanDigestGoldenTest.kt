package io.github.clacy44.creative.pipeline.template.plan.codec

import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.encodeTemplate
import io.github.clacy44.creative.studio.design.store.templateDigest
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Written before the plan language gained the words circle, ring, archOutlined, circle and circleOutlined, and pinned
 * to what the compiler gave then. A stored layout is read again on every lookup and is unusable when the digest of its
 * compiled template changes (LayoutStore.kt), so every plan on file must keep compiling to the same bytes: the text
 * [encodeTemplate] writes, and the digest the store takes of the template. The four built-in plans are not here: they
 * are changed on purpose to use the new words, and BuiltInPlanTest holds them.
 */
class PlanDigestGoldenTest {
    // good-arch-and-sun and recorded-run-arch-window-three-rows-tall were re-pinned when the wide and strip shapes took
    // the plan's landscape colors (PlanBanner.kt): their landscape ground and button colors are not the arch family's
    // (surface and accent), so only their wide and strip layouts changed (before the padding below). Every plan here
    // was pinned again when the compiler began to pad the words (PlanInsets.kt, a fifth of a cell: TEXT_PADDING_CELLS):
    // each has a text, legal or button area whose side lies inside the artboard on the line of a panel's or the picture
    // window's edge, so that side of its text column, legal line or button box moved in (a fade counts by its solid
    // edge only, not by where its solid half ends). Measured: with the padding at 0.0 each plan compiles to the bytes
    // it was pinned to before the padding, except the three named next. decor-framed-print-with-offset-shadow-and-bands
    // is the third plan whose wide and strip shapes took the plan's landscape colors (PlanBanner.kt, with
    // good-arch-and-sun and recorded-run-arch-window-three-rows-tall above): its landscape ground is accent and its button
    // primary, the diagonal family's own are primary and accent, so its wide and strip layouts are drawn in the plan's
    // colors. With the padding at 0.0 and the banner colors turned off its bytes are the ones it was pinned to before (968492fe...).
    // Every plan here was pinned again when words that touch another area of words were padded (PlanInsets.kt, case
    // (d)): in each plan the text column sits directly above the legal line (or beside the button or the legal line),
    // and the two now move the sides they share in by a fifth of a cell each, so the proof's spacing rule (copy too
    // close: cta and legal) never finds them a few pixels apart. The legal line keeps its own top and bottom: only the
    // area above it (or the button) moves its side in. A stored design is read again against its digest, so each stored
    // plan of these shapes is proved again when it is next read. Pinned again when the compiler began to set
    // `virtualFrame` on the template it writes (the story is laid out at its virtual frame, StoryFrame.kt). The flag is
    // written only when true, so a built-in family template keeps its bytes (BuiltInPlanTest, LayoutGoldenAnswersTest)
    // and only a compiled plan gained it: every plan here has `"virtualFrame":true` once, after its layouts. A stored
    // design is read again against its digest, so each is proved again, at the story, the next time it is read
    // (LayoutStore.kt). decor-framed-print-with-offset-shadow-and-bands: the triangle outline of its tall layout is
    // drawn 2 by 2 cells, not 3 by 3, so that its line does not cross the product in the half-page, the tall shape
    // alone since the story is a square size (PlanLineRuleTest); its pin is of that plan. Pinned again when the size
    // word's headline ceiling went one step higher (PlanCompiler.kt, headlineItem): every plan's compiled headline
    // style gained its headroom and a larger maximum, so each template's bytes and digest changed and nothing else did
    // (PlanHeadlineCeilingTest holds that no build is worse). A stored design is proved again when it is next read.
    // Every plan here was pinned again when the wide and strip shapes compiled from a plan began to carry bannerPicture
    // (Template.kt, BannerShare.kt): wide and strip shapes compiled from a plan carry bannerPicture, the least share of
    // the width the engine asks the picture to take, so only those two shapes of each plan changed and every stored
    // design is proved again when it is next read. Pinned again when a pill badge came to hug its words
    // (LayoutEngine.kt, hugBox): a plan's pill badge compiles with "hug": true. Pinned again on the merge of the two
    // changes above with the banner picture share and the hugging pill: each plan carries all of them at once, so each
    // pin is of the merged compiler. Pinned again on the merge of the small-headline check and the size word's
    // higher headline ceiling with the change that recomposed the tall shapes, the story frame and the product-clear
    // rail: every compiled plan carries the headline headroom, the banner picture share, the hugging pill and the
    // virtual frame at once, so each pin is of the merged compiler. Nothing else about a plan changed: the plan files
    // are untouched.
    // The four plans of the diagonal family (example-plan, decor-diagonal-bands-corners-and-triangle,
    // decor-framed-print-with-offset-shadow-and-bands and marks-every-word) were pinned again when the family's panel
    // came to end on the middle line of its stripe (diagonal.json, DiagonalSeamTest). A plan of that family takes its
    // wide and strip shapes from the family, so the two points of the panel that lie on the stripe moved in those two
    // shapes of each plan (four numbers a plan) and nothing else did; with the family as it was, every plan here still
    // compiles to its earlier pin. A stored design of the family is proved again when it is next read (LayoutStore.kt).
    private val pinned = mapOf(
        "src/main/resources/layouts/example-plan.json" to ("f26f6d31ed8e32e52cdd0d11eb81fd3e42a149647c177d1196e2c2c40d69e0e5" to "8a0729686398cdb9bff0a574fa268c14930802a44552727ad0ae232501b85589"),
        "src/test/resources/layout-plans/good-arch-and-sun.json" to ("ac0dc9310fde4423eaf2a703a70d12eee6ca0f1cf397fae7009aadfc920dcb55" to "2ff9a3c3b85218e19ab0b079809d22c7506395233ce39ff5c2c45536ac977eeb"),
        "src/test/resources/layout-plans/good-edge-to-edge.json" to ("e7e3069d7756d1e1125faea7c9477b47dd4658dbc096f1f7cf28cae2422dddc2" to "a40082458b94e9960d812d451c54d357083412bebf4ef506833205ac0ec2449a"),
        "src/test/resources/layout-plans/recorded-run-arch-window-three-rows-tall.json" to ("3611c61b11c49d8fff238377e49d11a429a0e9fdbe8341568aa4e9c97241d33d" to "a99bb2b078f2e90d3e7ed7964163e7f664bed25cb12822884085438bd71f5233"),
        "src/test/resources/layout-plans/recorded-run-opaque-panel-over-half-the-product.json" to ("21854fafd7aa0581066aa34313b4c40d444c696b0a94c3234c6f73298f81e718" to "6e9af6577f4ceb591833e46523849e6c5f19dc43784cbf51ec41930c39968594"),
        "src/test/resources/layout-plans/recorded-run-product-cut-to-a-strip.json" to ("bd5ce5b3af021e03611d2e5bde20f62e4c02713d895a88bf44a73b5d8c48f35c" to "6ca29b87e9fb0400d46fe38703696a679229dca18d60efeb60149a45ae28aaf5"),
        // The two built-in plans as they were before they were changed to use the new words; pinned after the new words
        // were added, with the compiler paths of the old words untouched.
        "src/test/resources/layout-plans/built-in-arch-before-the-new-words.json" to ("2b20fa32ff405fff080238b7e7d45016652a2ff9444d0d6671a67bc8a784cd87" to "966ce4d134f531fd67bce0b184c39b68b67e8fc950d0123687a087bcc0b0cfac"),
        "src/test/resources/layout-plans/built-in-orbit-before-the-new-words.json" to ("6905453e43b4af3b651e51f01137cfc85ab0df735647c8fc03cedfca9ff4ba75" to "542c9983a74a6e98c84c3e6f675f01239c32b1dea75736c53678964391b6e7b5"),
        "src/test/resources/layout-answers/real-2026-12-06-color-frame.json" to ("bce4ab825eebf416c51e8b6a808c5dcaeee4018f8cd82167ba552dc471b8a2f4" to "4c9717474ccc0e7efdcae2e4cf8c5ea0cfd60418cb97f42a4b07f1e928ede4f6"),
        "src/test/resources/layout-answers/real-2026-12-06-picture-lead.json" to ("90c4d13f145cb6b042c22a064a1653fb924003b9a22ffd185b65ed9877ac6215" to "07ea41ce646ab204f78dbbe4d1fde8fcf62970be119d3da5c85d51b46841af8d"),
        // The plans written by hand for the decoration words (PlanDecorTest): pinned when they were written. The
        // outlines plan and the framed print were pinned again when a panel of each that drew its line across the
        // product (the line rule, PlanLineRuleTest) was moved or made smaller in the shapes that the rule refused; no
        // other panel or shape changed.
        "src/test/resources/layout-plans/decor-diagonal-bands-corners-and-triangle.json" to ("b49872d669271a0d5b2afc3dff293e0f18d1ac29c472881fcaa49fb91a321034" to "68174e80dad8cdccc3b1f42dc528731f419d8536096504de8d52e9016af8f260"),
        "src/test/resources/layout-plans/decor-fade-under-words-over-a-tinted-photograph.json" to ("d43eb42b7e0a0b866cc532a4db7e44fb4c0a907f89b83b2ebb52a9ac68fcc0a9" to "d39eb6607f68bdb6e210e762c6d9c5029ac58d8302e62fe17a8b886863a83f8e"),
        "src/test/resources/layout-plans/decor-outlines-and-concentric-arcs-on-a-cream-page.json" to ("f5154de2d8bb99276967e401fa097ca2206a4644c648798612d12ad38d85d69b" to "5c6474cb8263900fec73dcbe499efa19ab7f07cf0402a331fc9aeadc0f84cb62"),
        "src/test/resources/layout-plans/decor-framed-print-with-offset-shadow-and-bands.json" to ("a0fb63131be43eeccb3838b2c77b3a37f4b109db7d9a8836f4930cbd43d59340" to "3c20982e0861fa3b2bbeb68fa14391f0ab4203d057abe40cbc894a5dd9a192f3"),
        // The plan that uses every texture mark word (leanRight, dots, hatch, ... chevrons; PlanMarksFixtureTest):
        // pinned when it was merged with the padding of words, so that the marks it draws compile to the same bytes
        // from now on.
        "src/test/resources/layout-plans/marks-every-word.json" to ("b5a8a35bd0d92f9dac36155eb9f8003347a937849aa4f8419fce75bf1ab7ab22" to "60d4e7d301b43515ffa4f261648cd648c1271385c1dc6309cbf7c07b7a88c37b"),
        "src/test/resources/layout-answers/real-2026-12-06-word-lead.json" to ("9be0c1e63386bfaa3fcdfba8f3012e2d7785e4f000afb426cafe83ec645afd12" to "e946ef8ca3d44b076260e393f7f8b66e921d8424fc89ac9874577c31ec710447")
    )

    private fun sha256(text: String) = MessageDigest
        .getInstance("SHA-256")
        .digest(text.toByteArray())
        .joinToString("") { "%02x".format(it) }

    /** The plan text of a file: the file itself, or the answer a recorded answer file holds. */
    private fun planTextOf(file: String): String {
        val text = Files.readString(Path.of(file))
        return if ("layout-answers" in file) Json.parseToJsonElement(text).jsonObject.getValue("answer").jsonPrimitive.content else text
    }

    @Test
    fun `every plan on file compiles to the same bytes and the same digest as before the new words`() {
        for ((file, expected) in pinned) {
            val plan = (decodePlan(planTextOf(file)) as PlanResult.Ok).value
            val template = (compilePlan(plan, "made-test") as PlanResult.Ok).value
            assertEquals(expected.first, sha256(encodeTemplate(template)), "$file bytes")
            assertEquals(expected.second, templateDigest(template), "$file digest")
        }
    }

    @Test
    fun `every plan file in the test resources has its digest pinned`() {
        val onFile = Files.list(Path.of("src/test/resources/layout-plans")).use { s -> s
            .map { it.toString().replace('\\', '/') }
            .sorted()
            .toList() }
        assertEquals(
            emptyList(),
            onFile.filter { it !in pinned },
            "a plan file with no pinned digest: add it to the map above"
        )
    }
}
