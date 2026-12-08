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
 * Written before the plan language gained the words circle, ring, archOutlined, circle and circleOutlined, and pinned
 * to what the compiler gave then. A stored layout is read again on every lookup and is unusable when the digest of its
 * compiled template changes (LayoutStore.kt), so every plan on file must keep compiling to the same bytes: the text
 * [encodeTemplate] writes, and the digest the store takes of the template. The four built-in plans are not here: they
 * are changed on purpose to use the new words, and BuiltInPlanTest holds them.
 */
class PlanDigestGoldenTest {
    // good-arch-and-sun and owner-run-arch-window-three-rows-tall were re-pinned when the wide and strip shapes took
    // the plan's landscape colours (PlanBanner.kt): their landscape ground and button colours are not the arch family's
    // (surface and accent), so only their wide and strip layouts changed (before the padding below). Every plan here
    // was pinned again when the compiler began to pad the words (PlanInsets.kt, a fifth of a cell: TEXT_PADDING_CELLS):
    // each has a text, legal or button area whose side lies inside the artboard on the line of a panel's or the picture
    // window's edge, so that side of its text column, legal line or button box moved in (a fade counts by its solid
    // edge only, not by where its solid half ends). Measured: with the padding at 0.0 each plan compiles to the bytes
    // it was pinned to before the padding, except the three named next. decor-framed-print-with-offset-shadow-and-bands
    // is the third plan whose wide and strip shapes took the plan's landscape colours (PlanBanner.kt, with
    // good-arch-and-sun and owner-run-arch-window-three-rows-tall above): its landscape ground is accent and its button
    // primary, the diagonal family's own are primary and accent, so its wide and strip layouts are drawn in the plan's
    // colours. With the padding at 0.0 and the banner colours turned off its bytes are the pin of before (968492fe...).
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
    // pin is of the merged compiler. Pinned again on the merge of lane-w1 (the small-headline check, the size word's
    // higher headline ceiling) with the lane that recomposed the tall shapes, the story frame and the product-clear
    // rail: every compiled plan carries the headline headroom, the banner picture share, the hugging pill and the
    // virtual frame at once, so each pin is of the merged compiler. Nothing else about a plan changed: the plan files
    // are untouched.
    private val pinned = mapOf(
        "src/main/resources/layouts/example-plan.json" to ("cb6175b42434cadca41eb3ec123dd1ef0b4aae9a54140a90590c8a70310695b2" to "c815880dbc0ef1951b59d9d7cbc99c056758e9bdef7258134640b21fb3cbd312"),
        "src/test/resources/layout-plans/good-arch-and-sun.json" to ("7273a382b5e51387f792c3cb3953a67b5870d77c20783db74befe24dfd4019dc" to "f9a23a3ffd5d5d80853663a14ed98ecd686c0c3e1a9ee321965f75eb3e88ac0c"),
        "src/test/resources/layout-plans/good-edge-to-edge.json" to ("89f6a54be814191170e7e615cf92dd322965dd9e9be2ae52e7938f12afbe6a2b" to "011bbed2ae84bcb3016a1bcf02f4069b017257d004846a0db8eed31f9d159395"),
        "src/test/resources/layout-plans/owner-run-arch-window-three-rows-tall.json" to ("10b3fddd724260e35a4b8546b04341ce3961b5dfc8fcb7b242b4d5b96800687d" to "29055491b98a51fdb98e2e88d0301f817be57ae8bcec8b7fb3eea2fa0f955d86"),
        "src/test/resources/layout-plans/owner-run-opaque-panel-over-half-the-product.json" to ("198abe08fdc67a73748275547d114b1cd31feb6f1108914268ca78d11b5cf935" to "7a0df6b0555b3d1d52ac17807d8c96f5f80a8f7c029fc6dcf79d8f4d05467caa"),
        "src/test/resources/layout-plans/owner-run-product-cut-to-a-strip.json" to ("1ff1afdb19562ecd24ab21b3dd7590e2ceda5e66ae545a46d015890040a2e85a" to "b3b8ce4610c7f9261237331125efd885dbc09f6191b5e4b548a5e630c3221807"),
        // The two built-in plans as they were before they were changed to use the new words; pinned after the new words
        // were added, with the compiler paths of the old words untouched.
        "src/test/resources/layout-plans/built-in-arch-before-the-new-words.json" to ("2b20fa32ff405fff080238b7e7d45016652a2ff9444d0d6671a67bc8a784cd87" to "966ce4d134f531fd67bce0b184c39b68b67e8fc950d0123687a087bcc0b0cfac"),
        "src/test/resources/layout-plans/built-in-orbit-before-the-new-words.json" to ("6905453e43b4af3b651e51f01137cfc85ab0df735647c8fc03cedfca9ff4ba75" to "542c9983a74a6e98c84c3e6f675f01239c32b1dea75736c53678964391b6e7b5"),
        "src/test/resources/layout-answers/real-2026-12-06-colour-frame.json" to ("d73949accadc9380db81092d5436ffe7b7d48d002077d9eddd61459b2e0ff490" to "fa6aa0d6a7dcf42cb266db4a3ca48a8eab8db970462f9e1394dff602e3d41544"),
        "src/test/resources/layout-answers/real-2026-12-06-picture-lead.json" to ("a85375bd0132d8a948f5e7609d126560631d9a625e702fa3a4cfe83db7d5d872" to "f828dacb179d307a8f24a980bc503e5b10a526185dfb3cfe918817d9d94ff4c6"),
        // The plans written by hand for the decoration words (PlanDecorTest): pinned when they were written. The
        // outlines plan and the framed print were pinned again when a panel of each that drew its line across the
        // product (the line rule, PlanLineRuleTest) was moved or made smaller in the shapes that the rule refused; no
        // other panel or shape changed.
        "src/test/resources/layout-plans/decor-diagonal-bands-corners-and-triangle.json" to ("7f42df487fb0608ee942cfcce35938dfa5a2285b5a8f9a695e0c9ec9d982fab7" to "f7a57c258539c2c8cd0abcbef463be49bb22266f010350ad16b810af49219ef9"),
        "src/test/resources/layout-plans/decor-fade-under-words-over-a-tinted-photograph.json" to ("b963eef12d2ea80b619e261f3667216bcd0a73f160bf84b53ff751b960879529" to "f6877bebff58d76aba182f46491ad8a39fc1318cfa27763c95ba307d9033f9c8"),
        "src/test/resources/layout-plans/decor-outlines-and-concentric-arcs-on-a-cream-page.json" to ("f5154de2d8bb99276967e401fa097ca2206a4644c648798612d12ad38d85d69b" to "5c6474cb8263900fec73dcbe499efa19ab7f07cf0402a331fc9aeadc0f84cb62"),
        "src/test/resources/layout-plans/decor-framed-print-with-offset-shadow-and-bands.json" to ("aff4610e335b0f2485b1629eb0b6096773f46eb7bfc5ae60b1a85145b699d349" to "82e94c15027848ed6c268511c3fccf8562624e116b850f4708e14f8a03494b04"),
        // The plan that uses every texture mark word (leanRight, dots, hatch, ... chevrons; PlanMarksFixtureTest):
        // pinned when it was merged with the padding of words, so that the marks it draws compile to the same bytes
        // from now on.
        "src/test/resources/layout-plans/marks-every-word.json" to ("0228d77933d5db716355f1a7137cf9a9bc833194c9e8e449da8ad1ebd0ab7009" to "ef5e4a7621367437169504c46347ec5e5572206ff39dcaf2d51b51f7b30ed249"),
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
            val plan = (decodePlan(planTextOf(file)) as PlanOk).value
            val template = (compilePlan(plan, "made-test") as PlanOk).value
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
