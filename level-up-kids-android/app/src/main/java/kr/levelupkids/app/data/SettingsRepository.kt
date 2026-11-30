package kr.levelupkids.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kr.levelupkids.app.domain.PinHasher

enum class ThemeMode(val label: String) { SYSTEM("시스템 설정 따르기"), LIGHT("밝은 화면"), DARK("어두운 화면") }

/** DataStore 에 저장되는 앱 설정. PIN 은 해시와 솔트만 저장한다(평문 저장 안 함). */
@Serializable
data class AppSettings(
    val onboarded: Boolean = false,
    val pinHash: String = "",
    val pinSalt: String = "",
    val pinIterations: Int = PinHasher.DEFAULT_ITERATIONS,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val weeklyCapMinutes: Int = 180,
    val carryOverEnabled: Boolean = false,
    val baseAllowance: Long = 5_000,
    val bonusMax: Long = 3_000,
    val allowanceCap: Long = 8_000,
)

sealed interface PinResult {
    data object Ok : PinResult
    data class Wrong(val remainingAttempts: Int) : PinResult
    data class Locked(val untilMillis: Long) : PinResult
}

class SettingsRepository(
    private val store: DataStore<Preferences>,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private object K {
        val onboarded = booleanPreferencesKey("onboarded")
        val pinHash = stringPreferencesKey("pin_hash")
        val pinSalt = stringPreferencesKey("pin_salt")
        val pinIter = intPreferencesKey("pin_iterations")
        val theme = stringPreferencesKey("theme_mode")
        val cap = intPreferencesKey("weekly_cap")
        val carry = booleanPreferencesKey("carry_over")
        val base = longPreferencesKey("base_allowance")
        val bonus = longPreferencesKey("bonus_max")
        val allowCap = longPreferencesKey("allowance_cap")
        val failed = intPreferencesKey("pin_failed")
        val lockUntil = longPreferencesKey("pin_lock_until")
    }

    val settings: Flow<AppSettings> = store.data.map { it.toSettings() }

    suspend fun current(): AppSettings = settings.first()

    private fun Preferences.toSettings() = AppSettings(
        onboarded = this[K.onboarded] ?: false,
        pinHash = this[K.pinHash] ?: "",
        pinSalt = this[K.pinSalt] ?: "",
        pinIterations = this[K.pinIter] ?: PinHasher.DEFAULT_ITERATIONS,
        themeMode = runCatching { ThemeMode.valueOf(this[K.theme] ?: "SYSTEM") }.getOrDefault(ThemeMode.SYSTEM),
        weeklyCapMinutes = this[K.cap] ?: 180,
        carryOverEnabled = this[K.carry] ?: false,
        baseAllowance = this[K.base] ?: 5_000,
        bonusMax = this[K.bonus] ?: 3_000,
        allowanceCap = this[K.allowCap] ?: 8_000,
    )

    suspend fun replaceAll(s: AppSettings) {
        store.edit {
            it.clear()
            it[K.onboarded] = s.onboarded
            it[K.pinHash] = s.pinHash
            it[K.pinSalt] = s.pinSalt
            it[K.pinIter] = s.pinIterations
            it[K.theme] = s.themeMode.name
            it[K.cap] = s.weeklyCapMinutes
            it[K.carry] = s.carryOverEnabled
            it[K.base] = s.baseAllowance
            it[K.bonus] = s.bonusMax
            it[K.allowCap] = s.allowanceCap
        }
    }

    suspend fun clear() = store.edit { it.clear() }

    suspend fun setOnboarded(v: Boolean) = store.edit { it[K.onboarded] = v }
    suspend fun setTheme(m: ThemeMode) = store.edit { it[K.theme] = m.name }
    suspend fun setCarryOver(v: Boolean) = store.edit { it[K.carry] = v }
    suspend fun setWeeklyCap(v: Int) = store.edit { it[K.cap] = v.coerceIn(10, 1000) }
    suspend fun setAllowance(base: Long, bonusMax: Long, cap: Long) = store.edit {
        it[K.base] = base.coerceAtLeast(0)
        it[K.bonus] = bonusMax.coerceAtLeast(0)
        it[K.allowCap] = cap.coerceAtLeast(0)
    }

    // ---------------- PIN ----------------
    fun isValidPinFormat(pin: String) = pin.length in 4..6 && pin.all { it.isDigit() }

    suspend fun setPin(pin: String) {
        require(isValidPinFormat(pin)) { "PIN은 숫자 4~6자리여야 합니다." }
        val salt = PinHasher.newSalt()
        val hash = PinHasher.hash(pin, salt, PinHasher.DEFAULT_ITERATIONS)
        store.edit {
            it[K.pinSalt] = PinHasher.encode(salt)
            it[K.pinHash] = PinHasher.encode(hash)
            it[K.pinIter] = PinHasher.DEFAULT_ITERATIONS
            it[K.failed] = 0
            it[K.lockUntil] = 0
        }
    }

    suspend fun hasPin(): Boolean = current().pinHash.isNotEmpty()

    /** 5회 연속 실패 시 30초 잠금. 이후 실패마다 잠금 시간이 늘어난다(최대 5분). */
    suspend fun verifyPin(pin: String): PinResult {
        val prefs = store.data.first()
        val now = clock()
        val lockUntil = prefs[K.lockUntil] ?: 0
        if (lockUntil > now) return PinResult.Locked(lockUntil)
        val s = prefs.toSettings()
        if (s.pinHash.isEmpty()) return PinResult.Wrong(0)
        val ok = PinHasher.verify(pin, PinHasher.decode(s.pinSalt), PinHasher.decode(s.pinHash), s.pinIterations)
        if (ok) {
            store.edit { it[K.failed] = 0; it[K.lockUntil] = 0 }
            return PinResult.Ok
        }
        val failed = (prefs[K.failed] ?: 0) + 1
        return if (failed >= MAX_ATTEMPTS) {
            val over = failed - MAX_ATTEMPTS
            val lockMs = (30_000L shl over.coerceAtMost(3)).coerceAtMost(300_000L)
            val until = now + lockMs
            store.edit { it[K.failed] = failed; it[K.lockUntil] = until }
            PinResult.Locked(until)
        } else {
            store.edit { it[K.failed] = failed }
            PinResult.Wrong(MAX_ATTEMPTS - failed)
        }
    }

    companion object { const val MAX_ATTEMPTS = 5 }
}
