package io.github.clacy44.creative.studio.docs

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The documents name files and functions. This test fails when one of them does not exist, so the documents cannot
 * drift from the code. The documents are README.md and the files under docs/ listed in [documents] (docs/ARCHITECTURE.md
 * holds the trace map). Rules checked, for each of them:
 *  1. every repository path written in backticks (src/, studio-web/, docs/, examples/, .github/, build.gradle.kts or settings.gradle.kts) exists,
 *     and none still names the old pipeline/ or studio/ folders, which the paths could not be checked against;
 *  2. in "path : name, name" pairs, each name is DEFINED in that file, not merely written in it: a function, property, class, object, interface,
 *     type alias or enum entry (Kotlin), a function, constant, class, interface, type or enum (TypeScript); for Class.member both parts are;
 *  3. every relative link and picture of the document points at a file that exists.
 * And for the documents as a whole: README.md has its section titles in order, ARCHITECTURE.md answers the twelve
 * questions of the specification in its trace map, and every Mermaid diagram has balanced brackets and quotes (no
 * Mermaid parser runs here, so that is the check).
 */
class StudioDocTest {
    private val root: Path = generateSequence(Path.of("").toAbsolutePath()) { it.parent }
        .first { Files.isRegularFile(it.resolve("settings.gradle.kts")) && Files.isDirectory(it.resolve("docs")) }
    private val documents = listOf(
        "README.md",
        "docs/ARCHITECTURE.md",
        "docs/ASSIGNMENT.md",
        "docs/BUILD-AND-RUN.md",
        "docs/DECISIONS.md",
        "docs/DELIVERY-WEBHOOK.md",
        "docs/DESIGN-LOOP.md",
        "docs/ENGINE.md",
        "docs/LIMITATIONS.md",
        "docs/PLAN-LANGUAGE.md",
        "docs/PROVIDER-KEYS.md",
        "docs/STORAGE.md",
        "docs/TESTS.md",
        "docs/WORKFLOW.md"
    )
    private val architecture = "docs/ARCHITECTURE.md"

    private fun textOf(document: String): String = Files.readString(root.resolve(document))

    private val pathPattern = Regex("""`((?:src|studio-web|docs|examples|\.github)/[A-Za-z0-9_./-]+|build\.gradle\.kts|settings\.gradle\.kts)`""")
    private val oldFolderPattern = Regex("""`(?:pipeline|studio)/[A-Za-z0-9_./-]*`""")
    private val pairPattern = Regex("""`([^`]+)` : ((?:`[^`]+`(?:, |, and |$|\.|\)| and )?)+)""")
    private val namePattern = Regex("""`([^`]+)`""")
    private val linkPattern = Regex("""!?\[[^]]*]\(([^)\s]+)\)""")

    /**
     * True when [source] (the text of [path]) defines [name]. A word that only appears in a comment, a call or a string
     * is not a definition, so a function that was renamed no longer passes because its old name is still mentioned.
     * Kotlin: fun, val, var, class, object, interface and typealias (data, sealed, enum, const and extension forms are
     * covered by those words), and an enum entry written as NAME on its own line. TypeScript: function, const, let,
     * var, class, interface, type and enum. Any other kind of file has no definition to look for and fails.
     */
    private fun defines(source: String, path: String, name: String): Boolean {
        val word = Regex.escape(name)

        return when (path.substringAfterLast('.')) {
            "kt", "kts" -> {
                val declared = Regex("""\b(?:fun|val|var|class|object|interface|typealias)\s+(?:<[^>]*>\s+)?(?:[\w.]+(?:<[^>]*>)?\??\.)?$word\b""")
                val entry = Regex("""(?m)^\s*$word\s*(?:\([^\n]*\))?\s*[,;]?\s*(?://[^\n]*)?$""")
                declared.containsMatchIn(source) || (name.matches(Regex("[A-Z][A-Z0-9_]*")) && source.contains("enum class") && entry.containsMatchIn(source))
            }
            "ts", "tsx" -> Regex("""\b(?:function|const|let|var|class|interface|type|enum)\s+$word\b""").containsMatchIn(source)
            else -> false
        }
    }

    @Test
    fun `every path in the documents exists`() {
        for (document in documents) {
            val paths = pathPattern.findAll(textOf(document)).map { it.groupValues[1] }.toSet()
            val missing = paths.filter { !Files.exists(root.resolve(it)) }
            assertEquals(emptyList(), missing, "paths named in $document that do not exist")
        }

        val named = pathPattern.findAll(textOf(architecture)).map { it.groupValues[1] }.toSet()
        assertTrue(named.size > 40, "$architecture should name many paths; found only ${named.size}, so the pattern may be wrong")
    }

