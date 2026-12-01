package kr.levelupkids.app.domain

import kr.levelupkids.app.data.Mission
import kr.levelupkids.app.data.MissionCategory.*
import kr.levelupkids.app.data.RepeatPeriod.DAILY
import kr.levelupkids.app.data.RepeatPeriod.WEEKLY

object DefaultMissions {
    const val KEY_MEAL = "MEAL"
    const val KEY_SLEEP_ALONE = "SLEEP_ALONE"

    fun build(now: Long): List<Mission> = listOf(
        Mission(title = "부모가 말하기 전에 숙제 시작", description = "누가 말하지 않아도 스스로 숙제를 시작해요.", category = STUDY, rewardMinutes = 10, period = DAILY, maxCount = 1),
        Mission(title = "숙제 혼자 끝까지 완료", description = "모르는 부분은 표시해 두고, 끝까지 스스로 마무리해요.", category = STUDY, rewardMinutes = 10, period = DAILY, maxCount = 1),
        Mission(title = "20분 이내 혼자 밥 먹기", description = "스스로 식사를 시작하고 마무리해요. 빨리 먹거나 많이 먹는 것이 목표가 아니에요.", category = HABIT, rewardMinutes = 5, period = DAILY, maxCount = 1, templateKey = KEY_MEAL),
        Mission(title = "자기가 잔 자리 이불 정리", description = "일어나서 이불을 개거나 펴서 정리해요.", category = TIDY, rewardMinutes = 5, period = DAILY, maxCount = 1),
        Mission(title = "자기 방 정리", description = "바닥에 있는 물건을 제자리에 놓아요.", category = TIDY, rewardMinutes = 5, period = DAILY, maxCount = 1),
        Mission(title = "책상 정리", description = "공부가 끝나면 책상 위를 정리해요.", category = TIDY, rewardMinutes = 5, period = DAILY, maxCount = 1),
        Mission(title = "다음 날 학교 준비물 챙기기", description = "자기 전에 가방과 준비물을 스스로 챙겨요.", category = SELF, rewardMinutes = 5, period = DAILY, maxCount = 1),
        Mission(title = "스스로 양치와 세면하기", description = "말하지 않아도 스스로 씻어요.", category = SELF, rewardMinutes = 5, period = DAILY, maxCount = 1),
        Mission(title = "정해진 시간에 취침 준비", description = "약속한 시간에 스스로 잘 준비를 시작해요.", category = HABIT, rewardMinutes = 5, period = DAILY, maxCount = 1),
        Mission(title = "어려운 일 10분 혼자 해결 시도", description = "바로 도움을 청하기 전에 10분 동안 스스로 해결해 봐요.", category = INDEPENDENCE, rewardMinutes = 10, period = DAILY, maxCount = 1),
        Mission(title = "분리수거 돕기", description = "가족과 함께 분리수거를 해요.", category = FAMILY, rewardMinutes = 10, period = WEEKLY, maxCount = 2),
        Mission(title = "부모가 부탁한 안전한 심부름", description = "부모님이 부탁한 안전한 심부름을 해요.", category = FAMILY, rewardMinutes = 10, period = WEEKLY, maxCount = 2),
        Mission(title = "자기 빨래 정리", description = "마른 빨래를 개서 자기 자리에 넣어요.", category = TIDY, rewardMinutes = 10, period = WEEKLY, maxCount = 2),
        Mission(title = "혼자 잠들기 도전", description = "준비가 되었을 때 도전해요. 불안하면 단계별 도전으로 바꿀 수 있어요.", category = INDEPENDENCE, rewardMinutes = 10, period = DAILY, maxCount = 1, enabled = false, templateKey = KEY_SLEEP_ALONE),
        Mission(title = "가족 식사 준비 또는 정리 돕기", description = "수저 놓기, 그릇 옮기기 등을 도와요.", category = FAMILY, rewardMinutes = 5, period = DAILY, maxCount = 1),
        Mission(title = "독서 20분 후 내용 설명하기", description = "책을 20분 읽고 어떤 내용이었는지 가족에게 설명해요.", category = STUDY, rewardMinutes = 10, period = DAILY, maxCount = 1),
        Mission(title = "스스로 일주일 계획 세우기", description = "이번 주에 할 일과 목표를 스스로 적어요.", category = SPECIAL, rewardMinutes = 10, period = WEEKLY, maxCount = 1),
        Mission(title = "용돈기입장 작성하기", description = "이번 주 용돈을 어디에 썼는지 앱에 기록해요.", category = SELF, rewardMinutes = 5, period = WEEKLY, maxCount = 1),
    ).mapIndexed { i, m -> m.copy(sortOrder = i, createdAt = now) }

    /** 식사 미션: 시간 제한 없는 대체 버전 */
    const val MEAL_NO_LIMIT_TITLE = "스스로 식사 준비와 마무리하기"
    const val MEAL_NO_LIMIT_DESC = "수저를 놓고, 스스로 먹고, 다 먹은 그릇을 정리해요. 속도와 양은 상관없어요."

    /** 혼자 잠들기: 단계적 도전 프리셋 */
    val sleepSteps = listOf(
        "1단계: 부모님이 방 앞에서 기다리는 동안 혼자 누워 있기" to "부모님이 문 밖에 있어요. 불안하면 언제든 불러도 괜찮아요.",
        "2단계: 불 끄고 10분 혼자 있기" to "10분 뒤에 부모님이 확인하러 와요.",
        "3단계: 혼자 잠들기" to "스스로 잠들어요. 무서우면 부모님을 불러도 실패가 아니에요.",
    )
}
