package com.handys.roomassignment.assignment

import com.handys.roomassignment.TestcontainersConfiguration
import com.handys.roomassignment.common.error.ApiException
import com.handys.roomassignment.common.error.ErrorCode
import com.handys.roomassignment.occupancy.OccupancyRepository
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
import kotlin.test.assertEquals
import kotlin.test.assertNull

@Import(TestcontainersConfiguration::class, FixedClockConfiguration::class, TestData::class)
@SpringBootTest
class AssignmentServiceTest @Autowired constructor(
    private val assignmentService: AssignmentService,
    private val occupancyRepository: OccupancyRepository,
    private val testData: TestData,
) {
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
    fun `미배정 예약을 배정하면 숙박일마다 방 사용 기록이 생기고 버전이 오른다`() {
        val reservation = testData.reservation(deluxe, TODAY.plusDays(1), TODAY.plusDays(3))

        val result = assignmentService.assign(reservation.id, room101.id, version = 0)

        assertEquals(AssignmentResponse(reservation.id, room101.id, 1), result)
        assertEquals(
            listOf(TODAY.plusDays(1), TODAY.plusDays(2)),
            occupancyRepository.findAll().filter { it.roomId == room101.id }.map { it.stayDate }.sorted(),
        )
    }

    @Test
    fun `배정된 예약을 다른 호실로 옮긴다`() {
        val reservation = testData.reservation(deluxe, TODAY, TODAY.plusDays(2))
        testData.assign(reservation, room101)

        assignmentService.assign(reservation.id, room102.id, version = 0)

        assertEquals(setOf(room102.id), occupancyRepository.findAll().map { it.roomId }.toSet())
    }

    @Test
    fun `배정을 해제하면 방 사용 기록이 지워진다`() {
        val reservation = testData.reservation(deluxe, TODAY, TODAY.plusDays(2))
        testData.assign(reservation, room101)

        val result = assignmentService.unassign(reservation.id, version = 0)

        assertNull(result.roomId)
        assertEquals(0, occupancyRepository.count())
    }

    @Test
    fun `다른 예약이 쓰는 날짜에는 배정할 수 없다`() {
        val other = testData.reservation(deluxe, TODAY.plusDays(1), TODAY.plusDays(2))
        testData.assign(other, room101)
        val reservation = testData.reservation(deluxe, TODAY, TODAY.plusDays(3))

        assertError(ErrorCode.ROOM_OCCUPIED) { assignmentService.assign(reservation.id, room101.id, 0) }
    }

    @Test
    fun `읽은 버전이 다르면 저장하지 않고 지금 상태를 알려 준다`() {
        val reservation = testData.reservation(deluxe, TODAY, TODAY.plusDays(2))
        assignmentService.assign(reservation.id, room101.id, version = 0)

        val e = assertThrows<ApiException> { assignmentService.assign(reservation.id, room102.id, version = 0) }

        assertEquals(ErrorCode.VERSION_CONFLICT, e.code)
        assertEquals(AssignmentResponse(reservation.id, room101.id, 1), e.current)
    }

    @Test
    fun `체크인한 예약의 배정은 옮기거나 해제할 수 없다`() {
        val reservation = testData.reservation(deluxe, TODAY, TODAY.plusDays(2), ReservationStatus.CHECKED_IN)
        testData.assign(reservation, room101)

        assertError(ErrorCode.ASSIGNMENT_PINNED) { assignmentService.assign(reservation.id, room102.id, 0) }
        assertError(ErrorCode.ASSIGNMENT_PINNED) { assignmentService.unassign(reservation.id, 0) }
    }

    @Test
    fun `요청 호실 예약은 그 호실에만 처음 배정할 수 있고, 배정된 뒤에는 고정된다`() {
        val reservation = testData.reservation(deluxe, TODAY, TODAY.plusDays(2), requestedRoom = room102)

        assertError(ErrorCode.REQUESTED_ROOM_MISMATCH) { assignmentService.assign(reservation.id, room101.id, 0) }
        assignmentService.assign(reservation.id, room102.id, 0)
        assertError(ErrorCode.ASSIGNMENT_PINNED) { assignmentService.unassign(reservation.id, 1) }
    }

    @Test
    fun `다른 객실 타입의 호실에는 배정할 수 없다`() {
        val suite = testData.roomType("스위트")
        val reservation = testData.reservation(suite, TODAY, TODAY.plusDays(2))

        assertError(ErrorCode.ROOM_TYPE_MISMATCH) { assignmentService.assign(reservation.id, room101.id, 0) }
    }

    @Test
    fun `취소된 예약은 배정할 수 없다`() {
        val reservation = testData.reservation(deluxe, TODAY, TODAY.plusDays(2), ReservationStatus.CANCELLED)

        assertError(ErrorCode.RESERVATION_NOT_ASSIGNABLE) { assignmentService.assign(reservation.id, room101.id, 0) }
    }

    @Test
    fun `체크인 날짜가 지난 예약은 배정을 바꿀 수 없다`() {
        val reservation = testData.reservation(deluxe, TODAY.minusDays(1), TODAY.plusDays(1))
        testData.assign(reservation, room101)

        assertError(ErrorCode.PAST_DATE) { assignmentService.assign(reservation.id, room102.id, 0) }
        assertError(ErrorCode.PAST_DATE) { assignmentService.unassign(reservation.id, 0) }
    }

    @Test
    fun `규칙 위반으로 거절되면 버전이 오르지 않는다`() {
        val reservation = testData.reservation(deluxe, TODAY, TODAY.plusDays(2), requestedRoom = room102)

        assertError(ErrorCode.REQUESTED_ROOM_MISMATCH) { assignmentService.assign(reservation.id, room101.id, 0) }

        assertEquals(1, assignmentService.assign(reservation.id, room102.id, 0).version)
    }

    private fun assertError(code: ErrorCode, action: () -> Unit) {
        assertEquals(code, assertThrows<ApiException> { action() }.code)
    }
}
