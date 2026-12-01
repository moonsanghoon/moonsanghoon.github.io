package kr.levelupkids.app.domain

data class GrowthStage(
    val index: Int,
    val weeks: IntRange,
    val title: String,
    val goal: String,
    val parentTip: String,
    val nextGuide: String,
    val emoji: String,
)

object GrowthStages {
    val stages = listOf(
        GrowthStage(0, 1..2, "스스로 숙제 시작하기",
            "부모님이 말하기 전에 숙제를 먼저 시작해요.",
            "시작한 것 자체를 구체적으로 칭찬해 주세요. 결과보다 '먼저 시작한 행동'이 핵심입니다.",
            "다음 단계에서는 정해진 일정을 스스로 지키는 연습을 해요.", "📚"),
        GrowthStage(1, 3..4, "지시 없이 일정 지키기",
            "취침 준비, 준비물 챙기기 등 하루 일정을 알림 없이 지켜요.",
            "말로 지시하는 대신 '지금 몇 시지?'처럼 스스로 확인하게 질문해 주세요.",
            "다음 단계에서는 시작한 일을 끝까지 마무리하는 힘을 길러요.", "⏰"),
        GrowthStage(2, 5..6, "시작한 일 끝까지 완료하기",
            "숙제, 정리 등 시작한 일을 중간에 멈추지 않고 끝내요.",
            "끝까지 해낸 과정을 함께 돌아보며 어떤 점이 어려웠는지 물어봐 주세요.",
            "다음 단계에서는 원하는 것을 위해 기다리고 저축하는 연습을 해요.", "🏁"),
        GrowthStage(3, 7..8, "기다리고 저축하기",
            "게임 시간과 용돈을 바로 쓰지 않고 계획적으로 모아요.",
            "저축 목표를 함께 정하고, 목표에 가까워지는 과정을 자주 보여 주세요.",
            "다음 단계에서는 생활 속 독립 범위를 넓혀요.", "🐷"),
        GrowthStage(4, 9..10, "생활 독립 확대하기",
            "빨래 정리, 심부름, 식사 돕기 등 스스로 하는 일을 늘려요.",
            "새로운 일을 맡길 때는 처음 한 번은 함께하고, 이후에는 믿고 맡겨 주세요.",
            "마지막 단계에서는 보상이 없어도 스스로 실천해 봐요.", "🦁"),
        GrowthStage(5, 11..12, "보상 없이도 스스로 실천하기",
            "보상이 목적이 아니라 습관이 되도록 스스로 실천해요.",
            "보상보다 성장 자체를 함께 기뻐해 주세요. 12주 동안의 변화를 함께 돌아봅니다.",
            "12주 완주! 새로운 12주 프로젝트로 다음 목표에 도전할 수 있어요.", "🏆"),
    )

    /** 프로젝트 내 n번째 주(1부터) → 단계. 12주 이후는 마지막 단계를 유지한다. */
    fun stageForWeek(weekIndex: Int): GrowthStage =
        stages[((weekIndex - 1) / 2).coerceIn(0, stages.lastIndex)]
}

/** 레벨 시스템: 승인된 미션 10개마다 1레벨. 확률형/무한 보상 요소는 없다. */
object Leveling {
    private val titles = listOf("새싹 모험가", "견습 모험가", "용감한 탐험가", "성실한 기사", "지혜로운 마법사", "든든한 수호자", "전설의 영웅")
    fun level(totalApproved: Int) = 1 + totalApproved / 10
    fun progress(totalApproved: Int) = (totalApproved % 10) / 10f
    fun title(level: Int) = titles[(level - 1).coerceIn(0, titles.lastIndex)]
}
