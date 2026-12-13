package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPictures
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureFindings
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureProblems
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** The first characters of the SHA-256 of [text], enough to tell one fitted plan from another. */
private fun digestOf(text: String): String =
    MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }.take(16)

/**
 * What the picture fit returns, recorded at the commit before the fit was made cheaper (the copy layout of a size is
 * fitted once per picture window): for each case, the digest of the plan [fitPlan] gives, of the shapes it changed, of the
 * picture rules' findings and sentences for it, and of the lines it leaves out or squeezes, once on the plan as the laws
 * expand and the studio mends it and once on the plan after the fit of the words, as the studio fits the pictures.
 * A change of the fit that moves a digest changes what the studio makes. Re-recorded when a logo over the photograph takes its
 * plate, a layer the picture rules see, which moved the plan digest of three photograph cases (ref-4-curve, ref-3-flash plain, ref-2-navy).
 * Re-recorded when Soft Arc's strip lays its photograph at an end of the frame and not in the middle, which moved the plan
 * digests of both ref-4-curve cases and the lines left out of its photograph case (one line less is left out); the other six cases did not move.
 * Re-recorded when in a strip with the photograph at the start the words and the button are no longer turned with the photograph, so that the
 * button follows the words in reading order, which moved the plan and the lines-left-out digests of both ref-4-curve cases again; the
 * stack's alignment at the story and the story of a photograph at the foot are not in these digests, and the only full
 * arrangement here, Navy, is already tinted, so the banner window's tone moved no case.
 * Re-recorded when a pack shot is never cut where a window of the plan's grammar can show it whole (PackWindowFit.kt), which moved
 * the plan, shapes, findings and problems digests of ref-2-navy's photograph case (its portrait window is narrowed so that the pack is whole);
 * the lines left out and the other seven cases did not move.
 * Re-recorded when the pack step takes the button into the words' column before it narrows a window, and a strip's
 * window may be one column wide, so the photograph case of every reference moved: the strip of ref-5-red, ref-4-curve and ref-3-flash is
 * laid again at one column (plan, shapes and findings digests; the cut at 970 by 90 is gone) and ref-2-navy's portrait is laid 7 rows
 * deep with the button in the column and its strip at one column (plan, shapes, findings, problems; its lines left out moved because the
 * portrait no longer squeezes its button). The lines left out of ref-4-curve moved too (its strip's words have room beside a one-column
 * window); the lines left out of ref-5-red and ref-3-flash did not. The cutout cases did not move.
 * Re-recorded when the pack step gives the story of a pack shot the rows that show the whole pack (TallStoryFit.kt), which
 * moved only ref-2-navy's photograph case: its tall class takes 5 story rows with the button in the words' column (plan and shapes digests,
 * and the findings and problems digests, since the story's cut is gone); its lines left out did not move, and no other case did.
 * Re-recorded on 2026-12-12, after the whole slow suite ran again for the first time in many changes: every case moved, for the reasons below, which
 * the digests recorded before did not include. Each cause was proved by arithmetic on today's fit, not by reading: the old digest of the lines left out is today's list with
 * the entries of the riders and of the strip's one-line headline removed (the recorded digest is found by removing exactly them), and the old digest of
 * the plan of ref-4-curve's cut-out is today's plan with the story's fields (foot, rows) reset. Per reference and kind, which component moved:
 *   ref-5-red photograph   plan, findings, problems, left  plan: the bands take the size of the references and riders are written differently (the
 *                                                         story's fields are not set, so not the story: reset gives the same digest); findings and problems: the check that nothing
 *                                                         lies under or within 3 percent of a line of words reports the square's rider 1 band, which the studio's own order
 *                                                         clears afterwards (the test at the end: the rider rungs thin it and slide it 35 to 20 percent); left: rider 3 left out with an
 *                                                         entry at five sizes and the strip's one-line headline (leaderboard subheadline, mobile-banner eyebrow)
 *   ref-5-red cutout       plan, findings, problems, left  as the photograph; left: the strip's one-line headline only (large-leaderboard and leaderboard subheadline); the words plan also
 *                                                         carries the story at the foot with 6 rows
 *   ref-4-curve photograph left                            the strip's one-line headline (leaderboard subheadline, mobile-banner eyebrow)
 *   ref-4-curve cutout     left, words plan                the strip's one-line headline (large-leaderboard and leaderboard subheadline); the words plan: the story at the foot, 6 rows
 *                                                         (the plan with the story's fields reset has the recorded digest)
 *   ref-3-flash photograph plan, left                      plan: as ref-5-red (bands, riders), and the words plan also the story at the foot, 6 rows, with its crop
 *                                                        ; left: four to five rider entries (riders thinned or left out with an entry) and the strip's one-line headline
 *   ref-3-flash cutout     plan, left                      as the photograph without the crop; the strip's entries are the large-leaderboard's and the leaderboard's
 *   ref-2-navy photograph  left                            the strip's one-line headline (leaderboard subheadline, mobile-banner eyebrow); no plan digest moved
 *   ref-2-navy cutout      left, words plan                the strip's one-line headline; the words plan's cause is not attributed: neither the story's fields nor a rider is set in it, so it is
 *                                                         a different choice of the stage's cells, with no single order named for it (left open)
 * Re-recorded on 2026-12-12 after the strips and the corner strokes changed. The components behind every digest (the plan, the shapes, the findings, the
 * problems and the lines left out) were written out once for the tree of the entry above and once for today's, and only these differences moved four cases;
 * the other twelve digests of the eight cases did not move. Each cause below was proved on today's tree: the first by the tree just before the strip that
 * gives way was merged, which still gives the old output, and the second by taking away the one change and getting the earlier output back exactly.
 *   ref-4-curve cutout, plain and words  left   the mobile banner's headline is no longer squeezed: a strip that gives way now lays its words beside the logo, sets
 *                                                its headline in the set's case and takes the larger of one line and two, so "mobile-banner squeezed headline" is gone
 *                                                from the lines left out; no plan moved
 *   ref-3-flash photograph and cutout    left   a corner stroke that moves keeps off the other riders' strokes and the corners they ask for, so a rider is no longer left
 *                                                out where its stroke had no place: rider 2 at half-page, skyscraper and wide-skyscraper and rider 1 at social-portrait (the
 *                                                cut-out has the skyscraper, social-portrait and wide-skyscraper entries only)
 *   ref-3-flash photograph and cutout    words plan   because those riders are no longer left out, the fit of the words lays the skyscraper's picture one row deeper and its
 *                                                words one row shorter (picture rows 5 to 6, words 6 to 5), and the photograph case also draws that picture at the bottom at zoom 120
 *                                                where it was centered at 115
 * Re-recorded on 2026-12-12 when a strip of a directed design draws its photograph from the located product's box, so that the product stands whole in the strip's window
 * (seam/StripProduct.kt). It moved only ref-2-navy's photograph case, plain and words alike: the plan, the shapes and the lines left out; the findings and the problems did not move, and
 * neither did the other seven cases. The cause was proved on today's tree by taking away the one change (the strip's crop from the product's box) and getting the recorded digests back
 * exactly. What moved: the strip's picture is fitted two columns wide and not one (window at column 10 and not 11), at the center at zoom 145 and not at the bottom at zoom 140, with the
 * words' column and the button one column narrower; the large leaderboard's subheadline is now left out, and the mobile banner's eyebrow no longer is.
 *
 * The smallest sizes (a frame under 100 px high draws no eyebrow; the strip's one-line headline then keeps its room, so the leaderboard's and the large leaderboard's subheadline is no longer left out where an eyebrow now is): only the digest of the lines left out moved, in
 * all eight cases, plain and words alike; the plan, the shapes, the findings and the problems did not. Proved by the lines themselves, written out for the tree before and for this one: 40 lines were added, each "left out eyebrow" at the leaderboard, the large leaderboard or
 * the mobile banner, and 26 were taken away, each "left out subheadline" at the leaderboard or the large leaderboard; nothing else differs.
 *
 * The lines left out differ in five cases (ref-5-red photograph and cut-out, ref-4-curve photograph, ref-3-flash photograph and cut-out): the legal line is kept at the sizes where its room is found
 * (BuildOptions.legalRoom: a legal line that stands alone in a column too low for it at its floor takes the missing height from the free gap above it, down to the follow gap's floor), so it is no
 * longer among what is left out, and ref-3-flash no longer tells a moved stroke at the large rectangle. The words plan of ref-4-curve's photograph differs for the same line: the square keeps its 6
 * photograph cells, since 5 cells would leave the legal line out. Every plain plan, every shapes, findings and problems digest, ref-4-curve's cut-out and both ref-2-navy cases are the same with the
 * room on and off.
 */
