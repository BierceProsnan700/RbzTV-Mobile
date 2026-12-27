import com.android.build.api.instrumentation.AsmClassVisitorFactory
import com.android.build.api.instrumentation.ClassContext
import com.android.build.api.instrumentation.ClassData
import com.android.build.api.instrumentation.FramesComputationMode
import com.android.build.api.instrumentation.InstrumentationParameters
import com.android.build.api.instrumentation.InstrumentationScope
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import java.io.ByteArrayOutputStream
import java.util.Properties
import javax.inject.Inject
import org.gradle.process.ExecOperations

// Packaged locale qualifiers are read from tools/i18n/locales.json entries where packaged = true.
// That catalogue is owned by the core repo (ahXN00/OwnTV_Core), which holds the strings; the copy
// here exists only because Gradle needs the list before any dependency is resolved, so core's copy
// never reaches this build. The pin-bump PR refreshes both files together — never edit one alone,
// or a new language is silently stripped out of the APK while the build stays green.
// The build consumes the ``resourceQualifier`` field specifically (NOT languageTag, NOT weblateCode):
// a runtime BCP-47 tag fed straight into localeFilters is the bug this schema exists to prevent.
val localesCatalogueFile = rootProject.file("tools/i18n/locales.json")
@Suppress("UNCHECKED_CAST")
val packagedLocaleQualifiers: Set<String> = run {
    if (!localesCatalogueFile.isFile) return@run emptySet()
    val raw = groovy.json.JsonSlurper().parseText(localesCatalogueFile.readText()) as List<Map<String, Any>>
    raw.mapNotNull { entry ->
        if ((entry["packaged"] as? Boolean) == true) entry["resourceQualifier"] as? String else null
    }.toSet()
}

plugins {
    alias(libs.plugins.android.application)
    // Kotlin is provided by AGP 9's built-in Kotlin support; this plugin pins the Compose compiler
    // to the same version the TV app and core use.
    alias(libs.plugins.compose.compiler)
    // Consumes :baselineprofile's recording and packages it as baseline.prof.
    alias(libs.plugins.baselineprofile)
}

