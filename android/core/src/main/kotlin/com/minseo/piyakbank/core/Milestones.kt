package com.minseo.piyakbank.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 도감·근무 목표 배지. 배지는 포인트를 주지 않는다(포인트는 타이머 보상 원장만 바꾼다).
 * 근무 시간·연속 근무는 기기 현지 달력, 레벨은 타이머로 받은 포인트 기준이다.
 */
data class WorkStats(
    val paidMillis: Long = 0,
    val completedShifts: Int = 0,
    val longestStreak: Int = 0,
    val currentStreak: Int = 0,
    val bestWeekMillis: Long = 0,
    val earnedPoints: Long = 0,
    val ownedItems: Int = 0,
    val catalogItems: Int = 0,
) {
    val level: Int get() = maxOf(1L, earnedPoints / RewardPolicy.pointsPerLevel + 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    companion object {
        private const val MINUTE = 60_000L

        /** 기록 목록에서 근무 통계를 만든다. 진행 중인 근무는 시간에는 들어가지만 완료 횟수에는 빠진다. */
        fun make(records: List<List<Segment>>, active: List<Segment>?, nowMillis: Long,
                 firstWeekday: Int = PayEstimates.defaultFirstWeekday, zone: ZoneId): WorkStats {
            var paid = 0L
            val workDays = mutableSetOf<LocalDate>()
            val weeks = mutableMapOf<LocalDate, Long>()
            (records + listOfNotNull(active)).forEach { segments ->
                segments.filter { it.hourlyWage > 0 }.forEach { segment ->
                    val end = minOf(segment.endMillis ?: nowMillis, nowMillis)
                    var cursor = segment.startMillis
                    while (cursor < end) {
                        val day = Instant.ofEpochMilli(cursor).atZone(zone).toLocalDate()
                        val next = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                        if (next <= cursor) break
                        val stop = minOf(end, next)
                        val millis = stop - cursor
                        paid = Math.addExact(paid, millis)
                        // 1분 미만의 잘못 누른 기록으로 연속 근무가 이어지지 않게 한다.
                        if (millis >= MINUTE) workDays += day
                        val week = PayEstimates.weekRange(cursor, firstWeekday, zone).start
                        weeks[week] = (weeks[week] ?: 0L) + millis
                        cursor = stop
                    }
                }
            }
            val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
            val (longest, current) = streaks(workDays, today)
            return WorkStats(paidMillis = paid, completedShifts = records.size, longestStreak = longest,
                currentStreak = current, bestWeekMillis = weeks.values.maxOrNull() ?: 0L)
        }

        /** The bank's own figures: timer points for the level, items for the collection. */
        fun of(state: AppState, nowMillis: Long, firstWeekday: Int = PayEstimates.defaultFirstWeekday, zone: ZoneId): WorkStats =
            make(state.records.map { it.segments }, state.active?.segments, nowMillis, firstWeekday, zone).copy(
                earnedPoints = state.ledger.filter { it.kind == PointKind.ACCRUAL }.sumOf { it.amount },
                ownedItems = state.owned.count { Catalog.find(it.catalogId) != null },
                catalogItems = Catalog.items.size,
            )

        /** 가장 긴 연속 근무일과, 오늘 또는 어제까지 이어지는 현재 연속 근무일. */
        fun streaks(days: Set<LocalDate>, today: LocalDate): Pair<Int, Int> {
            var longest = 0
            var run = 0
            var previous: LocalDate? = null
            days.sorted().forEach { day ->
                run = if (previous?.plusDays(1) == day) run + 1 else 1
                longest = maxOf(longest, run)
                previous = day
            }
            var cursor = if (today in days) today else today.minusDays(1)
            var current = 0
            while (cursor in days) { current++; cursor = cursor.minusDays(1) }
            return longest to current
        }
    }
}

@Suppress("EnumEntryName")
enum class Milestone(val title: String, val detail: String, val unit: String) {
    firstShift("첫 출근", "근무를 한 번 마쳐요", "회"),
    hours10("열 시간의 성실함", "휴식을 뺀 근무 10시간", "시간"),
    hours50("오십 시간 베테랑", "휴식을 뺀 근무 50시간", "시간"),
    hours100("백 시간 장인", "휴식을 뺀 근무 100시간", "시간"),
    hours300("삼백 시간 전설", "휴식을 뺀 근무 300시간", "시간"),
    streak3("사흘 연속 근무", "3일 연속으로 근무해요", "일"),
    streak7("일주일 연속 근무", "7일 연속으로 근무해요", "일"),
    fullWeek("한 주 15시간", "한 주에 15시간 이상 근무해요", "시간"),
    level5("삐약이 Lv.5", "타이머 보상으로 레벨 5", ""),
    level10("삐약이 Lv.10", "타이머 보상으로 레벨 10", ""),
    collect10("수집의 첫걸음", "아이템 10개 모으기", "개"),
    collectHalf("방 절반 채우기", "도감의 절반 모으기", "개"),
    collectAll("도감 완성", "모든 아이템 모으기", "개");

    /** (현재 값, 목표 값). 둘 다 같은 단위라 진행률 막대와 문구에 그대로 쓴다. */
    fun progress(stats: WorkStats): Pair<Int, Int> {
        val hours = (stats.paidMillis / 3_600_000L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return when (this) {
            firstShift -> stats.completedShifts to 1
            hours10 -> hours to 10
            hours50 -> hours to 50
            hours100 -> hours to 100
            hours300 -> hours to 300
            streak3 -> stats.longestStreak to 3
            streak7 -> stats.longestStreak to 7
            fullWeek -> (stats.bestWeekMillis / 3_600_000L).toInt() to 15
            level5 -> stats.level to 5
            level10 -> stats.level to 10
            collect10 -> stats.ownedItems to 10
            collectHalf -> stats.ownedItems to maxOf(1, (stats.catalogItems + 1) / 2)
            collectAll -> stats.ownedItems to maxOf(1, stats.catalogItems)
        }
    }

    fun isDone(stats: WorkStats): Boolean = progress(stats).let { it.first >= it.second }

    /** 레벨은 1부터 시작하므로 진행률을 셀 때 출발점을 빼 준다. */
    private val baseline: Int get() = if (this == level5 || this == level10) 1 else 0

    fun ratio(stats: WorkStats): Double {
        val (value, target) = progress(stats)
        val span = maxOf(1, target - baseline)
        return ((value - baseline).toDouble() / span).coerceIn(0.0, 1.0)
    }

    companion object {
        /**
         * 새로 받은 배지와, 다음 비교에 쓸 '이미 축하한 배지' 목록.
         * 처음 확인할 때(`seen == null`)는 이미 받은 배지를 축하하지 않고 기록만 한다.
         * 기록을 지우거나 초기화해 조건에서 벗어난 배지는 목록에서도 빠지므로, 다시 받으면 또 축하한다.
         */
        fun newlyEarned(stats: WorkStats, seen: Set<String>?): Pair<List<Milestone>, Set<String>> {
            val done = entries.filter { it.isDone(stats) }.map { it.name }.toSet()
            if (seen == null) return emptyList<Milestone>() to done
            return entries.filter { it.name in done && it.name !in seen } to done
        }

        /** 다음 목표. 첫 근무 전에는 '첫 출근', 그 뒤에는 아직 못 받은 배지 중 진행률이 가장 높은 것(같으면 정의 순서). */
        fun next(stats: WorkStats): Milestone? {
            if (!firstShift.isDone(stats)) return firstShift
            var best: Milestone? = null
            entries.filter { !it.isDone(stats) }.forEach { candidate ->
                if (best == null || candidate.ratio(stats) > best!!.ratio(stats)) best = candidate
            }
            return best
        }
    }
}