@Tag("slow")
class PictureFitDigestTest {
    private val cases = wordsCases().filter { it.brand === exampleBrands.first() }

    private fun fitted(case: WordsCase, given: AcceptedPlan): String {
        val content = case.copy.getValue("en")
        val tokens = case.brand.tokens
        val fit = fitPlan(given, case.formats, content, tokens, exampleFonts, case.pictures)
        val template = fit.accepted.template
        val findings = pictureFindings(template, case.formats, content, tokens, exampleFonts, case.pictures)
        val problems = pictureProblems(template, case.formats, content, tokens, exampleFonts, case.pictures)
        val leftOut = case.formats.flatMap { format ->
            when (val built = buildDocument(template, format, content, tokens, exampleFonts)) {
                is BuildResult.Built -> built.document.origin?.let { origin ->
                    origin.dropped.map { "${format.id} left out ${it.slot}" } + origin.squeezed.map { "${format.id} squeezed ${it.slot}" }
                }.orEmpty()
                else -> listOf("${format.id} does not build")
            }
        }.toSet().sorted()

        return "plan=${digestOf(encodePlan(fit.accepted.plan))} shapes=${digestOf(fit.shapes.joinToString())} findings=${digestOf(findings.map { "${it.shape} ${it.kind}" }.sorted().joinToString())} problems=${digestOf(problems.joinToString("\n"))} left=${digestOf(leftOut.joinToString("\n"))}"
    }

