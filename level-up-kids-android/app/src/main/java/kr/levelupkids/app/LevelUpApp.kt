package kr.levelupkids.app

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import kr.levelupkids.app.data.AppDatabase
import kr.levelupkids.app.data.BackupManager
import kr.levelupkids.app.data.LevelUpRepository
import kr.levelupkids.app.data.SettingsRepository
import kr.levelupkids.app.timer.TimerController

private val Context.settingsStore by preferencesDataStore(name = "levelup_settings")

/** 간단한 수동 의존성 컨테이너 */
class AppContainer(context: Context) {
    val db = AppDatabase.build(context)
    val settings = SettingsRepository(context.settingsStore)
    val repo = LevelUpRepository(db, settings)
    val backup = BackupManager(db, settings)
    val timer = TimerController(context, repo)
}

class LevelUpApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.timer.ensureChannels()
    }
}
