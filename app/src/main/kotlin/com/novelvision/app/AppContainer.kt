package com.novelvision.app

import android.content.Context
import androidx.room.Room
import com.novelvision.app.data.BookFiles
import com.novelvision.app.data.BookRepository
import com.novelvision.app.data.NetworkStatus
import com.novelvision.app.data.SettingsRepository
import com.novelvision.app.data.db.NovelVisionDb
import com.novelvision.app.work.IllustrationQueue
import com.novelvision.core.catalog.GutendexCatalog
import com.novelvision.core.image.FalImageGenerator
import com.novelvision.core.image.ImageGenerator
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Hand-made dependency container. Small app, no DI framework needed. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val db: NovelVisionDb = Room.databaseBuilder(appContext, NovelVisionDb::class.java, "novelvision.db").build()
    val files = BookFiles(appContext)
    val settings = SettingsRepository(appContext)
    val books = BookRepository(appContext, db, files)
    val network = NetworkStatus(appContext)
    val status = IllustrationStatusBoard()

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        // Image generation can take a while on fal's side.
        .readTimeout(120, TimeUnit.SECONDS)
        .callTimeout(150, TimeUnit.SECONDS)
        .build()

    val catalog = GutendexCatalog(http)
    val queue = IllustrationQueue(appContext)

    fun imageGenerator(apiKey: String): ImageGenerator = FalImageGenerator(apiKey, http)
}
