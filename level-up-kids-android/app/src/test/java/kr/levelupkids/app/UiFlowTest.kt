package kr.levelupkids.app

import android.content.Context
import androidx.core.view.drawToBitmap
import androidx.test.core.app.ApplicationProvider
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 실제 MainActivity 를 Robolectric 위에서 실행하여 사용자 흐름을 검증한다.
 * (온보딩 → 미션 완료 요청 → 부모 PIN → 승인 → 적립 → 게임 시간 승인/타이머)
 * 화면 캡처는 app/screenshots/ 에 저장된다.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h780dp-xxhdpi")
class UiFlowTest {
    /** 테스트마다 앱 데이터를 비운다 (DataStore 는 프로세스 단위 싱글톤이라 테스트 간 공유되므로). */
    private val reset = TestRule { base, _ ->
        object : Statement() {
            override fun evaluate() {
                runBlocking { (ApplicationProvider.getApplicationContext<Context>() as LevelUpApp).container.repo.deleteAllData() }
                base.evaluate()
            }
        }
    }
    private val composeRule = createAndroidComposeRule<MainActivity>()
    @get:Rule val chain: RuleChain = RuleChain.outerRule(reset).around(composeRule)
    private val rule get() = composeRule

    private fun shot(name: String) { rule.waitForIdle(); captureScreenRoboImage("screenshots/$name.png") }

