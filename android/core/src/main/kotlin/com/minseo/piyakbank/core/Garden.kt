package com.minseo.piyakbank.core

/** 텃밭 농장에 심는 작물 하나. 씨앗을 포인트로 사서 심으면 근무 타이머로 일한 시간만큼 자란다. */
data class Crop(
    val id: String,
    val name: String,
    val price: Int,
    /** 다 자라는 데 필요한 근무 시간(휴식 제외). */
    val growMillis: Long,
    /** 씨앗 봉투에 적힌 한 줄 소개. */
    val blurb: String,
    /** 수확하면서 하는 말. 정해 둔 문장만 쓴다. */
    val line: String,
)

/**
 * 텃밭은 한 칸이다. 심기는 원장에 `seed.<id>` 구매 기록(-가격), 수확은 `harvest.<id>` 0포인트
 * 기록으로만 남는다. 아이템 카탈로그·도감 개수·레벨은 그대로다.
 *
 * 작물은 보상과 같은 근거로만 자란다: 근무 타이머가 단조 시계로 잰 구간(끝난 근무의 불변
 * 영수증과 진행 중인 근무의 추적 구간)이다. 휴식, 직접 추가하거나 고친 기록, 앞당긴 기기
 * 시각은 작물을 키우지 못한다. 심은 시각도 같은 보상 시계의 날짜로 적는다.
 */
object Garden {
    const val SEED_PREFIX = "seed."
    const val HARVEST_PREFIX = "harvest."
    const val PLACE = "farm"
    private const val HOUR = 3_600_000L

    val crops: List<Crop> = listOf(
        Crop("lettuce", "상추", 100, 1 * HOUR, "한 시간이면 쑥쑥", "상추 수확! 아삭아삭 싱싱해!"),
        Crop("carrot", "당근", 150, 2 * HOUR, "땅속에서 주황색으로", "당근 쏙! 주황색이 예쁘다!"),
        Crop("tomato", "방울토마토", 200, 3 * HOUR, "빨갛게 익으면 따요", "방울토마토 주렁주렁, 빨갛게 익었어!"),
        Crop("strawberry", "딸기", 200, 4 * HOUR, "새콤달콤 봄 맛", "딸기 수확! 새콤달콤해!"),
        Crop("corn", "옥수수", 250, 6 * HOUR, "키가 쑥쑥 자라요", "옥수수 수확! 알이 꽉 찼어!"),
        Crop("watermelon", "수박", 300, 8 * HOUR, "하루 근무만큼 기다려요", "수박 수확! 이렇게 크게 자랐어!"),
    )

    fun find(id: String): Crop? = crops.firstOrNull { it.id == id }

    /** What grows in the plot now. */
    data class Planting(val crop: Crop, val plantedMillis: Long, val grownMillis: Long) {
        val progress: Double get() = (grownMillis.toDouble() / crop.growMillis).coerceIn(0.0, 1.0)
        val isReady: Boolean get() = grownMillis >= crop.growMillis
        val remainingMillis: Long get() = maxOf(0L, crop.growMillis - grownMillis)
        /** 0 씨앗, 1 새싹, 2 자라는 중, 3 다 자람. */
        val stage: Int get() = if (isReady) 3 else if (progress >= 0.5) 2 else if (progress >= 0.12) 1 else 0
    }

    /**
     * The crop in the plot: the latest seed in ledger order, while there are more seeds than
     * harvests. Counting instead of comparing dates keeps a changed clock from hiding a crop.
     */
    fun planted(ledger: List<PointEntry>): Pair<Crop, Long>? {
        var latest: PointEntry? = null
        var seeds = 0
        var harvests = 0
        ledger.forEach { entry ->
            if (entry.kind != PointKind.PURCHASE) return@forEach
            if (entry.relatedId.startsWith(SEED_PREFIX)) { seeds++; latest = entry }
            else if (entry.relatedId.startsWith(HARVEST_PREFIX)) harvests++
        }
        val seed = latest ?: return null
        if (seeds <= harvests) return null
        val crop = find(seed.relatedId.removePrefix(SEED_PREFIX)) ?: return null
        return crop to seed.createdMillis
    }

    /** Harvest counts per crop (수확 도감). */
    fun harvested(ledger: List<PointEntry>): Map<String, Int> {
        val counts = linkedMapOf<String, Int>()
        ledger.forEach { entry ->
            if (entry.kind == PointKind.PURCHASE && entry.relatedId.startsWith(HARVEST_PREFIX)) {
                val id = entry.relatedId.removePrefix(HARVEST_PREFIX)
                counts[id] = (counts[id] ?: 0) + 1
            }
        }
        return counts
    }

    /**
     * Timer work since `sinceMillis` on the reward clock: finished shifts' receipts and the
     * running shift's tracked intervals. Pass a state projected to now for a live value.
     */
    fun workMillis(sinceMillis: Long, state: AppState): Long {
        val intervals = state.receipts.flatMap { it.intervals } + (state.active?.tracking?.intervals ?: emptyList())
        return intervals.fold(0L) { sum, interval ->
            Math.addExact(sum, maxOf(0L, interval.endMillis - maxOf(interval.startMillis, sinceMillis)))
        }
    }

    fun planting(state: AppState): Planting? {
        val (crop, plantedMillis) = planted(state.ledger) ?: return null
        return Planting(crop, plantedMillis, workMillis(plantedMillis, state))
    }
}
