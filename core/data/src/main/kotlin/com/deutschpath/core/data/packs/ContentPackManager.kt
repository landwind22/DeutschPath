package com.deutschpath.core.data.packs

import android.content.Context
import com.deutschpath.core.data.db.ContentPackEntity
import com.deutschpath.core.data.db.CurriculumDao
import com.deutschpath.core.data.db.ExerciseEntity
import com.deutschpath.core.data.db.GrammarGuideEntity
import com.deutschpath.core.data.db.LessonEntity
import com.deutschpath.core.data.db.PackDao
import com.deutschpath.core.data.db.SectionEntity
import com.deutschpath.core.data.db.StoryEntity
import com.deutschpath.core.data.db.UnitEntity
import com.deutschpath.core.data.db.VocabEntity
import com.deutschpath.core.model.CefrLevel
import com.deutschpath.core.model.ContentPackPayload
import com.deutschpath.core.model.Exercise
import com.deutschpath.core.model.GrammarGuide
import com.deutschpath.core.model.PackInstallState
import com.deutschpath.core.model.StoryDialogue
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Singleton
class ContentPackIngestor @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val curriculumDao: CurriculumDao,
    private val packDao: PackDao,
    private val json: Json,
) {
    suspend fun ingestFromAsset(
        packId: String,
        assetFileName: String,
        onProgress: suspend (Int) -> Unit = {},
    ): String = withContext(Dispatchers.IO) {
        validateAssetFileName(assetFileName)
        onProgress(15)
        val rawBytes = context.assets.open("packs/$assetFileName").use { it.readBytes() }
        val sha256 = sha256Hex(rawBytes)
        onProgress(40)
        val payload = json.decodeFromString<ContentPackPayload>(rawBytes.decodeToString())
        require(payload.packId == packId) {
            "Pack ID mismatch: expected $packId, got ${payload.packId}"
        }
        onProgress(65)
        ingestPayload(payload)
        onProgress(90)
        onProgress(100)
        packDao.updatePackState(
            packId = packId,
            state = PackInstallState.INSTALLED.name,
            progress = 100,
            sha256 = sha256,
        )
        sha256
    }

    suspend fun ingestPayload(payload: ContentPackPayload) {
        val sections = payload.sections.map {
            SectionEntity(
                id = it.id,
                title = it.title,
                subtitle = it.subtitle,
                cefrLevel = it.cefrLevel.name,
                orderIndex = it.orderIndex,
            )
        }
        val units = payload.units.map {
            UnitEntity(
                id = it.id,
                sectionId = it.sectionId,
                packId = payload.packId,
                title = it.title,
                titleGerman = it.titleGerman,
                description = it.description,
                cefrLevel = it.cefrLevel.name,
                orderIndex = it.orderIndex,
                iconKey = it.iconKey,
                objectivesJson = json.encodeToString(it.objectives),
                hasGuidebook = it.hasGuidebook,
                storyId = it.storyId,
            )
        }
        val lessons = payload.lessons.map {
            LessonEntity(
                id = it.id,
                unitId = it.unitId,
                title = it.title,
                type = it.type.name,
                orderIndex = it.orderIndex,
                xpReward = it.xpReward,
                estimatedMinutes = it.estimatedMinutes,
            )
        }
        val exercisesByLesson = payload.exercises.groupBy { it.lessonId }
        val exercises = exercisesByLesson.flatMap { (_, list) ->
            list.mapIndexed { index, exercise ->
                ExerciseEntity(
                    id = exercise.id,
                    lessonId = exercise.lessonId,
                    orderIndex = index,
                    payloadJson = json.encodeToString<Exercise>(exercise),
                )
            }
        }
        val vocabulary = payload.vocabulary.map {
            VocabEntity(
                id = it.id,
                unitId = it.unitId,
                german = it.german,
                article = it.article.name,
                plural = it.plural,
                english = it.english,
                ipa = it.ipa,
                partOfSpeech = it.partOfSpeech,
                exampleGerman = it.exampleGerman,
                exampleEnglish = it.exampleEnglish,
                notes = it.notes,
            )
        }
        val grammarGuides = payload.grammarGuides.map {
            GrammarGuideEntity(
                unitId = it.unitId,
                payloadJson = json.encodeToString<GrammarGuide>(it),
            )
        }
        val stories = payload.stories.map {
            StoryEntity(
                id = it.id,
                unitId = it.unitId,
                payloadJson = json.encodeToString<StoryDialogue>(it),
            )
        }

        curriculumDao.replacePackContent(
            packId = payload.packId,
            sections = sections,
            units = units,
            lessons = lessons,
            exercises = exercises,
            vocabulary = vocabulary,
            grammarGuides = grammarGuides,
            stories = stories,
        )
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }

    companion object {
        private val ASSET_NAME_PATTERN = Regex("^[a-z0-9_]+\\.json$")

        internal fun validateAssetFileName(name: String) {
            require(ASSET_NAME_PATTERN.matches(name)) {
                "Invalid content pack asset filename: $name"
            }
        }
    }
}

