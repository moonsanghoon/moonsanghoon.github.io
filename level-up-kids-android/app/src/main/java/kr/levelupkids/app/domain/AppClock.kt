package kr.levelupkids.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** 테스트에서 시간을 조작할 수 있도록 현재 시각을 추상화한다. */
interface AppClock {
    fun now(): Long
    fun zone(): ZoneId = ZoneId.systemDefault()
    fun today(): LocalDate = Instant.ofEpochMilli(now()).atZone(zone()).toLocalDate()
    fun todayEpoch(): Long = today().toEpochDay()

    object System : AppClock {
        override fun now(): Long = java.lang.System.currentTimeMillis()
    }
}
