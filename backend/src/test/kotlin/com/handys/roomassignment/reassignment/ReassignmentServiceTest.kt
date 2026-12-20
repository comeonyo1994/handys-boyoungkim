package com.handys.roomassignment.reassignment

import com.handys.roomassignment.TestcontainersConfiguration
import com.handys.roomassignment.assignment.AssignmentResponse
import com.handys.roomassignment.assignment.AssignmentService
import com.handys.roomassignment.board.BoardService
import com.handys.roomassignment.board.BoardUnsolvableReservation
import com.handys.roomassignment.common.error.ApiException
import com.handys.roomassignment.common.error.ErrorCode
import com.handys.roomassignment.occupancy.OccupancyRepository
import com.handys.roomassignment.reservation.Reservation
import com.handys.roomassignment.reservation.ReservationRepository
import com.handys.roomassignment.reservation.ReservationStatus
import com.handys.roomassignment.room.Room
import com.handys.roomassignment.roomtype.RoomType
import com.handys.roomassignment.support.FixedClockConfiguration
import com.handys.roomassignment.support.FixedClockConfiguration.Companion.TODAY
import com.handys.roomassignment.support.TestData
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.data.repository.findByIdOrNull
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@Import(TestcontainersConfiguration::class, FixedClockConfiguration::class, TestData::class)
@SpringBootTest
class ReassignmentServiceTest @Autowired constructor(
    private val reassignmentService: ReassignmentService,
    private val assignmentService: AssignmentService,
    private val boardService: BoardService,
    private val reservationRepository: ReservationRepository,
    private val occupancyRepository: OccupancyRepository,
    private val testData: TestData,
) {
    private val from: LocalDate = TODAY
    private val to: LocalDate = TODAY.plusDays(14)
    private val start: LocalDate = TODAY.plusDays(3)

    private lateinit var deluxe: RoomType
    private lateinit var room101: Room
    private lateinit var room102: Room

    @BeforeEach
    fun setUp() {
        deluxe = testData.roomType()
        room101 = testData.room(deluxe, "101")
        room102 = testData.room(deluxe, "102")
    }

    @AfterEach
    fun tearDown() = testData.clear()

    @Test
    fun `대상에서 지난 체크인, 배정된 고정 예약, 취소, 다른 타입을 뺀다`() {
        val suite = testData.roomType("스위트")
        val pastCheckIn = testData.reservation(deluxe, TODAY.minusDays(1), TODAY.plusDays(1))
        testData.assign(pastCheckIn, room101)
        val requestedAssigned = testData.reservation(deluxe, start, start.plusDays(1), requestedRoom = room102)
        testData.assign(requestedAssigned, room102)
        testData.reservation(deluxe, start, start.plusDays(1), ReservationStatus.CANCELLED)
        testData.reservation(suite, start, start.plusDays(1))
        val requestedUnassigned = testData.reservation(deluxe, start.plusDays(2), start.plusDays(3), requestedRoom = room102)
        val normal = testData.reservation(deluxe, TODAY, TODAY.plusDays(2))

        val plan = reassignmentService.plan(deluxe.id, from, to)

        assertEquals(
            listOf(normal.id, requestedUnassigned.id).sorted(),
            plan.reservationVersions.map { it.reservationId },
        )
        assertTrue(plan.unsolvableReservations.isEmpty())
    }

    @Test
    fun `기간 밖 날짜까지 비어 있는지 확인한다`() {
        // 101호는 기간 밖 날짜가 고정 배정이라 기간 끝에 걸친 예약을 넣을 수 없다.
        val pinned = testData.reservation(deluxe, to.plusDays(1), to.plusDays(2), requestedRoom = room101)
        testData.assign(pinned, room101)
        val acrossEnd = testData.reservation(deluxe, to.minusDays(1), to.plusDays(3))

        val plan = reassignmentService.plan(deluxe.id, from, to)

        assertEquals(listOf(acrossEnd.id to room102.id), plan.moves.map { it.reservationId to it.toRoomId })
    }

    @Test
    fun `단편화된 미배정 예약을 넣는 안을 적용하면 옮긴 예약만 버전이 오른다`() {
        val scenario = fragmentation()
        val untouched = testData.reservation(deluxe, start.plusDays(5), start.plusDays(6))
        testData.assign(untouched, room102)

        val plan = reassignmentService.plan(deluxe.id, from, to)
        assertEquals(
            listOf(scenario.unassigned.id to room101.id, scenario.first.id to room102.id, scenario.third.id to room102.id),
            plan.moves.map { it.reservationId to it.toRoomId },
        )
        assertTrue(untouched.id in plan.reservationVersions.map { it.reservationId })

        val result = reassignmentService.apply(deluxe.id, plan.toRequest())

        assertEquals(plan.moves.map { AssignmentResponse(it.reservationId, it.toRoomId, 1) }, result)
        assertEquals(room101.id, roomOf(scenario.unassigned))
        assertEquals(room102.id, roomOf(scenario.first))
        assertEquals(room102.id, roomOf(scenario.second))
        assertEquals(room102.id, roomOf(scenario.third))
        assertEquals(0, versionOf(scenario.second))
        assertEquals(0, versionOf(untouched))
        assertEquals(1, versionOf(scenario.unassigned))
    }

    @Test
    fun `두 예약의 자리를 서로 바꾼다`() {
        val a = testData.reservation(deluxe, start, start.plusDays(2))
        val b = testData.reservation(deluxe, start, start.plusDays(2))
        testData.assign(a, room101)
        testData.assign(b, room102)

        reassignmentService.apply(
            deluxe.id,
            ApplyReassignmentRequest(
                moves = listOf(MoveRequest(a.id, room102.id), MoveRequest(b.id, room101.id)),
                reservationVersions = listOf(ReservationVersion(a.id, 0), ReservationVersion(b.id, 0)),
            ),
        )

        assertEquals(room102.id, roomOf(a))
        assertEquals(room101.id, roomOf(b))
        assertEquals(4, occupancyRepository.count())
    }

    @Test
    fun `대상 중 하나라도 버전이 다르면 아무것도 바꾸지 않는다`() {
        val scenario = fragmentation()
        val plan = reassignmentService.plan(deluxe.id, from, to)
        // 안에서 옮기지 않는 예약이 그사이 바뀌었다.
        assignmentService.unassign(scenario.second.id, version = 0)
        assignmentService.assign(scenario.second.id, room102.id, version = 1)
        val occupanciesBefore = occupancySnapshot()

        assertError(ErrorCode.PLAN_OUTDATED) { reassignmentService.apply(deluxe.id, plan.toRequest()) }

        assertEquals(occupanciesBefore, occupancySnapshot())
        assertEquals(0, versionOf(scenario.unassigned))
        assertEquals(0, versionOf(scenario.first))
    }

    @Test
    fun `적용 전에 다른 예약이 옮길 자리를 차지하면 PLAN_OUTDATED이고 전부 롤백한다`() {
        val scenario = fragmentation()
        val plan = reassignmentService.plan(deluxe.id, from, to)
        assertTrue(MoveSummary(scenario.third.id, room102.id) in plan.moves.map { MoveSummary(it.reservationId, it.toRoomId) })
        // 안을 계산한 뒤 생긴 예약이 102호의 마지막 날을 차지한다. 대상이 아니라 버전 비교로는 모른다.
        val newcomer = testData.reservation(deluxe, start.plusDays(2), start.plusDays(3))
        assignmentService.assign(newcomer.id, room102.id, version = 0)
        val occupanciesBefore = occupancySnapshot()

        assertError(ErrorCode.PLAN_OUTDATED) { reassignmentService.apply(deluxe.id, plan.toRequest()) }

        assertEquals(occupanciesBefore, occupancySnapshot())
        assertEquals(0, versionOf(scenario.unassigned))
        assertEquals(0, versionOf(scenario.first))
    }

    @Test
    fun `옮길 예약이 규칙에 맞지 않으면 거절한다`() {
        val suite = testData.roomType("스위트")
        val suiteRoom = testData.room(suite, "201")
        val reservation = testData.reservation(deluxe, start, start.plusDays(1))

        assertError(ErrorCode.ROOM_TYPE_MISMATCH) {
            reassignmentService.apply(
                deluxe.id,
                ApplyReassignmentRequest(
                    listOf(MoveRequest(reservation.id, suiteRoom.id)),
                    listOf(ReservationVersion(reservation.id, 0)),
                ),
            )
        }
        assertEquals(0, occupancyRepository.count())
    }

    @Test
    fun `배정표는 미배정 예약 중 풀 수 없는 예약과 이유를 돌려준다`() {
        // 101호 0일째, 102호 1일째가 요청 호실 배정이라 2박 손님을 넣을 수 없다.
        val first = testData.reservation(deluxe, start, start.plusDays(1), requestedRoom = room101)
        val second = testData.reservation(deluxe, start.plusDays(1), start.plusDays(2), requestedRoom = room102)
        testData.assign(first, room101)
        testData.assign(second, room102)
        val pinnedConflict = testData.reservation(deluxe, start, start.plusDays(2))
        // 같은 날 102호 하나뿐인데 두 명이 묵는다.
        val crowdedDay = start.plusDays(5)
        testData.roomBlock(room101, crowdedDay, crowdedDay.plusDays(1))
        val crowdedA = testData.reservation(deluxe, crowdedDay, crowdedDay.plusDays(1))
        val crowdedB = testData.reservation(deluxe, crowdedDay, crowdedDay.plusDays(1))

        val unsolvable = boardService.board(from, to).unsolvableReservations

        assertEquals(
            listOf(
                BoardUnsolvableReservation(pinnedConflict.id, UnsolvableReason.PINNED_CONFLICT),
                BoardUnsolvableReservation(crowdedB.id, UnsolvableReason.NOT_ENOUGH_ROOMS),
            ),
            unsolvable,
        )
        val crowdedMove = reassignmentService.plan(deluxe.id, from, to).moves.single { it.reservationId == crowdedA.id }
        assertEquals(room102.id, crowdedMove.toRoomId)
    }

    /** 101호: 0~1, 2~3 / 102호: 1~2. 미배정 0~3을 넣을 호실이 없다. */
    private fun fragmentation(): Fragmentation {
        val first = testData.reservation(deluxe, start, start.plusDays(1))
        val third = testData.reservation(deluxe, start.plusDays(2), start.plusDays(3))
        val second = testData.reservation(deluxe, start.plusDays(1), start.plusDays(2))
        testData.assign(first, room101)
        testData.assign(third, room101)
        testData.assign(second, room102)
        val unassigned = testData.reservation(deluxe, start, start.plusDays(3))
        return Fragmentation(first, second, third, unassigned)
    }

    private data class MoveSummary(val reservationId: Long, val toRoomId: Long)

    private data class Fragmentation(
        val first: Reservation,
        val second: Reservation,
        val third: Reservation,
        val unassigned: Reservation,
    )

    private fun ReassignmentPlanResponse.toRequest() = ApplyReassignmentRequest(
        moves = moves.map { MoveRequest(it.reservationId, it.toRoomId) },
        reservationVersions = reservationVersions,
    )

    private fun roomOf(reservation: Reservation): Long? =
        occupancyRepository.findByReservationId(reservation.id).map { it.roomId }.distinct().single()

    private fun versionOf(reservation: Reservation): Long =
        reservationRepository.findByIdOrNull(reservation.id)!!.assignmentVersion

    private fun occupancySnapshot() =
        occupancyRepository.findAll().map { Triple(it.roomId, it.stayDate, it.reservationId) }.toSet()

    private fun assertError(code: ErrorCode, action: () -> Unit) {
        assertEquals(code, assertThrows<ApiException> { action() }.code)
    }
}