    private fun lines(): List<String> = cases.map { case ->
        val words = fitLawWords(case.given, case.meter()).accepted

        "${case.name}: plain ${fitted(case, case.given)} | words ${fitted(case, words)}"
    }

    @Test
    fun `the fit of the pictures gives what was recorded for every reference and both kinds`() {
        assertEquals(recorded, lines())
    }

    /**
     * The finding the recorded digests of ref-5-red carry: after the fit the square's rider 1 band lies under or near a line of words. The studio's
     * own order does not leave it: the picture mend slides the band along the seam, thinner where the plan allows, and the picture rules then find nothing.
     */
    @Test
    fun `the red reference's band near the words at the square is cleared by the studio's own order`() {
        for (case in cases.filter { it.reference.file == "ref-5-red" }) {
            val content = case.copy.getValue("en")
            val tokens = case.brand.tokens
            val placed = fitPlan(fitLawWords(case.given, case.meter()).accepted, case.formats, content, tokens, exampleFonts, case.pictures)
            val before = pictureFindings(placed.accepted.template, case.formats, content, tokens, exampleFonts, case.pictures)

            assertTrue(before.any { it.shape == AspectClass.SQUARE && it.kind == Kind.WORDS_RIDER }, "positive control: ${case.name} has the finding after the fit: $before")

            val mended = checkNotNull(mendPictures(placed.accepted, case.formats, content, tokens, exampleFonts, case.pictures)) { "${case.name}: the picture mend gives nothing" }
            val after = pictureFindings(mended.accepted.template, case.formats, content, tokens, exampleFonts, case.pictures)

            assertEquals(emptyList(), after.map { "${it.shape} ${it.kind}" }, case.name)
            assertEquals(emptyList(), pictureProblems(mended.accepted.template, case.formats, content, tokens, exampleFonts, case.pictures), case.name)
            assertTrue(mended.mends.any { it.kind == MendKind.RIDER_SLID && it.shape == AspectClass.SQUARE }, "the band was slid at the square: ${mended.mends.map { it.kind }}")
        }
    }
}

