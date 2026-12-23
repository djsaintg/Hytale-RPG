import java.util.Properties
import java.util.zip.ZipFile
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO

plugins {
    java
}

group = property("pluginGroup") as String
version = property("pluginVersion") as String

// Where Hytale is installed. Defaults to the Flatpak launcher's folders under your home
// directory; override with -PhytaleDir=... / -PhytaleModsDir=... or in local.properties.
val localProperties = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun setting(name: String, default: String): String =
    findProperty(name) as String? ?: localProperties.getProperty(name) ?: default
val hytaleData = System.getProperty("user.home") + "/.var/app/com.hypixel.HytaleLauncher/data/Hytale"

val hytaleDir = file(setting("hytaleDir", "$hytaleData/install/release/package/game/latest"))
val serverJar = hytaleDir.resolve("Server/HytaleServer.jar")
val hytaleModsDir = file(setting("hytaleModsDir", "$hytaleData/UserData/Mods"))
// Compile against the local install if present, otherwise the official Hytale Maven repo
// (server API jar only; running a server still needs a local install for Assets.zip).
val localServer = serverJar.exists()
val hytaleVersion = setting("hytaleVersion", "0.8.2")
val hasServer = true

repositories {
    mavenCentral()
    maven("https://maven.hytale.com/release") { content { includeGroup("com.hypixel.hytale") } }
}

// The game logic (src/main: quests, dialogue, leveling, zones...) has no Hytale dependency and is
// unit-tested on its own. The Hytale layer (src/hytale) is only compiled when the server jar exists.
sourceSets {
    main {
        if (hasServer) java.srcDir("src/hytale/java")
    }
}

dependencies {
    // The server jar is provided at runtime by Hytale itself (it also bundles Gson).
    if (localServer) compileOnly(files(serverJar)) else compileOnly("com.hypixel.hytale:Server:$hytaleVersion")
    testImplementation("com.google.code.gson:gson:2.11.0")
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
    testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    // HytaleServer.jar is built for Java 25; any JDK >= 25 can compile with --release 25.
    options.release.set(25)
}

// Pieces of Hytale's own art that our pack reuses (a mod can't point its models at art under
// Blocks/, so it needs its own copy). They are Hypixel's, so they are NOT in this repo: the build
// takes them from YOUR Hytale install's Assets.zip and puts the results in the jar.
//  - plain copies under our own names (menu slot, wagon model + texture);
//  - the 1x menu slot, made by halving the 2x one;
//  - the shop signs: the vanilla tavern sign with OUR painted icon on top. Only the icon layers
//    (transparent except our own pixels) live in this repo, in art/shop-sign-icons/.
val assetsZip = hytaleDir.resolve("Assets.zip")
val vanillaCopies = linkedMapOf(
    "Common/UI/ItemQualities/Slots/SlotDefault@2x.png" to "Common/UI/Custom/HytaleRPG/MenuSlot@2x.png",
    "Common/Blocks/Decorative_Sets/Halloween/Halloween_Wagon.blockymodel" to "Common/Items/HytaleRPG/Wagon/Rpg_Wagon.blockymodel",
    "Common/Blocks/Decorative_Sets/Halloween/Halloween_Wagon_Texture.png" to "Common/Items/HytaleRPG/Wagon/Rpg_Wagon_Texture.png",
)
val vanillaHalved = mapOf("Common/UI/Custom/HytaleRPG/MenuSlot@2x.png" to "Common/UI/Custom/HytaleRPG/MenuSlot.png")
val signBase = "Common/Blocks/Decorative_Sets/Tavern/TavernSign_Texture.png"
val signIcons = layout.projectDirectory.dir("art/shop-sign-icons")
val signOut = "Common/Blocks/HytaleRPG/ShopSigns"
val vanillaDir = layout.buildDirectory.dir("generated/vanilla-assets")

fun zipEntryBytes(zip: ZipFile, name: String): ByteArray =
    zip.getInputStream(zip.getEntry(name) ?: throw GradleException(
        "$name is not in Assets.zip any more (did a Hytale update move it?)")).use { it.readBytes() }