@Singleton
class DatabaseSeeder @Inject constructor(
    private val packDao: PackDao,
    private val ingestor: ContentPackIngestor,
) {
    private val mutex = Mutex()

    suspend fun ensureSeeded() = mutex.withLock {
        withContext(Dispatchers.IO) {
            packDao.insertIgnorePacks(CATALOG)
            val catalogCore = CATALOG.first { it.id == CORE_PACK_ID }
            val core = packDao.getPack(CORE_PACK_ID)
            val needsCoreIngest = core == null ||
                core.installState != PackInstallState.INSTALLED.name ||
                core.version < catalogCore.version
            if (needsCoreIngest) {
                try {
                    ingestor.ingestFromAsset(CORE_PACK_ID, CORE_PACK_ASSET)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    packDao.updatePackState(CORE_PACK_ID, PackInstallState.FAILED.name, 0)
                    throw e
                }
            }
            for (entry in CATALOG) {
                val existing = packDao.getPack(entry.id)
                if (existing != null && existing.version < entry.version) {
                    packDao.updatePackMetadata(
                        packId = entry.id,
                        title = entry.title,
                        description = entry.description,
                        version = entry.version,
                        sizeKb = entry.sizeKb,
                    )
                }
            }
        }
    }

    companion object {
        const val CORE_PACK_ID = "pack_a1_core"
        const val CORE_PACK_ASSET = "pack_a1_core.json"
        const val BRIDGE_PACK_ID = "pack_a2_bridge"
        const val BRIDGE_PACK_ASSET = "pack_a2_bridge.json"

        val CATALOG = listOf(
            ContentPackEntity(
                id = CORE_PACK_ID,
                title = "A1 Core Curriculum (Units 1–5)",
                description = "Rookie A1 Intro & Explorer A1: greetings, sein/haben, family, café, market, cases, negation, directions, weather & V2 order.",
                cefrLevel = CefrLevel.A1_INTRO.name,
                version = 1,
                assetFileName = CORE_PACK_ASSET,
                sizeKb = 83,
                isBundledCore = true,
                installState = PackInstallState.AVAILABLE.name,
                progressPercent = 0,
                sha256 = null,
            ),
            ContentPackEntity(
                id = BRIDGE_PACK_ID,
                title = "Traveler: A1–A2 Bridge (Unit 6)",
                description = "Optional modular expansion pack: daily routines, separable verbs, telling time, travel & Perfekt past tense.",
                cefrLevel = CefrLevel.A1_A2_BRIDGE.name,
                version = 1,
                assetFileName = BRIDGE_PACK_ASSET,
                sizeKb = 21,
                isBundledCore = false,
                installState = PackInstallState.AVAILABLE.name,
                progressPercent = 0,
                sha256 = null,
            ),
        )
    }
}
