package com.deutschpath.core.domain

import com.deutschpath.core.model.ContentPackPayload
import java.io.File
import kotlinx.serialization.json.Json

/** The packs the app ships, so tests check the content learners really see. */
internal object ContentPackFixtures {
    private const val PACKS_PATH = "core/data/src/main/assets/packs"
    private val json = Json { ignoreUnknownKeys = true }

    val packs: List<ContentPackPayload> by lazy {
        packsDirectory().listFiles().orEmpty()
            .filter { it.extension == "json" }
            .sortedBy { it.name }
            .map { json.decodeFromString<ContentPackPayload>(it.readText()) }
    }

    /** Gradle starts tests in the module folder and the IDE may start them in the project folder. */
    private fun packsDirectory(): File =
        generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, PACKS_PATH) }
            .first { it.isDirectory }
}
