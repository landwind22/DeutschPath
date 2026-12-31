package com.deutschpath.core.data.packs

import android.content.Context
import com.deutschpath.core.data.db.ContentPackEntity
import com.deutschpath.core.data.db.CurriculumDao
import com.deutschpath.core.data.db.ExerciseEntity
import com.deutschpath.core.data.db.GrammarGuideEntity
import com.deutschpath.core.data.db.LessonEntity
import com.deutschpath.core.data.db.PackDao
import com.deutschpath.core.data.db.RadioEpisodeEntity
import com.deutschpath.core.data.db.SectionEntity
import com.deutschpath.core.data.db.StoryEntity
import com.deutschpath.core.data.db.UnitEntity
import com.deutschpath.core.data.db.VideoLessonEntity
import com.deutschpath.core.data.db.VocabEntity
import com.deutschpath.core.model.CefrLevel
import com.deutschpath.core.model.ContentPackPayload
import com.deutschpath.core.model.Exercise
import com.deutschpath.core.model.GrammarGuide
import com.deutschpath.core.model.PackInstallState
import com.deutschpath.core.model.RadioEpisode
import com.deutschpath.core.model.StoryDialogue
import com.deutschpath.core.model.VideoLesson
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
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
    private val packMutex = Mutex()

    suspend fun <T> withPackLock(block: suspend () -> T): T = packMutex.withLock { block() }

    suspend fun removePack(packId: String) = packMutex.withLock {
        withContext(Dispatchers.IO) {
            curriculumDao.removePackContent(packId)
            packDao.updatePackState(packId, PackInstallState.AVAILABLE.name, 0)
        }
    }

    suspend fun ingestFromAsset(
        packId: String,
        assetFileName: String,
        onProgress: suspend (Int) -> Unit = {},
    ): String = ingestFromAssetInternal(packId, assetFileName, lockAlreadyHeld = false, onProgress = onProgress)

    suspend fun ingestFromAssetUnderLock(
        packId: String,
        assetFileName: String,
        onProgress: suspend (Int) -> Unit = {},
    ): String = ingestFromAssetInternal(packId, assetFileName, lockAlreadyHeld = true, onProgress = onProgress)

    private suspend fun ingestFromAssetInternal(
        packId: String,
        assetFileName: String,
        lockAlreadyHeld: Boolean,
        onProgress: suspend (Int) -> Unit,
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
        val commit: suspend () -> Unit = {
            ensureActive()
            ingestPayload(payload)
            runCatching {
                onProgress(90)
            }.onFailure { if (it is CancellationException) throw it }
            ensureActive()
            packDao.updatePackState(
                packId = packId,
                state = PackInstallState.INSTALLED.name,
                progress = 100,
                sha256 = sha256,
            )
        }
        if (lockAlreadyHeld) commit() else packMutex.withLock { commit() }
        runCatching {
            onProgress(100)
        }.onFailure { if (it is CancellationException) throw it }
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
                radioId = it.radioId,
                videoId = it.videoId,
                roleplayId = it.roleplayId,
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
                packId = payload.packId,
                payloadJson = json.encodeToString<StoryDialogue>(it.copy(packId = payload.packId)),
            )
        }
        val radioEpisodes = payload.radioEpisodes.map {
            RadioEpisodeEntity(
                id = it.id,
                unitId = it.unitId,
                packId = payload.packId,
                payloadJson = json.encodeToString<RadioEpisode>(it.copy(packId = payload.packId)),
            )
        }
        val videoLessons = payload.videoLessons.map {
            VideoLessonEntity(
                id = it.id,
                unitId = it.unitId,
                packId = payload.packId,
                payloadJson = json.encodeToString<VideoLesson>(it.copy(packId = payload.packId)),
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
            radioEpisodes = radioEpisodes,
            videoLessons = videoLessons,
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

internal enum class PackUpgrade { NONE, METADATA_ONLY, REPLACE_CONTENT }

/** A pack that failed but still [hasContent] was installed once and its upgrade failed, so it is tried again. */
internal fun packUpgrade(stored: ContentPackEntity, catalog: ContentPackEntity, hasContent: Boolean): PackUpgrade = when {
    stored.installState == PackInstallState.FAILED.name && hasContent -> PackUpgrade.REPLACE_CONTENT
    stored.version >= catalog.version -> PackUpgrade.NONE
    stored.installState == PackInstallState.INSTALLED.name -> PackUpgrade.REPLACE_CONTENT
    else -> PackUpgrade.METADATA_ONLY
}

@Singleton
class DatabaseSeeder @Inject constructor(
    private val packDao: PackDao,
    private val ingestor: ContentPackIngestor,
) {
    suspend fun ensureSeeded() = ingestor.withPackLock {
        withContext(Dispatchers.IO) {
            packDao.insertIgnorePacks(CATALOG)
            val catalogCore = CATALOG.first { it.id == CORE_PACK_ID }
            val core = packDao.getPack(CORE_PACK_ID)
            val needsCoreIngest = core == null ||
                core.installState != PackInstallState.INSTALLED.name ||
                core.version < catalogCore.version
            if (needsCoreIngest) {
                try {
                    ingestor.ingestFromAssetUnderLock(CORE_PACK_ID, CORE_PACK_ASSET)
                    packDao.updatePackMetadata(
                        packId = catalogCore.id,
                        title = catalogCore.title,
                        description = catalogCore.description,
                        version = catalogCore.version,
                        sizeKb = catalogCore.sizeKb,
                    )
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    packDao.updatePackState(CORE_PACK_ID, PackInstallState.FAILED.name, 0)
                    throw e
                }
            }
            for (entry in CATALOG) {
                if (entry.id == CORE_PACK_ID) continue
                val existing = packDao.getPack(entry.id) ?: continue
                val upgrade = packUpgrade(existing, entry, hasContent = packDao.hasContent(entry.id))
                if (upgrade == PackUpgrade.NONE) continue
                if (upgrade == PackUpgrade.REPLACE_CONTENT) {
                    try {
                        ingestor.ingestFromAssetUnderLock(entry.id, entry.assetFileName)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Exception) {
                        packDao.updatePackState(entry.id, PackInstallState.FAILED.name, 0)
                        continue
                    }
                }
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

    companion object {
        const val CORE_PACK_ID = "pack_a1_core"
        const val CORE_PACK_ASSET = "pack_a1_core.json"
        const val BRIDGE_PACK_ID = "pack_a2_bridge"
        const val BRIDGE_PACK_ASSET = "pack_a2_bridge.json"
        const val NAVIGATOR_PACK_ID = "pack_a2_navigator"
        const val NAVIGATOR_PACK_ASSET = "pack_a2_navigator.json"
        const val CHAMPION_PACK_ID = "pack_b1_champion"
        const val CHAMPION_PACK_ASSET = "pack_b1_champion.json"
        const val VANGUARD_PACK_ID = "pack_b2_vanguard"
        const val VANGUARD_PACK_ASSET = "pack_b2_vanguard.json"
        const val MASTER_PACK_ID = "pack_c1_master"
        const val MASTER_PACK_ASSET = "pack_c1_master.json"
        const val IMMERSION_PACK_ID = "pack_immersion_media"
        const val IMMERSION_PACK_ASSET = "pack_immersion_media.json"

        val CATALOG = listOf(
            ContentPackEntity(
                id = CORE_PACK_ID,
                title = "A1 Core: Rookie & Explorer (Units 1–8)",
                description = "Sections 1–2: greetings, family, café, home, market, cases, directions, clothing & modal verbs — plus 8 stories, 4 Radio shows & 3 video lessons.",
                cefrLevel = CefrLevel.A1_INTRO.name,
                version = 4,
                assetFileName = CORE_PACK_ASSET,
                sizeKb = 166,
                isBundledCore = true,
                installState = PackInstallState.AVAILABLE.name,
                progressPercent = 0,
                sha256 = null,
            ),
            ContentPackEntity(
                id = BRIDGE_PACK_ID,
                title = "Section 3: Traveler A1–A2 (Units 9–11)",
                description = "Daily routines, separable verbs, train travel, hotels, cooking & Perfekt past tense — plus 3 stories, 2 Radio shows & 2 video lessons.",
                cefrLevel = CefrLevel.A1_A2_BRIDGE.name,
                version = 4,
                assetFileName = BRIDGE_PACK_ASSET,
                sizeKb = 66,
                isBundledCore = false,
                installState = PackInstallState.AVAILABLE.name,
                progressPercent = 0,
                sha256 = null,
            ),
            ContentPackEntity(
                id = NAVIGATOR_PACK_ID,
                title = "Section 4: Navigator A2 Core (Units 12–15)",
                description = "Health & doctor, workplace calls, dative & two-way prepositions, and subordinate clauses (weil/dass/wenn) — plus 4 stories, 3 Radio shows & 2 videos.",
                cefrLevel = CefrLevel.A2.name,
                version = 3,
                assetFileName = NAVIGATOR_PACK_ASSET,
                sizeKb = 83,
                isBundledCore = false,
                installState = PackInstallState.AVAILABLE.name,
                progressPercent = 0,
                sha256 = null,
            ),
            ContentPackEntity(
                id = CHAMPION_PACK_ID,
                title = "Section 5: Champion B1 (Units 16–18)",
                description = "Media & society, narrative Präteritum & Genitive, Konjunktiv II, passive voice & relative clauses — plus 3 stories, 2 Radio shows & 2 videos.",
                cefrLevel = CefrLevel.B1.name,
                version = 3,
                assetFileName = CHAMPION_PACK_ASSET,
                sizeKb = 65,
                isBundledCore = false,
                installState = PackInstallState.AVAILABLE.name,
                progressPercent = 0,
                sha256 = null,
            ),
            ContentPackEntity(
                id = IMMERSION_PACK_ID,
                title = "Immersion Media Pack (Stories, Radio & Video)",
                description = "Bonus standalone pack: 4 cultural stories, 4 DeutschRadio episodes & 3 city video lessons across Berlin, Vienna & the Alps.",
                cefrLevel = CefrLevel.A1_A2_BRIDGE.name,
                version = 2,
                assetFileName = IMMERSION_PACK_ASSET,
                sizeKb = 16,
                isBundledCore = false,
                installState = PackInstallState.AVAILABLE.name,
                progressPercent = 0,
                sha256 = null,
            ),
            ContentPackEntity(
                id = VANGUARD_PACK_ID,
                title = "Section 6: Vanguard B2 (Units 19–21)",
                description = "Adjective declension & comparisons, Genitive & Da-/Wo-compounds, reflexives, banking & emergencies — plus 3 stories, 3 Radio shows & 2 videos.",
                cefrLevel = CefrLevel.B2.name,
                version = 3,
                assetFileName = VANGUARD_PACK_ASSET,
                sizeKb = 69,
                isBundledCore = false,
                installState = PackInstallState.AVAILABLE.name,
                progressPercent = 0,
                sha256 = null,
            ),
            ContentPackEntity(
                id = MASTER_PACK_ID,
                title = "Section 7: Master C1 (Units 22–24)",
                description = "Full passive voice, past Konjunktiv II & Konjunktiv I reported speech, word formation, N-declension & native idioms — plus 3 stories, 3 Radio shows & 2 videos.",
                cefrLevel = CefrLevel.C1.name,
                version = 3,
                assetFileName = MASTER_PACK_ASSET,
                sizeKb = 69,
                isBundledCore = false,
                installState = PackInstallState.AVAILABLE.name,
                progressPercent = 0,
                sha256 = null,
            ),
        )
    }
}
