import java.io.File
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations

abstract class BuildTinyAsrNativeLibsTask : DefaultTask() {
    @get:Inject
    abstract val execOperations: ExecOperations

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val buildScript: RegularFileProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val nativeSources: ConfigurableFileCollection

    @get:Input
    abstract val abis: ListProperty<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun buildNativeLibs() {
        val outDir = outputDir.get().asFile
        outDir.deleteRecursively()
        outDir.mkdirs()
        execOperations.exec {
            commandLine(
                "bash",
                buildScript.get().asFile.absolutePath,
                outDir.absolutePath,
                abis.get().joinToString(","),
            )
        }
    }
}

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt.android)
}

android {
    namespace = "com.deutschpath.core.speech"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.all { test ->
            val runHostJni = providers.systemProperty("deutschpath.runHostJniTest").orNull
            val javaLibPath = providers.systemProperty("java.library.path").orNull
            runHostJni?.let { value ->
                test.systemProperty("deutschpath.runHostJniTest", value)
            }
            javaLibPath?.let { value ->
                val normalizedEntries = value.split(File.pathSeparator)
                    .filter { it.isNotBlank() }
                    .map { dir ->
                        val f = File(dir)
                        if (f.isAbsolute) f else rootProject.file(dir)
                    }
                if (normalizedEntries.isNotEmpty()) {
                    test.systemProperty(
                        "java.library.path",
                        normalizedEntries.joinToString(File.pathSeparator) { it.absolutePath },
                    )
                    if (runHostJni.equals("true", ignoreCase = true)) {
                        val soFiles = normalizedEntries
                            .map { dir -> File(dir, "libtinyasr_jni.so") }
                            .filter { it.isFile }
                        if (soFiles.isNotEmpty()) {
                            test.inputs.files(soFiles).withPathSensitivity(PathSensitivity.NAME_ONLY)
                        }
                    }
                }
            }
        }
    }
}

val tinyAsrNativeDir = layout.projectDirectory.dir("native")
val buildTinyAsrNativeLibs = tasks.register<BuildTinyAsrNativeLibsTask>("buildTinyAsrNativeLibs") {
    buildScript.set(tinyAsrNativeDir.file("build_android_jni.sh"))
    nativeSources.from(
        tinyAsrNativeDir.file("tinyasr_static/Cargo.toml"),
        tinyAsrNativeDir.file("tinyasr_static/Cargo.lock"),
        tinyAsrNativeDir.dir("tinyasr_static/src").asFileTree,
        tinyAsrNativeDir.file("third_party/tinyasr/Cargo.toml"),
        tinyAsrNativeDir.dir("third_party/tinyasr/src").asFileTree,
        tinyAsrNativeDir.dir("jni").asFileTree,
    )
    abis.set(listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86"))
    outputDir.set(layout.buildDirectory.dir("generated/jniLibs/tinyasr"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.jniLibs?.addGeneratedSourceDirectory(
            buildTinyAsrNativeLibs,
            BuildTinyAsrNativeLibsTask::outputDir,
        )
    }
}

dependencies {
    api(project(":core:model"))
    api(project(":core:domain"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.mlkit.genai.speech.recognition)
    implementation(libs.mlkit.genai.text.to.speech)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
