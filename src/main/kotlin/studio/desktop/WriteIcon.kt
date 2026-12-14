package io.github.clacy44.creative.studio.desktop

import io.github.clacy44.creative.pipeline.render.text.useJniFontLayout
import java.nio.file.Files
import java.nio.file.Path
import kotlin.system.exitProcess

/** The build's desktopIcon task runs this: writes the application's .ico to the file named by the one argument. */
fun main(args: Array<String>) {
    useJniFontLayout()

    if (args.size != 1) {
        System.err.println("Usage: WriteIcon <file.ico>")
        exitProcess(2)
    }

    val target = Path.of(args[0])
    target.toAbsolutePath().parent?.let { Files.createDirectories(it) }
    Files.write(target, markIco())
}