    @Test
    fun `no path in the documents names the old pipeline or studio folder`() {
        for (document in documents)
            assertEquals(
                emptyList(),
                oldFolderPattern.findAll(textOf(document)).map { it.value }.toList(),
                "paths in $document under folders that no longer exist"
            )
    }

    @Test
    fun `every function named next to a file is found in that file`() {
        for (document in documents) {
            val pairs = pairPattern.findAll(textOf(document)).toList()

            if (document == architecture)
                assertTrue(pairs.size >= 25, "the trace map should have many path : name pairs; found ${pairs.size}")

            val missing = mutableListOf<String>()

            for (pair in pairs) {
                val path = pair.groupValues[1]

                if (!pathPattern.matches("`$path`"))
                    continue

                val file = root.resolve(path)

                if (!Files.isRegularFile(file)) { missing += "$path (no such file)"; continue }

                val source = Files.readString(file)

                for (name in namePattern.findAll(pair.groupValues[2]).map { it.groupValues[1] }) {
                    // A name that is itself a path starts the next pair; it is checked by the other test.
                    if (name.contains('/'))
                        continue

                    for (part in name.split('.')) if (!defines(source, path, part)) missing += "$part in $path (not defined there)"
                }
            }

            assertEquals(emptyList(), missing, "names in $document not found in the file they are listed with")
        }
    }

    @Test
    fun `every relative link and picture of the documents points at a file`() {
        for (document in documents) {
            val folder = root.resolve(document).parent
            val broken = linkPattern.findAll(textOf(document)).map { it.groupValues[1] }
                .filter { !it.startsWith("http://") && !it.startsWith("https://") && !it.startsWith("#") && !it.startsWith("mailto:") }
                .map { it.substringBefore('#') }
                .filter { !Files.exists(folder.resolve(it).normalize()) }
                .toList()
            assertEquals(emptyList(), broken, "links in $document that point at nothing")
        }
    }

    @Test
    fun `the README has its sections, in order`() {
        val titles = textOf("README.md").lines().filter { it.startsWith("## ") }.map { it.removePrefix("## ").trim() }
        assertEquals(
            listOf(
                "How to run it",
                "Example input and output",
                "Key design decisions",
                "Assumptions and limitations",
                "Reference"
            ),
            titles
        )
    }

    @Test
    fun `every Mermaid diagram has balanced brackets and quotes`() {
        val fence = "```"
        var diagrams = 0

        for (document in documents) {
            val lines = textOf(document).lines()
            var i = 0

            while (i < lines.size) {
                if (lines[i].trim() == fence + "mermaid") {
                    val body = StringBuilder()
                    i++

                    while (i < lines.size && lines[i].trim() != fence) { body.appendLine(lines[i]); i++ }

                    assertTrue(i < lines.size, "a Mermaid block in $document is not closed")
                    val text = body.toString()
                    diagrams++
                    val first = text.lineSequence().map { it.trim() }.first { it.isNotEmpty() && !it.startsWith("%%") }
                    assertTrue(
                        listOf("flowchart TD", "flowchart LR", "sequenceDiagram").any { first.startsWith(it) },
                        "a Mermaid block in $document is neither a flowchart nor a sequence diagram"
                    )
                    assertEquals(
                        0,
                        text.count { it == '"' } % 2,
                        "an odd number of quotes in a Mermaid block of $document"
                    )

                    for ((open, close) in listOf('[' to ']', '(' to ')', '{' to '}'))
                        assertEquals(
                            text.count { it == open },
                            text.count { it == close },
                            "unbalanced $open$close in a Mermaid block of $document"
                        )
                }

                i++
            }
        }

        assertTrue(diagrams >= 4, "the documents should hold at least four diagrams; found $diagrams")
    }

    @Test
    fun `the twelve questions of the specification are all answered`() {
        val text = textOf(architecture)
        val questions = listOf(
            "Where campaign briefs enter the pipeline",
            "Where generation prompts are constructed",
            "Where Gemini API calls are made",
            "Where OpenAI API calls are made",
            "Where provider responses are processed",
            "Where images and assets are persisted",
            "Where compliance and quality checks occur",
            "Where creative documents are composed",
            "Where final advertisements are rendered",
            "Where final output artifacts are exported",
            "How application state is persisted",
            "How the frontend talks to the backend"
        )

        for (q in questions) {
            val row = text.lines().firstOrNull { it.startsWith("| $q |") }
            assertTrue(row != null && pathPattern.containsMatchIn(row), "no row with a path for: $q")
        }
    }
}
