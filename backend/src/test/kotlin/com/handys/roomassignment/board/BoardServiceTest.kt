package com.handys.roomassignment.board

import com.handys.roomassignment.TestcontainersConfiguration
import com.handys.roomassignment.common.error.ApiException
import com.handys.roomassignment.common.error.ErrorCode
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
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@Import(TestcontainersConfiguration::class, FixedClockConfiguration::class, TestData::class)
@SpringBootTest
class BoardServiceTest @Autowired constructor(
    private val boardService: BoardService,
    private val testData: TestData,
) {
    private val from: LocalDate = TODAY.plusDays(2)
    private val to: LocalDate = TODAY.plusDays(9)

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
    fun `기간에 걸친 배정만 보여 주고 기간 밖으로 걸친 막대는 원래 날짜를 담는다`() {
        val checkOutOnFirstDay = testData.reservation(deluxe, from.minusDays(2), from)
        val acrossStart = testData.reservation(deluxe, from.minusDays(1), from.plusDays(2))
        val acrossEnd = testData.reservation(deluxe, to.minusDays(1), to.plusDays(2))
        val checkInOnEndDay = testData.reservation(deluxe, to, to.plusDays(1))
        testData.assign(checkOutOnFirstDay, room101)
        testData.assign(acrossStart, room102)
        testData.assign(acrossEnd, room101)
        testData.assign(checkInOnEndDay, room102)

        val assignments = boardService.board(from, to).assignments

        assertEquals(listOf(acrossStart.id, acrossEnd.id), assignments.map { it.reservationId })
        val first = assignments.first()
        assertEquals(room102.id, first.roomId)
        assertEquals(from.minusDays(1), first.checkIn)
        assertEquals(from.plusDays(2), first.checkOut)
    }

    @Test
    fun `미배정 예약은 기간에 걸치고 취소되지 않은 것만 보여 준다`() {
        val unassigned = testData.reservation(deluxe, from.plusDays(1), from.plusDays(3))
        testData.reservation(deluxe, from.plusDays(1), from.plusDays(3), ReservationStatus.CANCELLED)
        testData.reservation(deluxe, from.minusDays(2), from)
        val assigned = testData.reservation(deluxe, from, from.plusDays(2))
        testData.assign(assigned, room101)

        val board = boardService.board(from, to)

        assertEquals(listOf(unassigned.id), board.unassignedReservations.map { it.id })
        assertEquals(listOf(assigned.id), board.assignments.map { it.reservationId })
    }

    @Test
    fun `미배정 예약은 상태를 함께 돌려준다`() {
        val checkedIn = testData.reservation(deluxe, from, from.plusDays(2), ReservationStatus.CHECKED_IN)

        val unassigned = boardService.board(from, to).unassignedReservations.single()

        assertEquals(checkedIn.id, unassigned.id)
        assertEquals(ReservationStatus.CHECKED_IN, unassigned.status)
    }

    @Test
    fun `미배정 예약은 기간을 통째로 덮는 예약을 포함하고 끝날 체크인하는 예약은 뺀다`() {
        val coveringPeriod = testData.reservation(deluxe, from.minusDays(1), to.plusDays(1))
        testData.reservation(deluxe, to, to.plusDays(2))

        val unassigned = boardService.board(from, to).unassignedReservations

        assertEquals(listOf(coveringPeriod.id), unassigned.map { it.id })
    }

    @Test
    fun `기간에 걸친 판매 중지를 보여 준다`() {
        testData.roomBlock(room101, from.minusDays(3), from)
        testData.roomBlock(room101, to, to.plusDays(2))
        val overlapping = testData.roomBlock(room102, from.minusDays(1), from.plusDays(1), "공사")

        val roomBlocks = boardService.board(from, to).roomBlocks

        assertEquals(listOf(overlapping.id), roomBlocks.map { it.id })
        assertEquals(room102.id, roomBlocks.single().roomId)
        assertEquals("공사", roomBlocks.single().reason)
    }

    @Test
    fun `체크인한 예약과 요청 호실 예약의 배정은 고정으로 표시한다`() {
        val checkedIn = testData.reservation(deluxe, TODAY, from.plusDays(1), ReservationStatus.CHECKED_IN)
        val requested = testData.reservation(deluxe, from, from.plusDays(1), requestedRoom = room102)
        val normal = testData.reservation(deluxe, from.plusDays(2), from.plusDays(3))
        testData.assign(checkedIn, room101)
        testData.assign(requested, room102)
        testData.assign(normal, room101)

        val pinnedById = boardService.board(from, to).assignments.associate { it.reservationId to it.pinned }

        assertTrue(pinnedById.getValue(checkedIn.id))
        assertTrue(pinnedById.getValue(requested.id))
        assertFalse(pinnedById.getValue(normal.id))
    }

    @Test
    fun `호실은 객실 타입, 번호 순으로 보여 준다`() {
        val suite = testData.roomType("스위트")
        testData.room(suite, "1001")
        testData.room(suite, "201")

        val board = boardService.board(from, to)

        assertEquals(listOf("101", "102", "201", "1001"), board.rooms.map { it.number })
        assertEquals(listOf("디럭스", "스위트"), board.roomTypes.map { it.name })
    }

    @Test
    fun `기간을 생략하면 오늘부터 14일이고, 시작만 주면 시작부터 14일이다`() {
        val defaultBoard = boardService.board(null, null)
        assertEquals(TODAY, defaultBoard.from)
        assertEquals(TODAY.plusDays(14), defaultBoard.to)
        assertEquals(TODAY, defaultBoard.today)

        val fromOnly = boardService.board(from, null)
        assertEquals(from, fromOnly.from)
        assertEquals(from.plusDays(14), fromOnly.to)
    }

    @Test
    fun `끝이 시작보다 뒤가 아니거나 31일을 넘으면 거절한다`() {
        assertError(ErrorCode.INVALID_PERIOD) { boardService.board(from, from) }
        assertError(ErrorCode.INVALID_PERIOD) { boardService.board(from, from.minusDays(1)) }
        assertError(ErrorCode.INVALID_PERIOD) { boardService.board(from, from.plusDays(32)) }
        assertEquals(from.plusDays(31), boardService.board(from, from.plusDays(31)).to)
    }

    private fun assertError(code: ErrorCode, action: () -> Unit) {
        assertEquals(code, assertThrows<ApiException> { action() }.code)
    }
}
