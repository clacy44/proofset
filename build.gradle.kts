import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm") version "2.4.0"
    kotlin("plugin.serialization") version "2.4.0"
}

group = "io.github.clacy44"
version = "0.2.6"

repositories {
    mavenCentral()
}

val ktorVersion = "3.6.2"

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
    // S3ObjectStore: the synchronous S3 client fits the blocking ObjectStore interface.
    implementation("software.amazon.awssdk:s3:2.59.16")
    // The providers' official SDKs: Gemini (Interactions and model listing) and OpenAI (images and model listing).
    implementation("com.google.genai:google-genai:2.8.0")
    implementation("com.openai:openai-java:5.0.0")
    // Lets the SDK use the session that "aws login" creates, so no access keys are copied into the environment.
    runtimeOnly("software.amazon.awssdk:signin:2.59.16")
    implementation("io.ktor:ktor-server-core:$ktorVersion")
    implementation("io.ktor:ktor-server-netty:$ktorVersion")
    implementation("io.ktor:ktor-server-content-negotiation:$ktorVersion")
    implementation("io.ktor:ktor-serialization-kotlinx-json:$ktorVersion")
    implementation("io.ktor:ktor-server-status-pages:$ktorVersion")
    implementation("io.ktor:ktor-server-sse:$ktorVersion")
    // The one SLF4J binding. Ktor and the AWS SDK log through SLF4J; logback prints those lines for the studio.
    implementation("ch.qos.logback:logback-classic:1.6.6")
    testImplementation(kotlin("test"))
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    testImplementation("io.ktor:ktor-server-test-host:$ktorVersion")
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
        // The compiler checks every call against the Java 17 class library, whichever newer JDK runs the build, so a call that only a later Java has is an error here and not first in CI.
        freeCompilerArgs.add("-Xjdk-release=17")
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

// An Oracle GraalVM JDK compiles with Graal, and one test JVM of this project died in code Graal had compiled (an access violation, not an exception).
// These options keep HotSpot's own compiler for the tests, the development server and the packaged application; a JDK that has no such option ignores them.
val hotspotCompiler = listOf("-XX:+IgnoreUnrecognizedVMOptions", "-XX:+UnlockExperimentalVMOptions", "-XX:-UseJVMCICompiler")

// Before JDK 22, G1 cannot collect while a thread is inside a native critical region, which Java2D drawing into a picture enters.
// An allocation that has waited for such a thread more than GCLockerRetryAllocationCount times (2 by default) then fails with
// OutOfMemoryError although a collection would have freed room. The studio draws on several threads at once, so its JVMs keep waiting.
// From JDK 22 on, G1 pins the region and collects around it, so later versions are given nothing (JDK 25 no longer has the option).
val gcLockerWaitBefore22 = listOf("-XX:+UnlockDiagnosticVMOptions", "-XX:GCLockerRetryAllocationCount=100")
val gcLockerWait = if (JavaVersion.current() < JavaVersion.VERSION_22) gcLockerWaitBefore22 else emptyList()

// Since Java 22 the JDK shapes text through HarfBuzz over the foreign-function API, which calls back into the JVM from native code.
// A collection can unload the class such a call targets, and the next call ends the JVM (JDK-8337753). This option selects the JNI path,
// which has no such call. Every JVM this build starts to run or test the app gets it, the image's launcher too; the mains set it as well.
val jniFontLayout = "-Dsun.font.layout.ffm=false"

tasks.jar {
    // Read back by the health route as the studio's version.
    manifest { attributes("Implementation-Version" to project.version) }
}

