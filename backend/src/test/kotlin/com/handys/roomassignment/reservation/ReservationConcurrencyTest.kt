package com.handys.roomassignment.reservation

import com.handys.roomassignment.TestcontainersConfiguration
import com.handys.roomassignment.assignment.AssignmentService
import com.handys.roomassignment.common.error.ApiException
import com.handys.roomassignment.common.error.ErrorCode
import com.handys.roomassignment.occupancy.Occupancy
import com.handys.roomassignment.occupancy.OccupancyRepository
import com.handys.roomassignment.support.FixedClockConfiguration
import com.handys.roomassignment.support.FixedClockConfiguration.Companion.TODAY
import com.handys.roomassignment.support.TestData
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.RepeatedTest
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.data.repository.findByIdOrNull
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/** 취소가 배정과 동시에 들어와도 취소는 항상 반영되고 배정이 틀린 상태로 남지 않는지 확인한다. */
@Import(TestcontainersConfiguration::class, FixedClockConfiguration::class, TestData::class)
@SpringBootTest
class ReservationConcurrencyTest @Autowired constructor(
    private val reservationService: ReservationService,
    private val assignmentService: AssignmentService,
    private val reservationRepository: ReservationRepository,
    private val occupancyRepository: OccupancyRepository,
    private val testData: TestData,
    private val transactionTemplate: TransactionTemplate,
    private val jdbcTemplate: JdbcTemplate,
) {
    @AfterEach
    fun tearDown() = testData.clear()

    @RepeatedTest(REPEAT_COUNT)
    fun `같은 예약에 취소와 배정이 동시에 들어오면 취소는 성공하고 방 사용 기록은 남지 않는다`() {
        val deluxe = testData.roomType()
        val rooms = (1..REQUEST_COUNT).map { testData.room(deluxe, "1%02d".format(it)) }
        val reservation = testData.reservation(deluxe, TODAY.plusDays(1), TODAY.plusDays(4))

        val results = runConcurrently(
            listOf { reservationService.cancel(reservation.id) } +
                rooms.map { room -> { assignmentService.assign(reservation.id, room.id, 0) } },
        )

        assertNull(results.first())
        val assignResults = results.drop(1)
        assertTrue(assignResults.count { it == null } <= 1)
        assertTrue(
            assignResults.filterNotNull().all {
                it == ErrorCode.VERSION_CONFLICT || it == ErrorCode.RESERVATION_NOT_ASSIGNABLE
            },
            "배정 결과: $assignResults",
        )
        val saved = reservationRepository.findByIdOrNull(reservation.id)!!
        assertEquals(ReservationStatus.CANCELLED, saved.status)
        assertEquals(1L + assignResults.count { it == null }, saved.assignmentVersion)
        assertEquals(0, occupancyRepository.count())
    }

    @RepeatedTest(REPEAT_COUNT)
    fun `취소로 비는 자리에 다른 예약들이 동시에 배정해도 이중 배정은 생기지 않는다`() {
        val deluxe = testData.roomType()
        val room = testData.room(deluxe, "101")
        val cancelled = testData.reservation(deluxe, TODAY.plusDays(1), TODAY.plusDays(4))
        testData.assign(cancelled, room)
        val others = (1..REQUEST_COUNT).map { testData.reservation(deluxe, TODAY.plusDays(1), TODAY.plusDays(4)) }

        val results = runConcurrently(
            listOf { reservationService.cancel(cancelled.id) } +
                others.map { other -> { assignmentService.assign(other.id, room.id, 0) } },
        )

        assertNull(results.first())
        val assignResults = results.drop(1)
        assertTrue(assignResults.count { it == null } <= 1)
        assertTrue(assignResults.filterNotNull().all { it == ErrorCode.ROOM_OCCUPIED }, "배정 결과: $assignResults")
        val rows = occupancyRepository.findAll()
        assertTrue(rows.none { it.reservationId == cancelled.id })
        assertEquals(rows.size, rows.map { it.roomId to it.stayDate }.toSet().size)
        assertEquals(if (assignResults.contains(null)) 3 else 0, rows.size)
    }

    @Test
    fun `배정이 커밋되기 직전에 시작한 취소는 배정 커밋을 기다렸다가 그 방 사용 기록까지 지운다`() {
        val deluxe = testData.roomType()
        val room = testData.room(deluxe, "101")
        val reservation = testData.reservation(deluxe, TODAY.plusDays(1), TODAY.plusDays(4))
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
                val cancel = executor.submit<ReservationResponse> { reservationService.cancel(reservation.id) }
                awaitCancelWaitingForLock()
                commit.countDown()
                assignment.get(10, TimeUnit.SECONDS)

                val result = cancel.get(10, TimeUnit.SECONDS)
                assertEquals(ReservationStatus.CANCELLED, result.status)
                assertEquals(2, result.version)
            } finally {
                commit.countDown()
            }
        }
        assertEquals(0, occupancyRepository.count())
    }

    /** 취소의 UPDATE가 끝나지 않고 머물러 있으면 예약 행 잠금을 기다리는 중이다. */
    private fun awaitCancelWaitingForLock() {
        repeat(100) {
            val running = jdbcTemplate.queryForList("SHOW PROCESSLIST")
                .mapNotNull { it["Info"] as? String }
                .any { it.startsWith("update reservation") && it.contains("'CANCELLED'") }
            if (running) return
            Thread.sleep(50)
        }
        fail("취소가 예약 행 잠금을 기다리지 않았다")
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
        private const val REQUEST_COUNT = 10
        private const val REPEAT_COUNT = 5
    }
}
