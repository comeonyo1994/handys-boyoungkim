package com.handys.roomassignment.roomblock

import com.handys.roomassignment.TestcontainersConfiguration
import com.handys.roomassignment.common.error.ApiException
import com.handys.roomassignment.common.error.ErrorCode
import com.handys.roomassignment.occupancy.OccupancyRepository
import com.handys.roomassignment.occupancy.OccupancyType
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
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@Import(TestcontainersConfiguration::class, FixedClockConfiguration::class, TestData::class)
@SpringBootTest
class RoomBlockServiceTest @Autowired constructor(
    private val roomBlockService: RoomBlockService,
    private val roomBlockRepository: RoomBlockRepository,
    private val reservationRepository: ReservationRepository,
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
    fun `판매 중지를 등록하면 기간마다 방 사용 기록이 생긴다`() {
        val result = roomBlockService.create(request(room101, TODAY.plusDays(1), TODAY.plusDays(3)))

        assertEquals(RoomBlockResponse(result.roomBlock.id, room101.id, TODAY.plusDays(1), TODAY.plusDays(3), "고장"), result.roomBlock)
        assertEquals(emptyList(), result.releasedReservations)
        assertEquals(listOf(TODAY.plusDays(1), TODAY.plusDays(2)), blockNights(room101))
    }

    @Test
    fun `겹치는 배정은 숙박 전체가 풀리고 버전이 오른다`() {
        val overlapping = testData.reservation(deluxe, TODAY.plusDays(2), TODAY.plusDays(6))
        testData.assign(overlapping, room101)
        val untouched = testData.reservation(deluxe, TODAY.plusDays(2), TODAY.plusDays(6))
        testData.assign(untouched, room102)

        val result = roomBlockService.create(request(room101, TODAY.plusDays(1), TODAY.plusDays(3)))

        assertEquals(listOf(overlapping.id), result.releasedReservations.map { it.reservationId })
        assertEquals(1, result.releasedReservations.single().version)
        assertEquals(1, reservationRepository.findById(overlapping.id).get().assignmentVersion)
        assertTrue(occupancyRepository.findByReservationId(overlapping.id).isEmpty())
        assertEquals(4, occupancyRepository.findByReservationId(untouched.id).size)
    }

    @Test
    fun `요청 호실 예약도 풀린다`() {
        val reservation = testData.reservation(deluxe, TODAY.plusDays(1), TODAY.plusDays(2), requestedRoom = room101)
        testData.assign(reservation, room101)

        val result = roomBlockService.create(request(room101, TODAY, TODAY.plusDays(2)))

        assertEquals(listOf(reservation.id), result.releasedReservations.map { it.reservationId })
    }

    @Test
    fun `체크인한 손님이 있는 기간은 등록할 수 없다`() {
        val reservation = testData.reservation(deluxe, TODAY, TODAY.plusDays(2), ReservationStatus.CHECKED_IN)
        testData.assign(reservation, room101)

        assertError(ErrorCode.ASSIGNMENT_PINNED) { roomBlockService.create(request(room101, TODAY.plusDays(1), TODAY.plusDays(3))) }
        assertEquals(2, occupancyRepository.findByReservationId(reservation.id).size)
        assertEquals(0, roomBlockRepository.count())
    }

    @Test
    fun `체크인 날짜가 지난 예약이 있는 기간은 등록할 수 없다`() {
        val reservation = testData.reservation(deluxe, TODAY.minusDays(1), TODAY.plusDays(2))
        testData.assign(reservation, room101)

        assertError(ErrorCode.PAST_DATE) { roomBlockService.create(request(room101, TODAY, TODAY.plusDays(1))) }
    }

    @Test
    fun `같은 호실에 기간이 겹치는 판매 중지는 등록할 수 없다`() {
        testData.roomBlock(room101, TODAY.plusDays(2), TODAY.plusDays(4))

        assertError(ErrorCode.ROOM_BLOCK_OVERLAP) { roomBlockService.create(request(room101, TODAY.plusDays(3), TODAY.plusDays(5))) }
        roomBlockService.create(request(room101, TODAY.plusDays(4), TODAY.plusDays(5)))
    }

    @Test
    fun `잘못된 요청은 거절한다`() {
        assertError(ErrorCode.INVALID_ROOM_BLOCK) { roomBlockService.create(request(room101, TODAY.plusDays(2), TODAY.plusDays(2))) }
        assertError(ErrorCode.INVALID_ROOM_BLOCK) { roomBlockService.create(request(room101, TODAY, TODAY.plusDays(1), reason = " ")) }
        assertError(ErrorCode.PAST_DATE) { roomBlockService.create(request(room101, TODAY.minusDays(1), TODAY.plusDays(1))) }
        assertError(ErrorCode.ROOM_NOT_FOUND) {
            roomBlockService.create(CreateRoomBlockRequest(999, TODAY, TODAY.plusDays(1), "고장"))
        }
    }

    @Test
    fun `시작 전인 판매 중지는 통째로 해제된다`() {
        val roomBlock = testData.roomBlock(room101, TODAY.plusDays(1), TODAY.plusDays(3))

        roomBlockService.release(roomBlock.id)

        assertFalse(roomBlockRepository.existsById(roomBlock.id))
        assertEquals(0, occupancyRepository.count())
    }

    @Test
    fun `이미 시작한 판매 중지는 오늘부터 풀린다`() {
        val roomBlock = testData.roomBlock(room101, TODAY.minusDays(2), TODAY.plusDays(2))

        roomBlockService.release(roomBlock.id)

        assertEquals(TODAY, roomBlockRepository.findById(roomBlock.id).get().endDate)
        assertEquals(listOf(TODAY.minusDays(2), TODAY.minusDays(1)), blockNights(room101))
    }

    @Test
    fun `이미 끝난 판매 중지는 해제할 수 없다`() {
        val roomBlock = testData.roomBlock(room101, TODAY.minusDays(3), TODAY)

        assertError(ErrorCode.PAST_DATE) { roomBlockService.release(roomBlock.id) }
        assertError(ErrorCode.ROOM_BLOCK_NOT_FOUND) { roomBlockService.release(999) }
    }

    @Test
    fun `해제해도 풀렸던 예약은 원래 호실로 돌아가지 않는다`() {
        val reservation = testData.reservation(deluxe, TODAY.plusDays(1), TODAY.plusDays(2))
        testData.assign(reservation, room101)
        val result = roomBlockService.create(request(room101, TODAY, TODAY.plusDays(3)))

        roomBlockService.release(result.roomBlock.id)

        assertTrue(occupancyRepository.findByReservationId(reservation.id).isEmpty())
    }

    private fun request(room: Room, startDate: LocalDate, endDate: LocalDate, reason: String = "고장") =
        CreateRoomBlockRequest(room.id, startDate, endDate, reason)

    private fun blockNights(room: Room): List<LocalDate> =
        occupancyRepository.findAll().filter { it.roomId == room.id && it.type == OccupancyType.BLOCK }.map { it.stayDate }.sorted()

    private fun assertError(code: ErrorCode, action: () -> Unit) {
        assertEquals(code, assertThrows<ApiException> { action() }.code)
    }
}