// Test classes that build whole campaigns or sweep every design at every size and language carry @Tag("slow"). The task test leaves them out,
// the task slowTest runs only them, and check runs both.
tasks.withType<Test>().configureEach {
    // Tests read examples/... relative to the repository root.
    workingDir = rootProject.projectDir
    systemProperty("java.awt.headless", "true")
    // The side-by-side sheets of the system plans (SystemSheetTest) are asked for on the command line: -Dproofset.sheets=1, and -Dproofset.reference=<file> to set a reference picture beside them;
    // -Dproofset.reference.<system id>=<file> sets the picture for one system plan alone. -Dproofset.plans=<folder> (and -Dproofset.plans.brand=<brand id>) draws every plan file of a folder the same way; -Dproofset.layouts=<folder> draws every saved directed layout of a folder.
    System.getProperties().stringPropertyNames().filter { it == "proofset.sheets" || it == "proofset.layouts" || it.startsWith("proofset.reference") || it.startsWith("proofset.plans") }.forEach { name -> systemProperty(name, System.getProperty(name)) }
    // A test JVM keeps what the classes it was given share (the example and gallery brands with their pictures and the halved copies drawn from them, the fonts,
    // the report text) and, while a studio test runs, a studio's decoded pictures, which the product lets reach 96 million pixels (DecodedImageCache: 384 MB at four
    // bytes each). Measured at 512 MB, the Gradle default, with the gallery stand-ins held softly and the scripted provider keeping each picture once: no JVM ran
    // out, but in three of the four the allocation forced 3 to 8 full collections, and the largest left 367 MB live. A gigabyte holds that with room to spare.
    maxHeapSize = "1g"
    jvmArgs(hotspotCompiler)
    jvmArgs(gcLockerWait)
    jvmArgs(jniFontLayout)
    // No test class depends on another (each makes its own temporary folders), so the classes run in up to four JVMs at once, as many as there are processors:
    // a CI runner with two cores used to get one JVM, which was half of what it could use.
    maxParallelForks = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
    testLogging {
        events("passed", "skipped", "failed")
    }
}

tasks.test {
    useJUnitPlatform { excludeTags("slow") }
}

// The application's run tasks (the icon writer below, and any a later change adds) start their JVMs the same way.
tasks.withType<JavaExec>().configureEach {
    jvmArgs(jniFontLayout)
}

val slowTest by tasks.registering(Test::class) {
    description = "Runs the test classes tagged slow, which build whole campaigns or sweep every design at every size and language."
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("slow") }
    shouldRunAfter(tasks.test)
    // CI runs the slow classes in parts: -PslowPart=2/12 runs the classes of the second of twelve parts and no others.
    // A class belongs to the part ("e" + its simple name).hashCode().mod(n) + 1; the letter only shuffles the classes
    // among the parts until they come out even. Every test class here ends in Test, and no two share a simple name.
    val slowPart = providers.gradleProperty("slowPart").orNull
    if (slowPart != null) {
        val match = Regex("""(\d+)/(\d+)""").matchEntire(slowPart)
        val part = match?.groupValues?.get(1)?.toInt() ?: 0
        val parts = match?.groupValues?.get(2)?.toInt() ?: 0
        if (parts < 1 || part !in 1..parts) {
            throw GradleException("The property slowPart must be written k/n, with k from 1 to n (for example -PslowPart=2/6); it is \"$slowPart\".")
        }
        exclude { element ->
            val name = element.name
            name.endsWith("Test.class") && ("e" + name.removeSuffix(".class")).hashCode().mod(parts) + 1 != part
        }
    }
}

tasks.check {
    dependsOn(slowTest)
}

// ---- The desktop application ("Proofset.exe"): one window around the studio's pages, the server in the same JVM -----------------------
// SWT is needed to compile the two window files and to package the application, and nowhere else: not on the class path of the
// development server, not on the test class path. Nothing below resolves it, or looks at the operating system, while the build is configured.
val swtDependency = "org.eclipse.platform:org.eclipse.swt.win32.win32.x86_64:3.135.0"

val desktop: Configuration by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
}

dependencies {
    // Transitive resolution is off: the generic SWT POM of some releases holds a placeholder that Gradle cannot resolve.
    compileOnly(swtDependency) { isTransitive = false }
    desktop(swtDependency) { isTransitive = false }
}

