package com.handys.roomassignment.assignment

import com.handys.roomassignment.TestcontainersConfiguration
import com.handys.roomassignment.common.error.ApiException
import com.handys.roomassignment.common.error.ErrorCode
import com.handys.roomassignment.occupancy.OccupancyRepository
import com.handys.roomassignment.support.FixedClockConfiguration
import com.handys.roomassignment.support.FixedClockConfiguration.Companion.TODAY
import com.handys.roomassignment.support.TestData
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlin.test.assertEquals

/** tech-spec 6장의 이중 배정 방지, 덮어쓰기 방지 기준을 확인한다. */
@Import(TestcontainersConfiguration::class, FixedClockConfiguration::class, TestData::class)
@SpringBootTest
class AssignmentConcurrencyTest @Autowired constructor(
    private val assignmentService: AssignmentService,
    private val occupancyRepository: OccupancyRepository,
    private val testData: TestData,
) {
    @AfterEach
    fun tearDown() = testData.clear()

    @Test
    fun `여러 운영자가 같은 호실 같은 날짜에 서로 다른 예약을 동시에 배정하면 하나만 성공한다`() {
        val deluxe = testData.roomType()
        val room = testData.room(deluxe, "101")
        val reservations = (1..REQUEST_COUNT).map {
            testData.reservation(deluxe, TODAY.plusDays(1), TODAY.plusDays(4))
        }

        val results = runConcurrently(reservations.map { { assignmentService.assign(it.id, room.id, 0) } })

        assertEquals(1, results.count { it == null })
        assertEquals(List(REQUEST_COUNT - 1) { ErrorCode.ROOM_OCCUPIED }, results.filterNotNull())
        val rows = occupancyRepository.findAll()
        assertEquals(3, rows.size)
        assertEquals(rows.size, rows.map { it.roomId to it.stayDate }.toSet().size)
    }

    @Test
    fun `서로 다른 호실에 동시에 배정하면 모두 성공한다`() {
        val deluxe = testData.roomType()
        val assignments = (1..REQUEST_COUNT).map {
            val room = testData.room(deluxe, "1%02d".format(it))
            testData.reservation(deluxe, TODAY.plusDays(1), TODAY.plusDays(4)) to room
        }

        val results = runConcurrently(
            assignments.map { (reservation, room) -> { assignmentService.assign(reservation.id, room.id, 0) } },
        )

        assertEquals(List(REQUEST_COUNT) { null }, results)
    }

    @Test
    fun `두 운영자가 같은 버전으로 같은 예약을 동시에 바꾸면 하나는 버전 충돌을 받는다`() {
        val deluxe = testData.roomType()
        val room101 = testData.room(deluxe, "101")
        val room102 = testData.room(deluxe, "102")
        val reservation = testData.reservation(deluxe, TODAY.plusDays(1), TODAY.plusDays(3))

        val results = runConcurrently(
            listOf(
                { assignmentService.assign(reservation.id, room101.id, 0) },
                { assignmentService.assign(reservation.id, room102.id, 0) },
            ),
        )

        assertEquals(listOf(ErrorCode.VERSION_CONFLICT), results.filterNotNull())
        assertEquals(1, occupancyRepository.findAll().map { it.roomId }.distinct().size)
    }

    /** 모든 요청을 한꺼번에 출발시키고, 각 요청의 오류 코드를 돌려준다. 성공은 null이다. */
    private fun runConcurrently(actions: List<() -> Unit>): List<ErrorCode?> {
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
    }
}
