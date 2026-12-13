package io.github.clacy44.creative.pipeline.template.layout

/**
 * What a caller may hand to a build that changes nothing of what the studio draws when it is left out: a sink for the trace of the corner marks'
 * fit, the one-line try of a strip's headline and the spread of the words' gaps, which a test turns off to read what each does. Every field's default
 * is the real behavior, and the builder carries it for one build, so that nothing is switched for another. A build that needs one option
 * changed asks for a copy with that option alone named, so that a new option never has to be threaded through the others.
 */
internal data class BuildOptions(
    /** Where the corner marks write why each reach of each part was refused and where it fitted, and what the product took out; null writes nothing. */
    val cornerTrace: MutableList<String>? = null,
    /** Whether the strip of a directed template tries its headline on one line before it allows two (LayoutStacks.kt). */
    val oneLineStrips: Boolean = true,
    /** Whether the words of an upright directed frame share the height that is left between their gaps (WordsSpread.kt). */
    val spreadWords: Boolean = true,
    /** Where a strip writes each try of its headline's fit: what it was asked, the width the words were given and what refused it or took it; null writes nothing. */
    val stripTrace: MutableList<String>? = null,
    /** What the strip gives up to keep its headline in the set's case ([StripYield]); nothing by default. */
    val stripYield: StripYield = NO_YIELD,
    /** Whether a strip whose headline fell back to the family's type gives way to keep the set's case ([stripYielded]); a test turns it off to read what the strip did before. */
    val yieldStrips: Boolean = true,
    /** Whether a strip's picture is never narrower than [STRIP_PICTURE_FLOOR] ([buildAsDesigned]); a test turns it off to read what the strip did without the floor. */
    val floorStrips: Boolean = true,
    /** Whether a strip that gives way takes the larger headline of the tries that fit, one line or two ([stripFirstFit]); a test turns it off to read the first that fits. */
    val largerOfLines: Boolean = true,
    /** Where a build counts the builders it runs and the stacks it fits, for a test of what a strip costs; null counts nothing. */
    val counts: BuildCounts? = null,
    /** Whether a corner stroke that has no place at the floor's reach slides at a smaller one ([fittedParts]); a test turns it off to read the marks without it. */
    val smallerStrokes: Boolean = true,
    /** Whether the crop of a strip's single photograph is set from the located product's box so that the product stands whole in its window (StripProduct.kt); a test turns it off to read the strip as the family draws it. */
    val stripProductWhole: Boolean = true,
    /** Whether a seam's outline is drawn only where it reads as a frame (OutlineFrame.kt and seam/RiderFrame.kt); a test turns it off to read the outline as it was. */
    val framedOutlines: Boolean = true,
    /** Whether the logo of a directed design is seated inward by the padding its plate lacks at the frame's edge (LayoutLogo.kt); [finishDecided] asks for it where the judges admit it. */
    val plateRoom: Boolean = false,
    /** Whether the words keep their gap from the logo's plate, and not from the logo's box alone (LayoutStacks.kt); [finishDecided] asks for it where the judges admit it. */
    val plateGap: Boolean = false,
    /** Whether the words keep off the logo's plate by only its least padding ([leastPlateReach], [leastPlatePadY]) and not by the whole padding the design wants, where [plateGap] is set (LayoutStacks.kt); [finishDecided] asks for it where the plate lacks its least padding next to words and the whole reach was not the way. */
    val leastGap: Boolean = false,
    /** Whether the words of a directed design are polished: the legal line keeps [FOLLOW_GAP_FLOOR_PX] under its button ([LegalGap.kt]) and a subheadline does not end on one word ([SubheadlineBalance.kt]); [finishDecided] asks for it where the judges admit it. */
    val polishWords: Boolean = false,
    /** Whether the words of a skyscraper's column stand grouped in the middle of it ([groupedGaps]); the fit of the photograph's rows reads them as they stood (false), so that no row of the photograph is given up for them. */
    val groupSkyscrapers: Boolean = true,
    /** Whether a seam's outline that frames nothing is laid as a border inset in the photograph's window where its line is clear ([framedInWindow]); the fit of the photograph's rows reads the layout as it stood without it (false), so that a frame never changes how many rows a photograph gets. */
    val insetFrames: Boolean = true,
    /** Whether a window whose located product is small in it is drawn closer on the product as the last step of the build ([closerCrop]); a test turns it off to read the crop the template gives. */
    val productCloser: Boolean = true,
    /** Whether the cut-out product of a banner is kept in the frame with air from every edge ([airedInBanner]); a test turns it off to read where the product stood before. */
    val productAir: Boolean = true,
    /** Whether the logo of a directed design may be seated inward along the frame's width by the whole padding its plate wants ([withPlateRoom]); false where the logo shares an edge with the words' column, so that no trial moves it off that edge by more than the least padding its plate keeps ([leastPlateReach]). */
    val seatAcross: Boolean = true,
    /** Whether a corner device (dots, a swath, a stroke) keeps off the plate under the logo with the air round it, as it keeps off the logo ([copyBoxesOf]); a test turns it off to see what the device draws without it. */
    val cornersKeepOffPlate: Boolean = true,
    /** Whether a headline whose line accent has only one line to stand on keeps its accent on the word the line would have colored ([accentKeptOnOneLine]); a test turns it off to read the headline as it was drawn. */
    val accentOnOneLine: Boolean = true,
    /** Whether a logo keeps [LOGO_WORDS_GAP_FLOOR_PX] from the button and the words in a directed frame under [SMALL_FRAME_HEIGHT] px high ([logoGap]); a build that fails with it is built again without it, so a design never loses its own banner to the gap. */
    val smallGap: Boolean = true,
    /** Whether a legal line whose own column is too low for it at its floor takes the missing height from the free gap above it, as far as that gap keeps its gap from the words above ([legalRoomed]); a test turns it off to read the build without it. */
    val legalRoom: Boolean = true,
    /** Whether a part of a swath or of a fan of dots set in a tint that lies on the photograph is drawn in the one opaque color its tint shows on the ground ([paintOneColor]); a test turns it off to read the paint as it was. */
    val paintOneColor: Boolean = true,
    /** Whether a directed column that ends at the safe foot is fitted again, shorter, where the ink of its last line reaches below it ([footDeficit]); a test turns it off to read the column as it was fitted first. */
    val inkAtFoot: Boolean = true,
    /** Whether an echo of an arc seam is drawn on the ground's side only where its lines read as curves ([drawEchoesOnGround]); a test turns it off to read the echo as it was drawn. */
    val echoShapeRead: Boolean = true,
    /** Whether a wide banner a directed plan wrote, from [ROOMY_BANNER_WIDTH] px wide, has its words beside its logo and its photograph tried at a larger share (WrittenBannerRoom.kt); on only in the finished build of such a banner ([roomyDecided]), so that no build a plan's stage reads has it. */
    val roomyBanners: Boolean = false,
    /** Whether a corner stroke of the wide banner is drawn with its longer side at two fifths of the short side or left out ([strokeFloor]); a test turns it off to read the stroke as it was. */
    val wideStrokeFloor: Boolean = true,
    /** The y, in px, that the photograph's window of a skyscraper a directed plan wrote is drawn down to (TallWindowRoom.kt); null draws the window as the plan's cells place it. Set only in the finished build, where [windowFootDecided] admits it. */
    val windowFoot: Double? = null
) {

    /** These options with [yielded] as what a strip gives up. */
    fun yielding(yielded: StripYield): BuildOptions = copy(stripYield = yielded)

    /** These options with the words polished. */
    fun polished(): BuildOptions = copy(polishWords = true)

    /** These options with the plate's room and the words' gap from it as asked. */
    fun withPlate(room: Boolean, gap: Boolean): BuildOptions = copy(plateRoom = room, plateGap = gap)

    /** These options with the words' gap from the plate asked for only as far as the plate's least padding. */
    fun withLeastGap(): BuildOptions = copy(leastGap = true)

    /** These options with the words of a skyscraper's column spread as they were before they were grouped. */
    fun ungrouped(): BuildOptions = copy(groupSkyscrapers = false)

    /** These options with the logo kept on the edge it shares with the words' column: the room for its plate is taken along the frame's width only as far as its least padding. */
    fun keepingAcross(): BuildOptions = copy(seatAcross = false)

    /** These options with no inset frame laid: the layout as it stood before a stray outline could be laid as a border of its window. */
    fun unframed(): BuildOptions = copy(insetFrames = false)

    /** These options with the corner devices not asked to keep off the plate under the logo. */
    fun withoutPlateKeepOff(): BuildOptions = copy(cornersKeepOffPlate = false)

    /** These options with no window drawn closer on its product: the builds whose result is read as the plan has it ([closerCrop]). */
    fun withoutCloser(): BuildOptions = copy(productCloser = false)

    /** These options with the window drawn closer on its product ([productCloser]): the builds whose result is judged as a production run judges its own. */
    fun withCloser(): BuildOptions = copy(productCloser = true)

    /** These options with no logo gap kept in a small frame: the build as it stood before the gap, which a build that fails with the gap is made again with. */
    fun withoutSmallGap(): BuildOptions = copy(smallGap = false)

    /** These options with the legal line left in its own column as the plan has it, even where the column is too low for it. */
    fun withoutLegalRoom(): BuildOptions = copy(legalRoom = false)

    /** These options with the paint left in its tint wherever it lies: the build as it stood before paint on the photograph was drawn in one opaque color. */
    fun withoutOneColorPaint(): BuildOptions = copy(paintOneColor = false)

    /** These options with an echo's lines drawn on the ground's side whatever their curve: the build as it stood before they were read for their shape. */
    fun withoutEchoShape(): BuildOptions = copy(echoShapeRead = false)

    /** These options with no refit of a column for the ink of its last line. */
    fun withoutInkAtFoot(): BuildOptions = copy(inkAtFoot = false)

    /** These options with the window of a written skyscraper drawn down to [foot] px ([windowFoot]); null draws it as the plan's cells place it. */
    fun footed(foot: Double?): BuildOptions = copy(windowFoot = foot)

    /** These options with the room of a written wide banner as asked ([roomyBanners]). */
    fun roomy(on: Boolean): BuildOptions = copy(roomyBanners = on)

    /** These options with a corner stroke of the wide banner drawn at the floor of its class, as it was before it had a floor of its own. */
    fun withoutWideStrokeFloor(): BuildOptions = copy(wideStrokeFloor = false)
}

/** What a test counts of the builds it asks for: the builders run (a retry is one more) and the stacks fitted. */
internal class BuildCounts {
    var builds = 0
    var fits = 0

    /** The sampled measures that [closerCrop] ran to check a crop it chose: at most one for each window it drew closer. */
    var closerChecks = 0
}