    private fun waitTag(tag: String, timeout: Long = 15_000) = rule.waitUntil(timeout) {
        rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitText(text: String, timeout: Long = 15_000) = rule.waitUntil(timeout) {
        rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun enterPin(pin: String) {
        waitTag("pinDialog")
        pin.forEach { rule.onNodeWithTag("pin_$it").performClick() }
        rule.onNodeWithTag("pin_확인").performClick()
    }

    private fun onboard(name: String = "민준", pin: String = "1234") {
        waitTag("onboard_name")
        rule.onNodeWithTag("onboard_name").performTextInput(name)
        rule.onNodeWithTag("onboard_pin").performTextInput(pin)
        rule.onNodeWithTag("onboard_pin2").performTextInput(pin)
        rule.onNodeWithTag("onboard_start").performClick()
        waitTag("availableMinutes")
    }

    private fun back() {
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun SemanticsNodeInteraction.scrollTo(tag: String) = performScrollToNode(hasTestTag(tag))

    @Test fun fullFlow_lightMode() {
        waitTag("onboard_name")
        shot("01_onboarding_light")
        onboard()
        rule.onNodeWithTag("availableMinutes").assertExists()
        assertEquals("0", textOf("availableMinutes"))
        shot("02_home_light")

        // 1) 아이: 미션 완료 요청 → 승인 대기
        val hwId = missionId("부모가 말하기 전에 숙제 시작")
        rule.onNodeWithTag("homeList").scrollTo("request_$hwId")
        rule.onNodeWithTag("request_$hwId").performClick()
        waitText("부모님 승인 기다리는 중")

        // 2) 부모 PIN 보호: 잘못된 PIN 거부
        rule.onNodeWithTag("parentButton").performClick()
        enterPin("9999")
        waitText("PIN이 맞지 않아요")
        shot("03_pin_wrong_light")
        rule.onNodeWithTag("pin_⌫").assertExists()
        // 올바른 PIN
        "1234".forEach { rule.onNodeWithTag("pin_$it").performClick() }
        rule.onNodeWithTag("pin_확인").performClick()
        waitTag("menu_parent/approvals")
        shot("04_parent_home_light")

        // 3) 승인 → 적립
        rule.onNodeWithTag("menu_parent/approvals").performClick()
        val cId = runBlocking { app().container.repo.dao.getAllCompletions().single().id }
        waitTag("approve_$cId")
        shot("05_approvals_light")
        rule.onNodeWithTag("approve_$cId").performClick()
        waitText("이번 주 승인 완료 (1)")
        back(); back()
        waitTag("availableMinutes")
        rule.waitUntil(10_000) { textOf("availableMinutes") == "10" }
        shot("06_home_after_approval_light")

        // 4) 게임 시간: 10분 선택 → 부모 승인 → 타이머 시작
        rule.onNodeWithTag("tab_game").performClick()
        waitTag("choose_10")
        rule.onNodeWithTag("choose_15").performClick()
        waitTag("insufficient")   // 10분 보유 → 15분 사용 불가
        rule.onNodeWithTag("choose_10").performClick()
        shot("07_game_choose_light")
        rule.onNodeWithTag("startGame").performClick()
        enterPin("1234")
        waitTag("remaining")
        shot("08_game_timer_light")

        // 5) 기타 화면
        rule.onNodeWithTag("tab_missions").performClick(); rule.waitForIdle(); shot("09_missions_light")
        rule.onNodeWithTag("tab_money").performClick(); waitTag("cash"); shot("10_allowance_light")
        rule.onNodeWithTag("tab_growth").performClick(); waitText("주차 / 12주"); shot("11_growth_light")
    }

    @Config(qualifiers = "+night")
    @Test fun darkMode_rendersDarkTheme() {
        onboard("서준", "4321")
        shot("21_home_dark")
        val px = screenPixels()
        // 화면 하단 여백 부근의 배경색이 어두운지 확인 (다크 테마 배경 #0E1020)
        val c = px[6, (px.height * 0.5f).toInt()]
        val lum = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue
        assertTrue("다크 모드 배경이 어두워야 함 (luminance=$lum)", lum < 0.35f)
        rule.onNodeWithTag("tab_game").performClick(); waitTag("startGame"); shot("22_game_dark")
        rule.onNodeWithTag("tab_money").performClick(); waitTag("cash"); shot("23_allowance_dark")
        rule.onNodeWithTag("tab_growth").performClick(); waitText("주차 / 12주"); shot("24_growth_dark")
        rule.onNodeWithTag("tab_home").performClick()
        rule.onNodeWithTag("parentButton").performClick()
        enterPin("4321")
        waitTag("menu_parent/settlement")
        rule.onNodeWithTag("menu_parent/settlement").performClick()
        waitTag("settlement")
        shot("25_settlement_dark")
        // 수동 리셋: 확인 문구 → PIN → 최종 확인
        rule.onNodeWithTag("settlement").performScrollToNode(hasTestTag("newWeek"))
        rule.onNodeWithTag("newWeek").performClick()
        waitText("이번 주 기록을 보관하고 새로운 주를 시작하시겠습니까?")
        shot("26_reset_confirm_dark")
        rule.onNodeWithText("계속").performClick()
        enterPin("4321")
        waitText("최종 확인")
        rule.onNodeWithText("새로운 주 시작").performClick()
        rule.waitUntil(15_000) { runBlocking { app().container.repo.dao.getActiveWeek()?.number } == 2 }
        val weeks = runBlocking { app().container.repo.dao.getWeeks() }
        assertEquals(listOf(1, 2), weeks.map { it.number })
        assertEquals(kr.levelupkids.app.data.WeekStatus.CLOSED, weeks.first().status)
    }

    @Test fun lightMode_isLight() {
        onboard()
        val px = screenPixels()
        val c = px[6, (px.height * 0.5f).toInt()]
        val lum = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue
        assertTrue("라이트 모드 배경은 밝아야 함 (luminance=$lum)", lum > 0.6f)
    }

    /** 실제 렌더링된 화면 픽셀 (Robolectric Native Graphics) */
    private fun screenPixels(): IntPixels {
        var bmp: android.graphics.Bitmap? = null
        rule.activityRule.scenario.onActivity { bmp = it.window.decorView.rootView.drawToBitmap() }
        return IntPixels(bmp!!)
    }

    class IntPixels(private val b: android.graphics.Bitmap) {
        val width get() = b.width
        val height get() = b.height
        operator fun get(x: Int, y: Int): androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color(b.getPixel(x, y))
    }

    private fun app() = ApplicationProvider.getApplicationContext<Context>() as LevelUpApp
    private fun missionId(title: String): Long = runBlocking {
        val all = app().container.repo.dao.getAllMissions()
        all.first { it.title == title }.id
    }

    private fun textOf(tag: String): String = runBlocking {
        val node = rule.onNodeWithTag(tag).fetchSemanticsNode()
        node.config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString("") { it.text }
    }
}
