package com.handys.roomassignment.reassignment

import org.junit.jupiter.api.Test
import java.time.LocalDate
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReassignmentPlannerTest {
    private val day: LocalDate = LocalDate.of(2026, 12, 20)
    private val room1 = 1L
    private val room2 = 2L
    private val room3 = 3L

    @Test
    fun `고정 배정이 없고 날짜별 예약 수가 호실 수 이하면 모두 방 이동 없이 배정한다`() {
        val random = Random(RANDOM_SEED)
        repeat(SCENARIO_COUNT) { scenario ->
            val roomIds = (1L..random.nextLong(1, 8)).toList()
            // 절반은 날마다 예약 수 = 호실 수인 경계 상황이다.
            val targets = randomTargets(random, roomIds, fillEveryNight = scenario % 2 == 0)

            val result = ReassignmentPlanner.plan(roomIds, emptyList(), targets)

            assertTrue(result.unsolvable.isEmpty(), "시나리오 $scenario: 풀 수 없는 예약이 나왔다")
            val roomIdByReservationId = targets.associate { it.reservationId to it.currentRoomId } +
                result.moves.associate { it.reservationId to it.toRoomId }
            val nights = targets.flatMap { target ->
                val roomId = roomIdByReservationId[target.reservationId]
                assertTrue(roomId != null && roomId in roomIds, "시나리오 $scenario: 같은 타입 호실에 배정되지 않았다")
                target.stayDates().map { roomId to it }
            }
            assertEquals(nights.size, nights.toSet().size, "시나리오 $scenario: 겹치는 배정이 있다")
        }
    }

    @Test
    fun `지금 호실이 비어 있으면 그대로 두어 옮길 것이 없다`() {
        val targets = listOf(
            target(1, 0, 3, currentRoomId = room2),
            target(2, 1, 2, currentRoomId = room1),
        )

        val result = ReassignmentPlanner.plan(listOf(room1, room2), emptyList(), targets)

        assertEquals(PlannerResult(emptyList(), emptyList()), result)
    }

    @Test
    fun `빈 호실이 따로 있으면 미배정 예약이 다른 예약의 지금 호실을 가져가지 않는다`() {
        // 2번이 체크아웃이 늦어 먼저 들어간다. 번호만 보면 1호지만 1호는 1번이 지금 쓰고 있다.
        val targets = listOf(
            target(1, 0, 2, currentRoomId = room1),
            target(2, 0, 3),
        )

        val result = ReassignmentPlanner.plan(listOf(room1, room2), emptyList(), targets)

        assertEquals(listOf(PlannedMove(2, null, room2)), result.moves)
    }

    @Test
    fun `단편화된 미배정 예약을 넣으려고 배정된 예약을 옮긴다`() {
        // 1호: 0~1, 2~3 / 2호: 1~2. 날마다 빈 호실은 있지만 0~3을 내내 비운 호실이 없다.
        val targets = listOf(
            target(1, 0, 1, currentRoomId = room1),
            target(2, 2, 3, currentRoomId = room1),
            target(3, 1, 2, currentRoomId = room2),
            target(4, 0, 3),
        )

        val result = ReassignmentPlanner.plan(listOf(room1, room2), emptyList(), targets)

        assertTrue(result.unsolvable.isEmpty())
        assertEquals(
            listOf(PlannedMove(4, null, room1), PlannedMove(1, room1, room2), PlannedMove(2, room1, room2)),
            result.moves,
        )
    }

    @Test
    fun `고정 배정 때문에 넣을 수 없으면 고정 배정과 겹침이다`() {
        // 1호 0~1, 2호 1~2가 고정이라 날마다 한 칸씩 비지만 0~2를 내내 비운 호실이 없다.
        val fixedNights = listOf(reservationNight(room1, 0), reservationNight(room2, 1))

        val result = ReassignmentPlanner.plan(listOf(room1, room2), fixedNights, listOf(target(1, 0, 2)))

        assertEquals(listOf(UnsolvableTarget(1, UnsolvableReason.PINNED_CONFLICT)), result.unsolvable)
    }

    @Test
    fun `날짜별 예약 수가 호실 수보다 많으면 호실 부족이다`() {
        val fixedNights = listOf(reservationNight(room1, 1))
        val targets = listOf(target(1, 0, 2, currentRoomId = room2), target(2, 1, 3))

        val result = ReassignmentPlanner.plan(listOf(room1, room2), fixedNights, targets)

        assertEquals(listOf(UnsolvableTarget(2, UnsolvableReason.NOT_ENOUGH_ROOMS)), result.unsolvable)
    }

    @Test
    fun `판매 중지된 호실은 쓸 수 있는 호실 수에서 뺀다`() {
        val fixedNights = listOf(blockNight(room1, 0), blockNight(room1, 1))
        val targets = listOf(target(1, 0, 2, currentRoomId = room2), target(2, 0, 1))

        val result = ReassignmentPlanner.plan(listOf(room1, room2), fixedNights, targets)

        assertEquals(listOf(UnsolvableTarget(2, UnsolvableReason.NOT_ENOUGH_ROOMS)), result.unsolvable)
    }

    @Test
    fun `기간 밖 날짜의 고정 기록도 본다`() {
        // 대상은 0~5에 묵는다. 1호는 4일째만 막혀 있어도 쓸 수 없다.
        val fixedNights = listOf(reservationNight(room1, 4))

        val result = ReassignmentPlanner.plan(listOf(room1, room2), fixedNights, listOf(target(1, 0, 5)))

        assertEquals(listOf(PlannedMove(1, null, room2)), result.moves)
    }

    @Test
    fun `배정 안 된 요청 호실 예약을 요청 호실에 먼저 넣는다`() {
        // 체크인 순으로만 넣으면 1번이 번호가 앞선 2호를 먼저 차지한다.
        val targets = listOf(
            target(1, 0, 2),
            target(2, 1, 2, requestedRoomId = room2),
        )

        val result = ReassignmentPlanner.plan(listOf(room2, room3), emptyList(), targets)

        assertEquals(listOf(PlannedMove(1, null, room3), PlannedMove(2, null, room2)), result.moves)
    }

    @Test
    fun `요청 호실이 막혀 있으면 다른 호실이 비어도 풀 수 없다`() {
        val fixedNights = listOf(blockNight(room1, 0))

        val result = ReassignmentPlanner.plan(
            listOf(room1, room2),
            fixedNights,
            listOf(target(1, 0, 1, requestedRoomId = room1)),
        )

        assertEquals(listOf(UnsolvableTarget(1, UnsolvableReason.PINNED_CONFLICT)), result.unsolvable)
        assertTrue(result.moves.isEmpty())
    }

    @Test
    fun `지금 배정된 예약을 넣지 못하면 지금 호실에 남기고 풀 수 없는 목록에 넣지 않는다`() {
        // 1번(0~2)이 먼저 1호를 차지하면 2번(1호, 1~3)은 갈 곳이 없다. 2호는 0일째와 2일째가 고정이다.
        val fixedNights = listOf(reservationNight(room2, 0), reservationNight(room2, 2))
        val targets = listOf(
            target(1, 0, 2),
            target(2, 1, 3, currentRoomId = room1),
        )

        val result = ReassignmentPlanner.plan(listOf(room1, room2), fixedNights, targets)

        assertTrue(result.moves.none { it.reservationId == 2L })
        assertEquals(listOf(UnsolvableTarget(1, UnsolvableReason.PINNED_CONFLICT)), result.unsolvable)
    }

    private fun randomTargets(random: Random, roomIds: List<Long>, fillEveryNight: Boolean): List<PlanTarget> {
        // 호실마다 숙박을 이어 붙여 날짜별 예약 수가 호실 수를 넘지 않게 만든다.
        var nextId = 1L
        val targets = roomIds.flatMap { roomId ->
            val stays = mutableListOf<PlanTarget>()
            var checkIn = if (fillEveryNight) 0L else random.nextLong(0, 3)
            while (checkIn < PERIOD_DAYS) {
                val checkOut = minOf(checkIn + random.nextLong(1, 6), PERIOD_DAYS)
                val keepsRoom = random.nextBoolean()
                stays += target(nextId++, checkIn, checkOut, currentRoomId = if (keepsRoom) roomId else null)
                checkIn = checkOut + if (fillEveryNight) 0 else random.nextLong(0, 3)
            }
            stays
        }
        // 지금 배정을 다른 호실로 흩어 놓아 단편화를 만든다. 겹치지 않는 자리만 고른다.
        val occupied = targets.filter { it.currentRoomId != null }
            .flatMap { t -> t.stayDates().map { t.currentRoomId!! to it } }.toMutableSet()
        return targets.map { target ->
            if (target.currentRoomId != null) return@map target
            val freeRoomId = roomIds.shuffled(random).firstOrNull { roomId ->
                target.stayDates().none { (roomId to it) in occupied }
            }
            if (freeRoomId == null || random.nextBoolean()) return@map target
            target.stayDates().forEach { occupied += freeRoomId to it }
            target.copy(currentRoomId = freeRoomId)
        }.shuffled(random)
    }

    private fun target(
        id: Long,
        checkInDay: Long,
        checkOutDay: Long,
        currentRoomId: Long? = null,
        requestedRoomId: Long? = null,
    ) = PlanTarget(id, day.plusDays(checkInDay), day.plusDays(checkOutDay), currentRoomId, requestedRoomId)

    private fun reservationNight(roomId: Long, dayOffset: Long) = FixedNight(roomId, day.plusDays(dayOffset), roomBlock = false)

    private fun blockNight(roomId: Long, dayOffset: Long) = FixedNight(roomId, day.plusDays(dayOffset), roomBlock = true)

    companion object {
        private const val RANDOM_SEED = 20261220
        private const val SCENARIO_COUNT = 500
        private const val PERIOD_DAYS = 21L
    }
}