/**
 * The lines [PictureFitDigestTest] expects, one for each case. A story with a product's cut-out stands its photograph at the top where that costs the words no line at the campaign's own copy, whatever the longest
 * copy loses there. Of the four references only the flash reference's cut-out stands at the top for this, so its words plan is the one that moves with the story. The red reference's cut-out words plan carries the story whose product stands on the band's line, because its box with the air is under the size floor; the others keep the story they had.
 */
private val recorded: List<String> = listOf(
    "ref-5-red migasol photograph: plain plan=3ec496eb2d937934 shapes=c94b263e66200177 findings=c0aecd0f8fbfa350 problems=28a9deb457167d24 left=9563268213b5fc65 | words plan=bd7bb95247012267 shapes=a4115034d4b9178e findings=c0aecd0f8fbfa350 problems=28a9deb457167d24 left=f26a2cdf3fd22d52",
    "ref-5-red migasol cutout: plain plan=4044013e9e2cd40a shapes=e3b0c44298fc1c14 findings=c0aecd0f8fbfa350 problems=28a9deb457167d24 left=667ea413e7d66e43 | words plan=6526e847e83566b1 shapes=e3b0c44298fc1c14 findings=c0aecd0f8fbfa350 problems=28a9deb457167d24 left=667ea413e7d66e43",
    "ref-4-curve migasol photograph: plain plan=8be8212ae66f650d shapes=a4115034d4b9178e findings=e3b0c44298fc1c14 problems=e3b0c44298fc1c14 left=8f080aaa32ba4d3d | words plan=9265a77176274a74 shapes=a4115034d4b9178e findings=e3b0c44298fc1c14 problems=e3b0c44298fc1c14 left=8f080aaa32ba4d3d",
    "ref-4-curve migasol cutout: plain plan=d5179d523ebd77c1 shapes=e3b0c44298fc1c14 findings=e3b0c44298fc1c14 problems=e3b0c44298fc1c14 left=cd428751a6144d9b | words plan=4e6dfdf04545e1a8 shapes=e3b0c44298fc1c14 findings=e3b0c44298fc1c14 problems=e3b0c44298fc1c14 left=cd428751a6144d9b",
    "ref-3-flash migasol photograph: plain plan=1b07ed1979ffd69c shapes=71d8a45fe91c2b58 findings=e3b0c44298fc1c14 problems=e3b0c44298fc1c14 left=59e02cf2862b4921 | words plan=a684b5d3fd5e2654 shapes=71d8a45fe91c2b58 findings=e3b0c44298fc1c14 problems=e3b0c44298fc1c14 left=59e02cf2862b4921",
    "ref-3-flash migasol cutout: plain plan=d6185d64c93ef585 shapes=e3b0c44298fc1c14 findings=e3b0c44298fc1c14 problems=e3b0c44298fc1c14 left=e29c4d5163f268c7 | words plan=472b73fd19f3483c shapes=e3b0c44298fc1c14 findings=e3b0c44298fc1c14 problems=e3b0c44298fc1c14 left=e29c4d5163f268c7",
    "ref-2-navy migasol photograph: plain plan=4d07781a6b169854 shapes=f21ce0c1197102ba findings=e3b0c44298fc1c14 problems=e3b0c44298fc1c14 left=a36fdb8d1b6b13d6 | words plan=1f7b1853e5e9a968 shapes=f21ce0c1197102ba findings=e3b0c44298fc1c14 problems=e3b0c44298fc1c14 left=a36fdb8d1b6b13d6",
    "ref-2-navy migasol cutout: plain plan=15c6e95e915fe6ab shapes=e3b0c44298fc1c14 findings=e3b0c44298fc1c14 problems=e3b0c44298fc1c14 left=1cd4bad092a06792 | words plan=4a4ba6dc90a4499e shapes=e3b0c44298fc1c14 findings=e3b0c44298fc1c14 problems=e3b0c44298fc1c14 left=1cd4bad092a06792"
)
