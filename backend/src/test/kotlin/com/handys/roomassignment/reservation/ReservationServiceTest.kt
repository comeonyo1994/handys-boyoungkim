package com.handys.roomassignment.reservation

import com.handys.roomassignment.TestcontainersConfiguration
import com.handys.roomassignment.assignment.AssignmentResponse
import com.handys.roomassignment.assignment.AssignmentService
import com.handys.roomassignment.common.error.ApiException
import com.handys.roomassignment.common.error.ErrorCode
import com.handys.roomassignment.occupancy.OccupancyRepository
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

@Import(TestcontainersConfiguration::class, FixedClockConfiguration::class, TestData::class)
@SpringBootTest
class ReservationServiceTest @Autowired constructor(
    private val reservationService: ReservationService,
    private val assignmentService: AssignmentService,
    private val reservationRepository: ReservationRepository,
    private val occupancyRepository: OccupancyRepository,
    private val testData: TestData,
) {
    private lateinit var deluxe: RoomType
    private lateinit var room101: Room

    @BeforeEach
    fun setUp() {
        deluxe = testData.roomType()
        room101 = testData.room(deluxe, "101")
    }

    @AfterEach
    fun tearDown() = testData.clear()

    @Test
    fun `새 예약은 미배정 확정 상태, 버전 0으로 만들어진다`() {
        val result = reservationService.create(request(requestedRoomId = room101.id))

        assertEquals(ReservationStatus.CONFIRMED, result.status)
        assertEquals(0, result.version)
        assertEquals(room101.id, result.requestedRoomId)
        assertEquals(0, occupancyRepository.count())
        assertEquals("이지은", reservationRepository.findByIdOrNull(result.id)?.guestName)
    }

    @Test
    fun `오늘 체크인하는 예약은 만들 수 있다`() {
        assertEquals(TODAY, reservationService.create(request(checkIn = TODAY)).checkIn)
    }

    @Test
    fun `이름이 비었거나 체크아웃이 체크인보다 뒤가 아니면 만들 수 없다`() {
        assertError(ErrorCode.INVALID_RESERVATION) { reservationService.create(request(guestName = " ")) }
        assertError(ErrorCode.INVALID_RESERVATION) {
            reservationService.create(request(checkIn = TODAY.plusDays(2), checkOut = TODAY.plusDays(2)))
        }
    }

    @Test
    fun `체크인이 오늘 이전인 예약은 만들 수 없다`() {
        assertError(ErrorCode.PAST_DATE) { reservationService.create(request(checkIn = TODAY.minusDays(1))) }
    }

    @Test
    fun `없는 객실 타입이나 호실, 다른 타입의 요청 호실로는 만들 수 없다`() {
        val suiteRoom = testData.room(testData.roomType("스위트"), "201")

        assertError(ErrorCode.ROOM_TYPE_NOT_FOUND) { reservationService.create(request(roomTypeId = 999_999)) }
        assertError(ErrorCode.ROOM_NOT_FOUND) { reservationService.create(request(requestedRoomId = 999_999)) }
        assertError(ErrorCode.ROOM_TYPE_MISMATCH) { reservationService.create(request(requestedRoomId = suiteRoom.id)) }
        assertEquals(0, reservationRepository.count())
    }

    @Test
    fun `배정된 예약을 취소하면 방 사용 기록이 지워지고 버전이 오른다`() {
        val reservation = testData.reservation(deluxe, TODAY.plusDays(1), TODAY.plusDays(3))
        testData.assign(reservation, room101)

        val result = reservationService.cancel(reservation.id)

        assertEquals(ReservationStatus.CANCELLED, result.status)
        assertEquals(1, result.version)
        assertEquals(0, occupancyRepository.count())
        assertEquals(ReservationStatus.CANCELLED, reservationRepository.findByIdOrNull(reservation.id)?.status)
    }

    @Test
    fun `미배정 예약도 취소할 수 있다`() {
        val reservation = testData.reservation(deluxe, TODAY.plusDays(1), TODAY.plusDays(3))

        assertEquals(ReservationStatus.CANCELLED, reservationService.cancel(reservation.id).status)
    }

    @Test
    fun `체크인한 예약은 취소할 수 없다`() {
        val reservation = testData.reservation(deluxe, TODAY, TODAY.plusDays(2), ReservationStatus.CHECKED_IN)
        testData.assign(reservation, room101)

        assertError(ErrorCode.RESERVATION_CHECKED_IN) { reservationService.cancel(reservation.id) }
        assertEquals(2, occupancyRepository.count())
        assertEquals(0, reservationRepository.findByIdOrNull(reservation.id)?.assignmentVersion)
    }

    @Test
    fun `이미 취소된 예약을 다시 취소하면 거절하고 버전은 그대로다`() {
        val reservation = testData.reservation(deluxe, TODAY.plusDays(1), TODAY.plusDays(3))
        reservationService.cancel(reservation.id)

        assertError(ErrorCode.RESERVATION_ALREADY_CANCELLED) { reservationService.cancel(reservation.id) }
        assertEquals(1, reservationRepository.findByIdOrNull(reservation.id)?.assignmentVersion)
    }

    @Test
    fun `체크인 날짜가 지난 예약은 취소할 수 없고 방 사용 기록과 버전은 그대로다`() {
        val reservation = testData.reservation(deluxe, TODAY.minusDays(1), TODAY.plusDays(1))
        testData.assign(reservation, room101)

        assertError(ErrorCode.PAST_DATE) { reservationService.cancel(reservation.id) }
        assertEquals(2, occupancyRepository.count())
        val saved = reservationRepository.findByIdOrNull(reservation.id)!!
        assertEquals(ReservationStatus.CONFIRMED, saved.status)
        assertEquals(0, saved.assignmentVersion)
    }

    @Test
    fun `없는 예약은 취소할 수 없다`() {
        assertError(ErrorCode.RESERVATION_NOT_FOUND) { reservationService.cancel(999_999) }
    }

    @Test
    fun `취소 전에 읽은 버전으로 배정을 해제하려 하면 버전 충돌로 지금 상태를 알려 준다`() {
        val reservation = testData.reservation(deluxe, TODAY.plusDays(1), TODAY.plusDays(3))
        testData.assign(reservation, room101)
        reservationService.cancel(reservation.id)

        val e = assertThrows<ApiException> { assignmentService.unassign(reservation.id, version = 0) }

        assertEquals(ErrorCode.VERSION_CONFLICT, e.code)
        assertEquals(AssignmentResponse(reservation.id, null, 1), e.current)
    }

    @Test
    fun `취소된 예약에 배정하려 하면 버전과 관계없이 배정할 수 없다고 알려 준다`() {
        val reservation = testData.reservation(deluxe, TODAY.plusDays(1), TODAY.plusDays(3))
        reservationService.cancel(reservation.id)

        assertError(ErrorCode.RESERVATION_NOT_ASSIGNABLE) { assignmentService.assign(reservation.id, room101.id, 0) }
        assertError(ErrorCode.RESERVATION_NOT_ASSIGNABLE) { assignmentService.assign(reservation.id, room101.id, 1) }
    }

    private fun request(
        guestName: String = "이지은",
        roomTypeId: Long = deluxe.id,
        checkIn: LocalDate = TODAY.plusDays(1),
        checkOut: LocalDate = TODAY.plusDays(3),
        requestedRoomId: Long? = null,
    ) = CreateReservationRequest(guestName, roomTypeId, checkIn, checkOut, requestedRoomId)

    private fun assertError(code: ErrorCode, action: () -> Unit) {
        assertEquals(code, assertThrows<ApiException> { action() }.code)
    }
}