android {
    // RbzTV keeps OwnTV Mobile's namespace, so upstream changes still merge. Its applicationId
    // (br.com.rbztv, below) is its own: it installs beside OwnTV and keeps its own data. That id can
    // never change after the first release.
    namespace = "tv.own.owntv.mobile"
    compileSdk {
        version = release(37)
    }

    // Signing credentials AND local-only build switches, kept in a standalone properties file OUTSIDE
    // the repo. Gradle only reads gradle.properties from GRADLE_USER_HOME or the project dir, so this
    // one is loaded by hand. Declared here because defaultConfig below already needs it.
    val localSigningProps = Properties().apply {
        val f = File("E:/MEGA/CODE/OwnTV_Gradle/owntv-signing.properties")
        if (f.isFile) f.inputStream().use { load(it) }
    }

    defaultConfig {
        applicationId = "br.com.rbztv"
        minSdk = 26
        targetSdk = 36
        // CI injects these: the name from the git tag, the code from the time of the build, so the
        // APK built last always installs over the others. The fallbacks are for local builds only.
        versionCode = (System.getenv("VERSION_CODE") ?: "99999").toInt()
        versionName = System.getenv("VERSION_NAME") ?: "99.99.99"

        // The three switches core reads through CoreBuildInfo. Same resolution order as the TV app:
        // env var (CI) > Gradle property > the out-of-repo properties file.
        buildConfigField(
            "boolean",
            "DIAGNOSTIC_BUILD",
            (providers.gradleProperty("diagnosticBuild").orNull == "true").toString(),
        )
        buildConfigField(
            "boolean",
            "DEV_TOOLS",
            (
                (
                    providers.gradleProperty("owntv.devTools").orNull
                        ?: localSigningProps.getProperty("owntv.devTools")
                    ) == "true"
                ).toString(),
        )
        // Shared secret the metadata Worker's edge rule requires (`x-owntv-key`). NEVER in the repo.
        // A blank key is a working configuration: core falls back to the unprotected base URL.
        val edgeKey = System.getenv("OWNTV_EDGE_KEY")
            ?: providers.gradleProperty("owntv.edgeKey").orNull
            ?: localSigningProps.getProperty("owntv.edgeKey")
            ?: ""
        buildConfigField("String", "TMDB_EDGE_KEY", "\"${edgeKey.replace("\\", "\\\\").replace("\"", "\\\"")}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // ABI split via product flavors: `standard` is the 64-bit one, for practically every phone, and
    // `arm32` is for old 32-bit devices. The player engine ships large prebuilt .so files, so one APK
    // with both would carry 22 MB that no device needs.
    flavorDimensions += "abi"
    productFlavors {
        create("standard") {
            dimension = "abi"
            ndk { abiFilters += listOf("arm64-v8a") }
        }
        create("arm32") {
            dimension = "abi"
            ndk { abiFilters += listOf("armeabi-v7a") }
        }
    }

    // The SAME keystore and the same property names as the TV app. A signing certificate must be
    // stable per applicationId, not unique per app, and these two apps are maintained by one person
    // — a second keystore would only add a second thing to lose. Env vars first (that is how CI
    // injects the GitHub secrets), then user-wide Gradle properties, then the out-of-repo file.
    // Nothing configured (a fork, a fresh clone) still builds; the APK is just unsigned.
    fun signingValue(env: String, property: String): String? =
        System.getenv(env)
            ?: providers.gradleProperty(property).orNull
            ?: localSigningProps.getProperty(property)

    val releaseKeystore = signingValue("KEYSTORE_FILE", "owntv.keystoreFile")
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = signingValue("KEYSTORE_PASSWORD", "owntv.keystorePassword")
                keyAlias = signingValue("KEY_ALIAS", "owntv.keyAlias")
                keyPassword = signingValue("KEY_PASSWORD", "owntv.keyPassword")
            }
        }
    }

    testOptions {
        // JVM unit tests reach android.util.Log / SystemClock through core; return defaults instead
        // of "not mocked" crashes.
        unitTests.isReturnDefaultValues = true
    }

    buildTypes {
        debug {
            // Pseudolocales (en-XA / ar-XB) are the layout-stress instrument: they lengthen every
            // string and mirror the layout, so an overflowing screen shows up before a translator
            // ever sees it. localeFilters below would otherwise strip them, so the debug-only
            // qualifiers are added back through the per-variant API in the androidComponents block.
            isPseudoLocalesEnabled = true
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (releaseKeystore != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        // Packages only the catalogue entries marked packaged = true — the same 24 locales the TV
        // app ships, because both read the same strings out of core. Without this, every library
        // locale folder ships too (appcompat alone contributes ~85), and nothing can strip a locale
        // afterwards: shrinkResources removes unreferenced resources, never locales. The debug-only
        // pseudolocale qualifiers are added back per variant below; release ships neither.
        localeFilters.addAll(packagedLocaleQualifiers)
    }

    packaging {
        jniLibs {
            // Every .so here is an already-stripped prebuilt from a dependency, so AGP's strip step
            // has nothing to remove and merely fails loudly on a machine with no NDK.
            keepDebugSymbols += "**/*.so"
        }
        // Tables of a signature scheme nothing here uses, 1.2 MB that shrinking leaves in: they are not Android resources.
        resources.excludes += "org/bouncycastle/pqc/legacy/picnic/**"
    }

    lint {
        // CI gates on this (see .github/workflows/android.yml), so an error must mean something.
        abortOnError = true
        warningsAsErrors = false
        // A counted sentence must use Android plural resources; keep this invariant fatal so a new
        // extraction cannot reintroduce English-only quantity wording. The strings live in core, but
        // the call site that needs a plural is here.
        fatal += "PluralsCandidate"
        // Media3's player API surface is almost entirely @UnstableApi; this app is built on core's
        // player, so the check fires ~30 times across the player, Live and Multiview code and
        // carries no signal. Opting in file-by-file would only move the same acknowledgement into a
        // handful of annotations. The television app disables it for the same reason.
        disable += "UnsafeOptInUsageError"
        // local.properties is developer-local and never committed (its Windows SDK path cannot be
        // escaped without breaking the local tooling that writes it). CI has no such file at all.
        disable += "PropertyEscape"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// Re-add the debug-only pseudolocale qualifiers that the shared `localeFilters` set above would
// otherwise strip. This is the per-variant SetProperty form (the androidResources block sets the
// MutableSet extension form, which applies to every variant equally and so cannot keep
// pseudolocales out of release). Release variants ship neither pseudolocale.
androidComponents {
    onVariants(selector().withBuildType("debug")) { variant ->
        variant.androidResources.localeFilters.addAll("en-rXA", "ar-rXB")
    }
}

// A baseline profile is a list of code paths, not machine code, so one recording serves both ABI
// flavors. `mergeIntoMain` writes it to `src/main/generated/baselineProfiles/` rather than the
// recording flavor's own source set, so a profile recorded on an arm phone also ships in the
// arm32 APK — and so there is one file to review in a diff instead of two.
baselineProfile {
    mergeIntoMain = true
}

// --- Brazilian competitions in the Sports catalogue -----------------------------------------
//
// Core comes compiled and its catalogue is a constant, so the two lists are passed through
// BrazilLeagues on their way into SportsCatalog's fields. Nothing else in core is touched. If a new core
// renames either list the build stops here, rather than shipping without the leagues.
abstract class BrazilLeaguesTransform : AsmClassVisitorFactory<InstrumentationParameters.None> {

    override fun isInstrumentable(classData: ClassData): Boolean =
        classData.className == "tv.own.owntv.core.sports.SportsCatalog" || classData.className == "tv.own.owntv.core.sports.TeamNames"

    override fun createClassVisitor(classContext: ClassContext, nextClassVisitor: ClassVisitor): ClassVisitor {
        val api = instrumentationContext.apiVersion.get()
        if (classContext.currentClassData.className.endsWith(".TeamNames")) return teamNames(api, nextClassVisitor)
        val hooks = mapOf("leagues" to "extendLeagues", "otherCompetitions" to "extendOtherCompetitions")
        val done = mutableSetOf<String>()
        return object : ClassVisitor(api, nextClassVisitor) {
            override fun visitMethod(access: Int, name: String, descriptor: String, signature: String?, exceptions: Array<out String>?): MethodVisitor? {
                val next = super.visitMethod(access, name, descriptor, signature, exceptions)
                if (name != "<clinit>") return next
                return object : MethodVisitor(api, next) {
                    override fun visitFieldInsn(opcode: Int, owner: String, field: String, fieldDescriptor: String) {
                        val hook = hooks[field]
                        if (opcode == Opcodes.PUTSTATIC && hook != null && fieldDescriptor == "Ljava/util/List;") {
                            super.visitMethodInsn(
                                Opcodes.INVOKESTATIC, "tv/own/owntv/mobile/sports/BrazilLeagues", hook,
                                "(Ljava/util/List;)Ljava/util/List;", false,
                            )
                            done += field
                        }
                        super.visitFieldInsn(opcode, owner, field, fieldDescriptor)
                    }
                }
            }

            override fun visitEnd() {
                check(done == hooks.keys) { "SportsCatalog changed: BrazilLeagues reached only $done" }
                super.visitEnd()
            }
        }
    }

    /** `variantsOf(team)` returns `BrazilTeams.variants(itsAnswer, team)`. */
    private fun teamNames(api: Int, nextClassVisitor: ClassVisitor): ClassVisitor {
        val team = "tv/own/owntv/core/sports/model/Team"
        var done = false
        return object : ClassVisitor(api, nextClassVisitor) {
            override fun visitMethod(access: Int, name: String, descriptor: String, signature: String?, exceptions: Array<out String>?): MethodVisitor? {
                val next = super.visitMethod(access, name, descriptor, signature, exceptions)
                if (name != "variantsOf" || descriptor != "(L$team;)Ljava/util/List;") return next
                // The object's method: `this` is local 0, the team local 1.
                val teamLocal = if (access and Opcodes.ACC_STATIC != 0) 0 else 1
                return object : MethodVisitor(api, next) {
                    override fun visitInsn(opcode: Int) {
                        if (opcode == Opcodes.ARETURN) {
                            super.visitVarInsn(Opcodes.ALOAD, teamLocal)
                            super.visitMethodInsn(
                                Opcodes.INVOKESTATIC, "tv/own/owntv/mobile/sports/BrazilTeams", "variants",
                                "(Ljava/util/List;L$team;)Ljava/util/List;", false,
                            )
                            done = true
                        }
                        super.visitInsn(opcode)
                    }

                    // COPY_FRAMES keeps core's own sizes, and the team is one more on the stack.
                    override fun visitMaxs(maxStack: Int, maxLocals: Int) = super.visitMaxs(maxStack + 1, maxLocals)
                }
            }

            override fun visitEnd() {
                check(done) { "TeamNames changed: BrazilTeams was not reached" }
                super.visitEnd()
            }
        }
    }
}

// --- Series in a playlist that does not mark them ---------------------------------------------
//
// Core files an entry under Series only when it says tvg-type="series". The entry's own constructor is
// where every playlist passes, so its name and tvgType go through SeriesEntries before anything reads
// them. If a new core changes that constructor the build stops here.
abstract class SeriesEntriesTransform : AsmClassVisitorFactory<InstrumentationParameters.None> {

    override fun isInstrumentable(classData: ClassData): Boolean = classData.className == "tv.own.owntv.core.parser.M3uEntry"

    override fun createClassVisitor(classContext: ClassContext, nextClassVisitor: ClassVisitor): ClassVisitor {
        val text = "Ljava/lang/String;"
        // name, streamUrl, logo, groupTitle, tvgId, tvgChno, type, tvgType: locals 1 to 8.
        val start = "($text$text$text$text${text}Ljava/lang/Integer;$text$text"
        val api = instrumentationContext.apiVersion.get()
        var done = false
        return object : ClassVisitor(api, nextClassVisitor) {
            override fun visitMethod(access: Int, name: String, descriptor: String, signature: String?, exceptions: Array<out String>?): MethodVisitor? {
                val next = super.visitMethod(access, name, descriptor, signature, exceptions)
                // The synthetic constructor, for default values, ends in the main one.
                if (name != "<init>" || access and Opcodes.ACC_SYNTHETIC != 0 || !descriptor.startsWith(start)) return next
                done = true
                return object : MethodVisitor(api, next) {
                    override fun visitCode() {
                        super.visitCode()
                        for (local in listOf(1, 2, 4, 7, 8)) super.visitVarInsn(Opcodes.ALOAD, local)
                        super.visitMethodInsn(
                            Opcodes.INVOKESTATIC, "tv/own/owntv/mobile/playlist/SeriesEntries", "resolve",
                            "($text$text$text$text$text)[$text", false,
                        )
                        super.visitInsn(Opcodes.DUP)
                        super.visitInsn(Opcodes.ICONST_0)
                        super.visitInsn(Opcodes.AALOAD)
                        super.visitVarInsn(Opcodes.ASTORE, 1)
                        super.visitInsn(Opcodes.ICONST_1)
                        super.visitInsn(Opcodes.AALOAD)
                        super.visitVarInsn(Opcodes.ASTORE, 8)
                    }

                    // COPY_FRAMES keeps core's own sizes, and the call takes five values.
                    override fun visitMaxs(maxStack: Int, maxLocals: Int) = super.visitMaxs(maxOf(maxStack, 5), maxLocals)
                }
            }

            override fun visitEnd() {
                check(done) { "M3uEntry changed: SeriesEntries was not reached" }
                super.visitEnd()
            }
        }
    }
}

/**
 * Now Trending looks at every playlist's films and series, M3U included. Core asks `enabledFor`, which calls an
 * M3U playlist channels-only whatever it holds; `enabledOf` is the same question without that rule.
 */
abstract class TrendingM3uTransform : AsmClassVisitorFactory<InstrumentationParameters.None> {

    override fun isInstrumentable(classData: ClassData): Boolean =
        classData.className == "tv.own.owntv.core.trending.TrendingRepository"

    override fun createClassVisitor(classContext: ClassContext, nextClassVisitor: ClassVisitor): ClassVisitor {
        val api = instrumentationContext.apiVersion.get()
        var done = false
        return object : ClassVisitor(api, nextClassVisitor) {
            override fun visitMethod(access: Int, name: String, descriptor: String, signature: String?, exceptions: Array<out String>?): MethodVisitor =
                object : MethodVisitor(api, super.visitMethod(access, name, descriptor, signature, exceptions)) {
                    override fun visitMethodInsn(opcode: Int, owner: String, name: String, descriptor: String, isInterface: Boolean) {
                        val asksScope = owner == "tv/own/owntv/core/sync/SyncContentTypes\$Companion" && name == "enabledFor"
                        if (asksScope) done = true
                        super.visitMethodInsn(opcode, owner, if (asksScope) "enabledOf" else name, descriptor, isInterface)
                    }
                }

            override fun visitEnd() {
                check(done) { "TrendingRepository changed: enabledFor was not reached" }
                super.visitEnd()
            }
        }
    }
}

// --- "Watch" on a match's alerts ---------------------------------------------------------------
//
// Core builds the alerts and the reminder with one action or none, all of them opening the match page.
// Their build() passes through AlertWatch, which adds Watch, and the live score card's own Watch, the
// second PendingIntent it asks for, is AlertWatch's. If a new core changes any of it the build stops here.
abstract class AlertWatchTransform : AsmClassVisitorFactory<InstrumentationParameters.None> {

    override fun isInstrumentable(classData: ClassData): Boolean =
        classData.className == "tv.own.owntv.core.sports.MatchNotifications"

    override fun createClassVisitor(classContext: ClassContext, nextClassVisitor: ClassVisitor): ClassVisitor {
        val hooks = "tv/own/owntv/mobile/sports/AlertWatch"
        val self = "tv/own/owntv/core/sports/MatchNotifications"
        val match = "Ltv/own/owntv/core/sports/model/Match;"
        val pending = "Landroid/app/PendingIntent;"
        val builder = "androidx/core/app/NotificationCompat\$Builder"
        val api = instrumentationContext.apiVersion.get()
        val done = mutableListOf<String>()
        return object : ClassVisitor(api, nextClassVisitor) {
            override fun visitMethod(access: Int, name: String, descriptor: String, signature: String?, exceptions: Array<out String>?): MethodVisitor? {
                val next = super.visitMethod(access, name, descriptor, signature, exceptions)
                if (name != "post" && name != "postReminder" && name != "liveCard") return next
                val card = name == "liveCard"
                var opened = 0
                return object : MethodVisitor(api, next) {
                    override fun visitMethodInsn(opcode: Int, owner: String, called: String, calledDescriptor: String, isInterface: Boolean) {
                        when {
                            owner == self && called == "openMatch" && calledDescriptor == "($match)$pending" -> {
                                opened++
                                if (card && opened == 2) {
                                    super.visitMethodInsn(Opcodes.INVOKESTATIC, hooks, "watch", "(L$self;$match)$pending", false)
                                    done += name
                                    return
                                }
                                if (!card) {
                                    super.visitInsn(Opcodes.DUP)
                                    super.visitMethodInsn(Opcodes.INVOKESTATIC, hooks, "about", "($match)V", false)
                                }
                                super.visitMethodInsn(opcode, owner, called, calledDescriptor, isInterface)
                            }
                            !card && opened == 1 && owner == builder && called == "build" -> {
                                super.visitMethodInsn(Opcodes.INVOKESTATIC, hooks, "build", "(L$builder;)Landroid/app/Notification;", false)
                                done += name
                            }
                            else -> super.visitMethodInsn(opcode, owner, called, calledDescriptor, isInterface)
                        }
                    }

                    // COPY_FRAMES keeps core's own sizes, and the match is once more on the stack.
                    override fun visitMaxs(maxStack: Int, maxLocals: Int) = super.visitMaxs(maxStack + 1, maxLocals)
                }
            }

            override fun visitEnd() {
                check(done.sorted() == listOf("liveCard", "post", "postReminder")) { "MatchNotifications changed: AlertWatch reached only $done" }
                super.visitEnd()
            }
        }
    }
}

// --- the app's own updates ----------------------------------------------------------------------
//
// Core tells a release's two APKs apart by "x86_64", in the device's ABI and in the file's name. RbzTV's two are
// 64-bit and 32-bit ARM, the second with "32bits" in its name (see android.yml), and a device gets its own.
abstract class UpdateAbiTransform : AsmClassVisitorFactory<InstrumentationParameters.None> {

    override fun isInstrumentable(classData: ClassData): Boolean =
        classData.className == "tv.own.owntv.core.update.UpdateManager\$check\$1"

    override fun createClassVisitor(classContext: ClassContext, nextClassVisitor: ClassVisitor): ClassVisitor {
        val api = instrumentationContext.apiVersion.get()
        val done = mutableListOf<String>()
        return object : ClassVisitor(api, nextClassVisitor) {
            override fun visitMethod(access: Int, name: String, descriptor: String, signature: String?, exceptions: Array<out String>?): MethodVisitor =
                object : MethodVisitor(api, super.visitMethod(access, name, descriptor, signature, exceptions)) {
                    override fun visitLdcInsn(value: Any?) {
                        if (value != "x86_64") return super.visitLdcInsn(value)
                        // The device's ABI is read in the coroutine itself, the names in a lambda of it.
                        val now = if (name == "invokeSuspend") "armeabi-v7a" else "32bits"
                        done += now
                        super.visitLdcInsn(now)
                    }
                }

            override fun visitEnd() {
                check(done.sorted() == listOf("32bits", "armeabi-v7a")) { "UpdateManager changed: only $done was reached" }
                super.visitEnd()
            }
        }
    }
}

// --- adult folders ------------------------------------------------------------------------------
//
// Core hides them from a kids profile alone. Its search, its Home, the copies of a channel, the channels of a match
// and the order of the categories ask AdultContent instead, which hides them until the user has them shown.
abstract class AdultContentTransform : AsmClassVisitorFactory<InstrumentationParameters.None> {

    override fun isInstrumentable(classData: ClassData): Boolean = classData.className in setOf(
        "tv.own.owntv.core.content.SearchReader",
        "tv.own.owntv.core.home.HomeFeedReader",
        "tv.own.owntv.core.live.ChannelVersions\$of\$2",
        "tv.own.owntv.core.sports.RoomWatchData",
        "tv.own.owntv.core.customize.CategoryRailEditor",
    )

    override fun createClassVisitor(classContext: ClassContext, nextClassVisitor: ClassVisitor): ClassVisitor {
        val api = instrumentationContext.apiVersion.get()
        val profile = "tv/own/owntv/core/database/entity/ProfileEntity"
        val self = classContext.currentClassData.className
        var done = false
        return object : ClassVisitor(api, nextClassVisitor) {
            override fun visitMethod(access: Int, name: String, descriptor: String, signature: String?, exceptions: Array<out String>?): MethodVisitor =
                object : MethodVisitor(api, super.visitMethod(access, name, descriptor, signature, exceptions)) {
                    override fun visitMethodInsn(opcode: Int, owner: String, name: String, descriptor: String, isInterface: Boolean) {
                        if (owner == profile && name == "isKids") {
                            done = true
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, "tv/own/owntv/mobile/ui/AdultContent", "hides", "(L$profile;)Z", false)
                        } else super.visitMethodInsn(opcode, owner, name, descriptor, isInterface)
                    }
                }

            override fun visitEnd() {
                check(done) { "$self changed: isKids was not reached" }
                super.visitEnd()
            }
        }
    }
}

androidComponents {
    onVariants { variant ->
        variant.instrumentation.transformClassesWith(UpdateAbiTransform::class.java, InstrumentationScope.ALL) {}
        variant.instrumentation.transformClassesWith(AdultContentTransform::class.java, InstrumentationScope.ALL) {}
        variant.instrumentation.transformClassesWith(BrazilLeaguesTransform::class.java, InstrumentationScope.ALL) {}
        variant.instrumentation.transformClassesWith(SeriesEntriesTransform::class.java, InstrumentationScope.ALL) {}
        variant.instrumentation.transformClassesWith(TrendingM3uTransform::class.java, InstrumentationScope.ALL) {}
        variant.instrumentation.transformClassesWith(AlertWatchTransform::class.java, InstrumentationScope.ALL) {}
        variant.instrumentation.setAsmFramesComputationMode(FramesComputationMode.COPY_FRAMES)
    }
}

// --- hardcoded-literal gate ----------------------------------------------------------------
//
// The same check CI runs, moved onto the developer's own machine. CI is still the enforcing gate —
// this only makes the failure arrive seconds after writing the string instead of minutes after
// pushing it. Wired in while this app is still empty, on purpose: retrofitting it onto twenty
// finished screens is a far worse job.
//
// Deliberately NOT offered: any flag that records the literal and turns the build green. A red build
// means the string moves into core's strings_*.xml or is declared technical — those are the only two
// exits.
abstract class VerifyI18nLiterals : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val kotlinSources: ConfigurableFileCollection

    /** The checker and its two reviewed manifests: edit any of them and the verdict may change. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val toolInputs: ConfigurableFileCollection

    @get:Internal
    abstract val repoRoot: DirectoryProperty

    @get:OutputFile
    abstract val stamp: RegularFileProperty

    @get:Inject
    abstract val execOps: ExecOperations

    private fun interpreter(): String? = listOf("python", "python3").firstOrNull { candidate ->
        runCatching {
            execOps.exec {
                commandLine(candidate, "--version")
                isIgnoreExitValue = true
                standardOutput = ByteArrayOutputStream()
                errorOutput = ByteArrayOutputStream()
            }.exitValue == 0
        }.getOrDefault(false)
    }

    @TaskAction
    fun verify() {
        val python = interpreter()
        if (python == null) {
            // Failing here would block anyone without Python from building at all. Warn loudly
            // instead — CI still enforces it, so the worst case is a late failure, not a missed one.
            logger.warn(
                "\n  WARNING: Python was not found, so the hardcoded-text check did not run." +
                    "\n  Install Python 3 to catch untranslatable text before pushing; CI will still catch it.\n",
            )
            stamp.get().asFile.writeText("skipped: no python interpreter\n")
            return
        }
        val output = ByteArrayOutputStream()
        val result = execOps.exec {
            workingDir = repoRoot.get().asFile
            commandLine(python, "tools/i18n/check_hardcoded_strings.py", "verify", "--bootstrap")
            environment("PYTHONIOENCODING", "utf-8")
            isIgnoreExitValue = true
            standardOutput = output
            errorOutput = output
        }
        if (result.exitValue != 0) {
            logger.error(output.toString(Charsets.UTF_8))
            throw GradleException("Hardcoded text check failed — see the report above.")
        }
        stamp.get().asFile.writeText("ok\n")
    }
}

val verifyI18nLiterals = tasks.register<VerifyI18nLiterals>("verifyI18nLiterals") {
    group = "verification"
    description = "Fails the build on user-visible text left hardcoded in Kotlin."
    // :app is the only module in this repo. Core's own Kotlin is gated by the identical task in the
    // core repo, so a literal cannot escape by moving between the two. A new module here needs a
    // line added HERE as well as in check_hardcoded_strings.py's SRC_ROOTS — an undeclared input
    // silently skips the gate whenever only that module changed.
    kotlinSources.from(fileTree("src/main/java") { include("**/*.kt") })
    toolInputs.from(
        rootProject.file("tools/i18n/check_hardcoded_strings.py"),
        rootProject.file("tools/i18n/hardcoded_baseline.txt"),
        rootProject.file("tools/i18n/safe_literals.txt"),
    )
    repoRoot.set(rootProject.layout.projectDirectory)
    stamp.set(layout.buildDirectory.file("i18n/literal-inventory.txt"))
}

// preBuild fronts every variant, so debug compile checks and release assembles are both covered.
// Inputs are declared above, so an unchanged source tree makes this UP-TO-DATE and free.
tasks.named("preBuild") { dependsOn(verifyI18nLiterals) }

dependencies {
    // The shared engine, from its own repository — https://github.com/ahXN00/OwnTV_Core. Set
    // owntv.corePath in ~/.gradle/gradle.properties to build against its source instead of the pin.
    implementation(libs.owntv.core)
    // The shared playback engine. It renders nothing itself, which is exactly why the same engine
    // serves the TV HUD and this app's touch controls. Always on core's version.
    implementation(libs.owntv.player.core)
    // libmpv is NOT declared here. `:player-core` exposes it as `api`, so it arrives on this app's
    // compile classpath with core — which it must, because `OwnTVPlayer`'s supertype is
    // `MPVLib.EventObserver`. It was declared explicitly while the pin was older than `1.0.6`, where
    // core still hid it behind `implementation`; the pin is far past that, and two hosts each naming
    // their own version is how a packaging conflict over a native library starts.

    // Core
    implementation(libs.androidx.core.ktx)
    // The launch screen: the flip-card animation, one theme per icon colour (see themes.xml).
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.android)

    // Compose (BOM-managed) — Material 3 for touch. Never androidx.tv.*; see libs.versions.toml.
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    // Preview annotations only: @Preview appears nowhere in main, so this stays out of release.
    debugImplementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    // Window size classes — this app has to lay out for a phone and a tablet from one build.
    implementation(libs.androidx.compose.adaptive)
    implementation(libs.androidx.graphics.shapes)

    // Lifecycle / Navigation
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    // WorkManager — core's sync/EPG workers, whose auto-initializer core's manifest removes.
    implementation(libs.androidx.work.runtime)

    // Paging — core's catalog DAOs return PagingSource.
    implementation(libs.androidx.paging.runtime)
    implementation(libs.androidx.paging.compose)

    // Image loading
    // Media3's SubtitleView, for the image subtitles the engine renders through ExoPlayer.
    implementation(libs.androidx.media3.ui)
    // Reads a source's picture size and codec without playing it, for the player's Sources (SourceProbe).
    implementation(libs.androidx.media3.inspector)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.datasource.okhttp)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    // Casting. The sender half only: the Chromecast decodes the stream itself, so nothing of the
    // playback engine crosses over — see tv.own.owntv.mobile.cast.
    implementation(libs.play.services.cast.framework)
    implementation(libs.androidx.mediarouter)

    // Local sync pairing: the camera reads the QR code the other device shows. zxing decodes it —
    // the same library core uses to draw one.
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.zxing.core)

    // Dependency injection
    implementation(platform(libs.koin.bom))
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)

    // Debug tooling
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    // Test
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)

    // Records the profile this module then packages. Recording needs a real device, so this is
    // never exercised by CI; see baselineprofile/BaselineProfileGenerator.kt.
    baselineProfile(project(":baselineprofile"))
}