val desktopDir = layout.buildDirectory.dir("desktop")

val desktopIcon by tasks.registering(JavaExec::class) {
    description = "Writes the application's icon, build/desktop/proofset.ico."
    group = "desktop"
    val icon = desktopDir.map { it.file("proofset.ico") }
    outputs.file(icon)
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "io.github.clacy44.creative.studio.desktop.WriteIconKt"
    jvmArgs("-Djava.awt.headless=true")
    argumentProviders.add(CommandLineArgumentProvider { listOf(icon.get().asFile.path) })
}

val studioWeb = layout.projectDirectory.dir("studio-web")

val desktopApp by tasks.registering(Sync::class) {
    description = "Collects what the application needs into build/desktop/app: the jars, SWT and its DLLs, the built pages and the examples."
    group = "desktop"
    into(desktopDir.map { it.dir("app") })
    from(tasks.jar)
    from(configurations.runtimeClasspath)
    from(desktop)
    // SWT loads its DLLs from the folder named by -Dswt.library.path, so that it never unpacks them into the person's profile.
    from({ desktop.files.map { zipTree(it) } }) { include("*.dll") }
    from(studioWeb.dir("dist")) { into("web") }
    from(layout.projectDirectory.dir("examples")) { into("examples") }
    // The pages' sources are inputs, so that a change to them makes this task run again and the freshness check below fires.
    inputs.files(studioWeb.dir("src"), studioWeb.file("index.html")).withPropertyName("webSources").withPathSensitivity(PathSensitivity.RELATIVE)
    doFirst {
        val built = studioWeb.file("dist/index.html").asFile
        val sources = fileTree(studioWeb.dir("src")) + files(studioWeb.file("index.html"))
        val newest = sources.files.maxOfOrNull { it.lastModified() } ?: 0L
        if (!built.isFile || built.lastModified() < newest) {
            throw GradleException(
                "The pages are not built, or are older than their source (studio-web/dist/index.html). Gradle never runs npm. Build them with:\n" +
                    "    cd studio-web\n    npm ci\n    npm run build\n" +
                    "and run this task again.",
            )
        }
    }
}

// The Java the application image bundles; the build stops when no JDK of this version is installed.
val imageJavaVersion = 21

val desktopImage by tasks.registering(Exec::class) {
    description = "Windows only: packages the application with its own Java $imageJavaVersion runtime into build/desktop/image/Proofset/Proofset.exe."
    group = "desktop"
    dependsOn(desktopApp, desktopIcon)
    val image = desktopDir.map { it.dir("image") }
    val app = desktopDir.map { it.dir("app") }
    val icon = desktopDir.map { it.file("proofset.ico") }
    val mainJar = tasks.jar.flatMap { it.archiveFileName }
    val version = project.version.toString()
    // jpackage bundles the runtime of the JDK it belongs to, so the JDK that builds the image is the one the toolchain finds for Java 21,
    // whichever JDK runs Gradle (SWT 3.135 is built for Java 21). The image's runtime is always that version, so it always gets the option
    // that waits for the garbage collector. The provider is read only when the task runs, so that other tasks never look for it.
    val imageJdk = javaToolchains.compilerFor { languageVersion = JavaLanguageVersion.of(imageJavaVersion) }
    doFirst {
        if (!System.getProperty("os.name").startsWith("Windows")) {
            throw GradleException("desktopImage builds a Windows application and can only run on Windows.")
        }

        val jdkHome = try {
            imageJdk.get().metadata.installationPath.asFile
        } catch (e: Exception) {
            logger.info("Gradle's toolchain lookup for Java $imageJavaVersion failed", e)
            throw GradleException("desktopImage bundles Java $imageJavaVersion and Gradle found no Java $imageJavaVersion JDK: install one, or tell Gradle where it is, and run this task again.")
        }

        try {
            delete(image)
        } catch (e: Exception) {
            throw GradleException("The old image in ${image.get().asFile} cannot be removed. If Proofset is still running, close it and run this task again.", e)
        }
        commandLine(
            File(jdkHome, "bin/jpackage").path,
            "--type", "app-image",
            "--name", "Proofset",
            "--app-version", version,
            "--icon", icon.get().asFile.path,
            "--input", app.get().asFile.path,
            "--main-jar", mainJar.get(),
            "--main-class", "io.github.clacy44.creative.studio.desktop.DesktopMainKt",
            "--java-options", "-Djava.awt.headless=true",
            "--java-options", "-Xmx2g",
            "--java-options", "-Dswt.library.path=\$APPDIR",
            "--java-options", jniFontLayout,
            *hotspotCompiler.flatMap { listOf("--java-options", it) }.toTypedArray(),
            *gcLockerWaitBefore22.flatMap { listOf("--java-options", it) }.toTypedArray(),
            "--dest", image.get().asFile.path,
        )
    }
}

