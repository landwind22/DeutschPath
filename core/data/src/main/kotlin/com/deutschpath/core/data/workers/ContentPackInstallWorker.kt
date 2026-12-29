package com.deutschpath.core.data.workers

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.deutschpath.core.data.db.AchievementEntity
import com.deutschpath.core.data.db.PackDao
import com.deutschpath.core.data.db.ProgressDao
import com.deutschpath.core.data.packs.ContentPackIngestor
import com.deutschpath.core.model.AchievementId
import com.deutschpath.core.model.PackInstallState
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.time.LocalDate
import kotlinx.coroutines.CancellationException

@HiltWorker
class ContentPackInstallWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val packDao: PackDao,
    private val progressDao: ProgressDao,
    private val ingestor: ContentPackIngestor,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val packId = inputData.getString(KEY_PACK_ID) ?: return Result.failure()
        val assetFile = inputData.getString(KEY_ASSET_FILE) ?: return Result.failure()

        return try {
            val pack = packDao.getPack(packId)
            packDao.updatePackState(packId, PackInstallState.DOWNLOADING.name, 5)
            setProgress(workDataOf(KEY_PROGRESS to 5))
            ingestor.ingestFromAsset(packId, assetFile) { pct ->
                if (pct < 100) {
                    packDao.updatePackState(packId, PackInstallState.DOWNLOADING.name, pct)
                }
                setProgress(workDataOf(KEY_PROGRESS to pct))
            }
            if (pack != null && !pack.isBundledCore) {
                progressDao.insertAchievement(
                    AchievementEntity(
                        id = AchievementId.PACK_EXPLORER.name,
                        unlockedAtEpochDay = LocalDate.now().toEpochDay(),
                    ),
                )
            }
            Result.success(workDataOf(KEY_PACK_ID to packId, KEY_PROGRESS to 100))
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            packDao.updatePackState(packId, PackInstallState.FAILED.name, 0)
            Result.failure(workDataOf(KEY_ERROR to (e.message ?: "Pack installation failed")))
        }
    }

    companion object {
        const val KEY_PACK_ID = "pack_id"
        const val KEY_ASSET_FILE = "asset_file"
        const val KEY_PROGRESS = "progress"
        const val KEY_ERROR = "error"
    }
}
