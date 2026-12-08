package com.minseo.piyakbank.core

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class QuestsTest {
    private val zone: ZoneId = ZoneOffset.UTC
    private val hour = 3_600_000L
    private fun utc(text: String) = Instant.parse(text).toEpochMilli()
    private fun record(id: String, start: String, millis: Long) = WorkRecord(id, listOf(Segment(utc(start), utc(start) + millis, 10_000)))
    // 2026-12-07은 월요일.
    private fun insights(millis: List<Long>, settings: PaySettings = PaySettings(), now: String = "2026-12-09T20:00:00Z"): PayInsights {
        val days = listOf("2026-12-07T09:00:00Z", "2026-12-08T09:00:00Z", "2026-12-09T09:00:00Z")
        return PayInsights.of(AppState(records = millis.mapIndexed { index, value -> record("r$index", days[index], value) }), settings, utc(now), zone)
    }

    @Test fun theWeekQuestCountsTowardsFifteenHours() {
        val card = Quests.week(insights(listOf(6 * hour, 3 * hour)))
        assertEquals(Quests.Kind.WEEK, card.kind)
        assertEquals("주휴 퀘스트", card.title)
        assertEquals("60%", card.value)
        assertEquals("15시간까지 6시간", card.detail)
        assertEquals(0.6f, card.ratio, 0.0001f)
        assertEquals("주휴 퀘스트, 60%, 15시간까지 6시간", card.description)
        assertEquals("근무 기록 탭 열기", card.action)

        // 1초가 모자라면 100%가 아니다.
        val almost = Quests.week(insights(listOf(8 * hour, 7 * hour - 1_000)))
        assertEquals("99%", almost.value)
        assertEquals("15시간까지 1분 미만", almost.detail)

        // 조건을 채우면 예상 주휴수당(세전 참고치)을 보여 준다: 16/40 × 8시간 × 10,000원.
        val done = Quests.week(insights(listOf(8 * hour, 8 * hour)))
        assertEquals("100%", done.value)
        assertEquals("예상 주휴수당 32,000원", done.detail)
        assertEquals(1f, done.ratio, 0f)

        val nothing = Quests.week(insights(emptyList()))
        assertEquals("0%", nothing.value)
        assertEquals("15시간까지 15시간", nothing.detail)
        assertEquals(0f, nothing.ratio, 0f)
    }

    @Test fun withoutTheAllowanceTheWeekIsMeasuredAgainstFortyHours() {
        val card = Quests.week(insights(listOf(6 * hour, 3 * hour), PaySettings(allowanceEnabled = false)))
        assertEquals("이번 주 근무", card.title)
        assertEquals("9시간", card.value)
        assertEquals("주 40시간 기준", card.detail)
        assertEquals(9f / 40f, card.ratio, 0.0001f)
        // 40시간을 넘어도 막대는 가득에서 멈춘다.
        val long = Quests.week(insights(listOf(20 * hour, 20 * hour, 8 * hour), PaySettings(allowanceEnabled = false)))
        assertEquals("48시간", long.value)
        assertEquals(1f, long.ratio, 0f)
    }

    @Test fun theBadgeQuestShowsTheNextBadge() {
        val first = Quests.badge(WorkStats(catalogItems = 97))
        assertEquals(Quests.Kind.BADGE, first.kind)
        assertEquals("다음 배지", first.title)
        assertEquals("0/1회", first.value)
        assertEquals("첫 출근", first.detail)
        assertEquals(0f, first.ratio, 0f)
        assertEquals("도감과 배지 열기", first.action)

        // 이틀 연속 16시간: 가장 가까운 배지는 사흘 연속 근무(2/3).
        val streak = Quests.badge(WorkStats(paidMillis = 16 * hour, completedShifts = 2, longestStreak = 2, bestWeekMillis = 16 * hour, catalogItems = 97))
        assertEquals("2/3일", streak.value)
        assertEquals("사흘 연속 근무", streak.detail)
        assertEquals(2f / 3f, streak.ratio, 0.0001f)

        // 레벨 배지는 단위가 없고, 진행률은 Lv.1에서 출발한다.
        val nearly = WorkStats(paidMillis = 400 * hour, completedShifts = 9, longestStreak = 9, bestWeekMillis = 40 * hour,
            earnedPoints = 3 * RewardPolicy.pointsPerLevel, ownedItems = 10, catalogItems = 10)
        val level = Quests.badge(nearly)
        assertEquals("4/5", level.value)
        assertEquals("삐약이 Lv.5", level.detail)
        assertEquals(0.75f, level.ratio, 0.0001f)

        val all = Quests.badge(nearly.copy(earnedPoints = 20 * RewardPolicy.pointsPerLevel))
        assertEquals("배지", all.title)
        assertEquals("완료", all.value)
        assertEquals("모든 배지를 모았어요", all.detail)
        assertEquals(1f, all.ratio, 0f)
    }

    @Test fun theTallViewSaysTheSameInChips() {
        val fresh = WorkStats(catalogItems = 97)
        val chips = Quests.chips(insights(listOf(6 * hour, 3 * hour)), fresh)
        // 월급날을 정하지 않았으면 월급날 칩이 없다.
        assertEquals(listOf(Quests.Chip(Quests.Kind.WEEK, "주휴까지 6시간"), Quests.Chip(Quests.Kind.BADGE, "배지 0/1회")), chips)
        assertEquals("주휴 조건 채웠어요", Quests.chips(insights(listOf(8 * hour, 8 * hour)), fresh).first().text)
        assertEquals("이번 주 9시간", Quests.chips(insights(listOf(6 * hour, 3 * hour), PaySettings(allowanceEnabled = false)), fresh).first().text)

        val everything = WorkStats(paidMillis = 400 * hour, completedShifts = 9, longestStreak = 9, bestWeekMillis = 40 * hour,
            earnedPoints = 20 * RewardPolicy.pointsPerLevel, ownedItems = 10, catalogItems = 10)
        val withPayday = Quests.chips(insights(emptyList(), PaySettings(payday = 11)), everything)
        assertEquals(listOf("주휴까지 15시간", "배지 모두 모음", "월급날 D-2"), withPayday.map { it.text })
        assertEquals(listOf(Quests.Kind.WEEK, Quests.Kind.BADGE, Quests.Kind.PAYDAY), withPayday.map { it.kind })
        assertEquals(listOf("근무 기록 탭 열기", "도감과 배지 열기", "근무 기록 탭 열기"), withPayday.map { it.action })
    }

    @Test fun thePaydayStickerCountsTheDays() {
        val unset = insights(emptyList())
        assertNull(Quests.paydayCount(unset))
        assertNull(Quests.paydayLabel(unset))
        val soon = insights(emptyList(), PaySettings(payday = 11))
        assertEquals("D-2", Quests.paydayCount(soon))
        assertEquals("월급날 D-2", Quests.paydayLabel(soon))
        val today = insights(emptyList(), PaySettings(payday = 9))
        assertEquals("오늘", Quests.paydayCount(today))
        assertEquals("월급날 오늘이 월급날", Quests.paydayLabel(today))
        assertEquals("월급날 오늘이 월급날", Quests.chips(today, WorkStats(catalogItems = 97)).last().text)
    }
}