val proofset by tasks.registering {
    description = "Builds the application image and starts it: build/desktop/image/Proofset/Proofset.exe (Windows only)."
    group = "desktop"
    dependsOn(desktopImage)
    val exe = desktopDir.map { it.file("image/Proofset/Proofset.exe") }
    doLast {
        val program = exe.get().asFile
        if (!program.isFile) throw GradleException("The application was not built: ${program.path} does not exist.")
        // Started on its own, so that this task ends and the window stays open.
        ProcessBuilder(program.path)
            .directory(program.parentFile)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
    }
}

// ---- The development server: the studio's server without its window, for the browser-driven suite (studio-web/dev/README.md) --------------
// Development only. It is not part of Proofset: the launcher lives in the test sources and is installed under build/dev, outside the desktop image.
// ./gradlew devServerInstall, then build/dev/bin/dev-server (dev-server.bat on Windows) starts from any working directory.
val devServerJar by tasks.registering(Jar::class) {
    description = "The development launcher's classes (src/test/kotlin/studio/DevServer.kt), and nothing else from the tests."
    archiveBaseName = "dev-server"
    destinationDirectory = layout.buildDirectory.dir("devServerJar")
    from(sourceSets.test.get().output) { include("io/github/clacy44/creative/studio/DevServerKt*.class", "io/github/clacy44/creative/studio/StudioUsageException.class") }
}

val devServerScripts by tasks.registering(CreateStartScripts::class) {
    applicationName = "dev-server"
    mainClass = "io.github.clacy44.creative.studio.DevServerKt"
    // The repository's folders are baked in as defaults, so that the script starts from any folder; forward slashes, because the sh script passes these through xargs.
    defaultJvmOpts = listOf(
        "-Djava.awt.headless=true",
        "-Xmx2g",
        jniFontLayout,
        *hotspotCompiler.toTypedArray(),
        *gcLockerWait.toTypedArray(),
        "-Ddev.examples=" + layout.projectDirectory.dir("examples").asFile.invariantSeparatorsPath,
        "-Ddev.web=" + layout.projectDirectory.dir("studio-web/dist").asFile.invariantSeparatorsPath,
    )
    classpath = files(tasks.jar, configurations.runtimeClasspath, devServerJar)
    outputDir = layout.buildDirectory.dir("devServerScripts").get().asFile
    // Netty, Ktor and the AWS SDK bring so many jars that a class path listing each one overruns cmd.exe's line limit; a wildcard does not.
    doLast {
        windowsScript.writeText(
            windowsScript.readText().replace(Regex("set CLASSPATH=.*")) { "set CLASSPATH=%APP_HOME%\\lib\\*" },
        )
    }
}

val devServerInstall by tasks.registering(Sync::class) {
    description = "Development only: installs the studio's server for the browser-driven suite into build/dev (bin/dev-server)."
    group = "development"
    into(layout.buildDirectory.dir("dev"))
    from(devServerScripts) { into("bin") }
    into("lib") {
        from(tasks.jar)
        from(configurations.runtimeClasspath)
        from(devServerJar)
    }
}
