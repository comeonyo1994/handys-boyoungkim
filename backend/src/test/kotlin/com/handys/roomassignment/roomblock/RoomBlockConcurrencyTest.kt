package com.handys.roomassignment.roomblock

import com.handys.roomassignment.TestcontainersConfiguration
import com.handys.roomassignment.assignment.AssignmentService
import com.handys.roomassignment.common.error.ApiException
import com.handys.roomassignment.common.error.ErrorCode
import com.handys.roomassignment.occupancy.Occupancy
import com.handys.roomassignment.occupancy.OccupancyRepository
import com.handys.roomassignment.occupancy.OccupancyType
import com.handys.roomassignment.reservation.ReservationRepository
import com.handys.roomassignment.support.FixedClockConfiguration
import com.handys.roomassignment.support.FixedClockConfiguration.Companion.TODAY
import com.handys.roomassignment.support.TestData
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/** 판매 중지 등록과 배정이 같은 자리를 두고 동시에 들어와도 판매 중지 기간에 손님 배정이 남지 않는지 본다. */
@Import(TestcontainersConfiguration::class, FixedClockConfiguration::class, TestData::class)
@SpringBootTest
class RoomBlockConcurrencyTest @Autowired constructor(
    private val roomBlockService: RoomBlockService,
    private val roomBlockRepository: RoomBlockRepository,
    private val assignmentService: AssignmentService,
    private val reservationRepository: ReservationRepository,
    private val occupancyRepository: OccupancyRepository,
    private val transactionTemplate: TransactionTemplate,
    private val jdbcTemplate: JdbcTemplate,
    private val testData: TestData,
) {
    @AfterEach
    fun tearDown() = testData.clear()

    @Test
    fun `판매 중지 등록과 같은 자리 배정이 동시에 들어와도 판매 중지 기간에 손님 배정이 남지 않는다`() {
        repeat(REPEAT_COUNT) {
            val deluxe = testData.roomType()
            val room = testData.room(deluxe, "101")
            val reservations = (1..ASSIGN_COUNT).map { testData.reservation(deluxe, TODAY.plusDays(1), TODAY.plusDays(3)) }
            val request = CreateRoomBlockRequest(room.id, TODAY, TODAY.plusDays(5), "고장")

            val results = runConcurrently(
                listOf<() -> Any>({ roomBlockService.create(request) }) +
                    reservations.map { reservation -> { assignmentService.assign(reservation.id, room.id, 0) } },
            )

            val rows = occupancyRepository.findAll()
            assertEquals(rows.size, rows.map { it.roomId to it.stayDate }.toSet().size)
            if (results.first() == null) {
                assertTrue(rows.none { it.type == OccupancyType.RESERVATION }, "판매 중지 기간에 배정이 남았다: $results")
            } else {
                assertEquals(ErrorCode.ROOM_CHANGED, results.first())
                assertEquals(0, roomBlockRepository.count())
            }
            testData.clear()
        }
    }

    @Test
    fun `판매 중지 등록은 다른 호실 배정을 막지 않는다`() {
        val deluxe = testData.roomType()
        val blockedRoom = testData.room(deluxe, "101")
        val otherRooms = (2..ASSIGN_COUNT + 1).map { testData.room(deluxe, "1%02d".format(it)) }
        val reservations = otherRooms.map { testData.reservation(deluxe, TODAY.plusDays(1), TODAY.plusDays(3)) }

        val results = runConcurrently(
            listOf<() -> Any>({ roomBlockService.create(CreateRoomBlockRequest(blockedRoom.id, TODAY, TODAY.plusDays(5), "고장")) }) +
                reservations.zip(otherRooms).map { (reservation, room) -> { assignmentService.assign(reservation.id, room.id, 0) } },
        )

        assertEquals(List(ASSIGN_COUNT + 1) { null }, results)
    }

    @Test
    fun `커밋 직전의 배정과 겹치면 기다렸다가 ROOM_CHANGED로 거절하고 배정은 남는다`() {
        val deluxe = testData.roomType()
        val room = testData.room(deluxe, "101")
        val reservation = testData.reservation(deluxe, TODAY.plusDays(1), TODAY.plusDays(3))
        val inserted = CountDownLatch(1)
        val commit = CountDownLatch(1)

        Executors.newFixedThreadPool(2).use { executor ->
            // 배정 API와 같은 순서로 예약 행을 잠그고 방 사용 기록을 넣은 뒤 커밋하지 않고 멈춘다.
            val assignment = executor.submit {
                transactionTemplate.executeWithoutResult {
                    reservationRepository.increaseAssignmentVersion(reservation.id, 0)
                    occupancyRepository.saveAllAndFlush(
                        reservation.stayDates().map { Occupancy.ofReservation(room.id, it, reservation.id) },
                    )
                    inserted.countDown()
                    commit.await()
                }
            }
            try {
                assertTrue(inserted.await(10, TimeUnit.SECONDS), "배정 트랜잭션이 방 사용 기록을 넣지 못했다")
                val block = executor.submit<CreateRoomBlockResponse> {
                    roomBlockService.create(CreateRoomBlockRequest(room.id, TODAY, TODAY.plusDays(5), "고장"))
                }
                awaitBlockWaitingForOccupancyLock()
                commit.countDown()
                assignment.get(10, TimeUnit.SECONDS)

                val e = assertThrows<ExecutionException> { block.get(10, TimeUnit.SECONDS) }
                assertEquals(ErrorCode.ROOM_CHANGED, (e.cause as ApiException).code)
            } finally {
                commit.countDown()
            }
        }
        assertEquals(2, occupancyRepository.findByReservationId(reservation.id).size)
        assertEquals(0, roomBlockRepository.count())
    }

    /** 판매 중지의 방 사용 기록 잠금 읽기가 끝나지 않고 머물러 있으면 배정의 커밋을 기다리는 중이다. */
    private fun awaitBlockWaitingForOccupancyLock() {
        repeat(100) {
            val waiting = jdbcTemplate.queryForList("SHOW FULL PROCESSLIST")
                .mapNotNull { it["Info"] as? String }
                .any { it.contains("from occupancy") && it.contains("for update") }
            if (waiting) return
            Thread.sleep(50)
        }
        fail("판매 중지 등록이 방 사용 기록 잠금을 기다리지 않았다")
    }

    /** 모든 요청을 한꺼번에 출발시키고, 각 요청의 오류 코드를 돌려준다. 성공은 null이다. */
    private fun runConcurrently(actions: List<() -> Any>): List<ErrorCode?> {
        val start = CountDownLatch(1)
        Executors.newFixedThreadPool(actions.size).use { executor ->
            val futures = actions.map { action ->
                executor.submit<ErrorCode?> {
                    start.await()
                    try {
                        action()
                        null
                    } catch (e: ApiException) {
                        e.code
                    }
                }
            }
            start.countDown()
            return futures.map { it.get() }
        }
    }

    companion object {
        private const val ASSIGN_COUNT = 5
        private const val REPEAT_COUNT = 5
    }
}
