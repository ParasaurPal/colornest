package com.colornest.app.data.worker

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.colornest.app.data.ai.GeminiTaggingService
import com.colornest.app.data.drive.GoogleDriveService
import com.colornest.app.data.local.AppDatabase
import com.colornest.app.data.repository.ColorNestRepository
import kotlinx.coroutines.CancellationException

class CopyDriveUploadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val copyId = inputData.getLong(KEY_COPY_ID, -1L)
        val oauthToken = inputData.getString(KEY_OAUTH_TOKEN)

        if (copyId <= 0L) {
            return Result.failure()
        }
        if (oauthToken.isNullOrBlank()) {
            Log.d(TAG, "No OAuth token available; skipping Drive upload for copy $copyId")
            return Result.success()
        }

        val database = AppDatabase.getDatabase(applicationContext)
        val repository = ColorNestRepository(
            context = applicationContext,
            dao = database.illustrationDao(),
            driveService = GoogleDriveService(applicationContext),
            taggingService = GeminiTaggingService(applicationContext)
        )

        return try {
            val uploaded = repository.uploadCopyToDrive(copyId, oauthToken)
            if (uploaded) {
                Result.success()
            } else if (runAttemptCount < 2) {
                Result.retry()
            } else {
                Result.failure()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed uploading coloring copy $copyId to Drive", e)
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val TAG = "CopyDriveUploadWorker"
        const val WORK_TAG = "copy_drive_upload_work"
        const val KEY_COPY_ID = "copy_id"
        const val KEY_OAUTH_TOKEN = "oauth_token"
    }
}