val copyVanillaAssets = tasks.register("copyVanillaAssets") {
    group = "hytale"
    description = "Builds the reused vanilla art (copies, halved slot, shop signs) from your local Hytale Assets.zip."
    inputs.property("assetsZip", assetsZip.absolutePath)
    inputs.property("assetsZipStamp", if (assetsZip.exists()) assetsZip.lastModified() else 0L)
    inputs.property("files", vanillaCopies.toString() + vanillaHalved + signBase)
    inputs.dir(signIcons)
    outputs.dir(vanillaDir)
    doLast {
        val out = vanillaDir.get().asFile
        out.deleteRecursively()
        if (!assetsZip.exists()) {
            throw GradleException("Hytale's Assets.zip not found at $assetsZip. Install Hytale or set hytaleDir (see README).")
        }
        ZipFile(assetsZip).use { zip ->
            vanillaCopies.forEach { (src, dst) ->
                val target = out.resolve(dst)
                target.parentFile.mkdirs()
                target.writeBytes(zipEntryBytes(zip, src))
            }
            vanillaHalved.forEach { (src, dst) ->
                val big = ImageIO.read(out.resolve(src))
                val small = BufferedImage(big.width / 2, big.height / 2, BufferedImage.TYPE_INT_ARGB)
                small.createGraphics().apply {
                    setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
                    drawImage(big, 0, 0, small.width, small.height, null)
                    dispose()
                }
                ImageIO.write(small, "png", out.resolve(dst))
            }
            val base = ImageIO.read(ByteArrayInputStream(zipEntryBytes(zip, signBase)))
            out.resolve(signOut).mkdirs()
            signIcons.asFile.listFiles { f -> f.name.endsWith("_Icon.png") }?.sorted()?.forEach { iconFile ->
                val icon = ImageIO.read(iconFile)
                if (icon.width != base.width || icon.height != base.height) {
                    throw GradleException("${iconFile.name} is ${icon.width}x${icon.height}, the tavern sign is ${base.width}x${base.height}")
                }
                val sign = BufferedImage(base.width, base.height, BufferedImage.TYPE_INT_ARGB)
                for (y in 0 until base.height) for (x in 0 until base.width) {
                    val p = icon.getRGB(x, y)
                    sign.setRGB(x, y, if ((p ushr 24) != 0) p else base.getRGB(x, y))   // our pixel wins
                }
                ImageIO.write(sign, "png", out.resolve(signOut).resolve(iconFile.name.replace("_Icon.png", "_Texture.png")))
            }
        }
    }
}

tasks.processResources {
    inputs.property("version", project.version)
    filesMatching("manifest.json") {
        expand("version" to project.version)
    }
    from(copyVanillaAssets)
}

tasks.jar {
    archiveBaseName.set("HytaleRPG")
}

// Copies the built jar into the Hytale client's Mods folder.
tasks.register<Copy>("installMod") {
    group = "hytale"
    description = "Builds the plugin and copies it into the Hytale UserData/Mods folder."
    dependsOn(tasks.jar)
    doFirst {
        hytaleModsDir.listFiles { f -> f.name.startsWith("HytaleRPG-") && f.name.endsWith(".jar") }
            ?.forEach { it.delete() }
    }
    from(tasks.jar.flatMap { it.archiveFile })
    into(hytaleModsDir)
}

// Runs a local dedicated server from ./run with this plugin loaded.
tasks.register<JavaExec>("runServer") {
    group = "hytale"
    description = "Starts a local Hytale server in ./run with this plugin installed."
    dependsOn(tasks.jar)
    val runDir = layout.projectDirectory.dir("run").asFile
    doFirst {
        runDir.resolve("mods").mkdirs()
        runDir.resolve("mods").listFiles { f -> f.name.startsWith("HytaleRPG-") && f.name.endsWith(".jar") }
            ?.forEach { it.delete() }
        copy {
            from(tasks.jar.flatMap { it.archiveFile })
            into(runDir.resolve("mods"))
        }
    }
    workingDir = runDir
    classpath = files(serverJar)
    mainClass.set("com.hypixel.hytale.Main")
    args("--assets", hytaleDir.resolve("Assets.zip").absolutePath, "--disable-sentry")
    standardInput = System.`in`
}
