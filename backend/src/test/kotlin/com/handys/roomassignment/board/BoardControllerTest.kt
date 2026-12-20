package com.handys.roomassignment.board

import com.handys.roomassignment.TestcontainersConfiguration
import com.handys.roomassignment.reservation.ReservationStatus
import com.handys.roomassignment.support.FixedClockConfiguration
import com.handys.roomassignment.support.FixedClockConfiguration.Companion.TODAY
import com.handys.roomassignment.support.TestData
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get

@Import(TestcontainersConfiguration::class, FixedClockConfiguration::class, TestData::class)
@SpringBootTest
@AutoConfigureMockMvc
class BoardControllerTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val testData: TestData,
) {
    @AfterEach
    fun tearDown() = testData.clear()

    @Test
    fun `배정표를 돌려준다`() {
        val deluxe = testData.roomType()
        val room = testData.room(deluxe, "101")
        val assigned = testData.reservation(deluxe, TODAY, TODAY.plusDays(2), ReservationStatus.CHECKED_IN)
        testData.assign(assigned, room)
        val unassigned = testData.reservation(deluxe, TODAY.plusDays(1), TODAY.plusDays(3))
        val roomBlock = testData.roomBlock(room, TODAY.plusDays(5), TODAY.plusDays(7))

        mockMvc.get("/api/board").andExpect {
            status { isOk() }
            jsonPath("$.from") { value(TODAY.toString()) }
            jsonPath("$.to") { value(TODAY.plusDays(14).toString()) }
            jsonPath("$.today") { value(TODAY.toString()) }
            jsonPath("$.roomTypes[0].name") { value("디럭스") }
            jsonPath("$.rooms[0].number") { value("101") }
            jsonPath("$.rooms[0].housekeepingStatus") { value("INSPECTED") }
            jsonPath("$.assignments[0].reservationId") { value(assigned.id) }
            jsonPath("$.assignments[0].roomId") { value(room.id) }
            jsonPath("$.assignments[0].status") { value("CHECKED_IN") }
            jsonPath("$.assignments[0].pinned") { value(true) }
            jsonPath("$.assignments[0].version") { value(0) }
            jsonPath("$.roomBlocks[0].id") { value(roomBlock.id) }
            jsonPath("$.unassignedReservations[0].id") { value(unassigned.id) }
            jsonPath("$.unassignedReservations[0].status") { value("CONFIRMED") }
            jsonPath("$.unsolvableReservations") { isArray() }
        }
    }

    @Test
    fun `기간이 잘못되면 422와 오류 코드를 돌려준다`() {
        mockMvc.get("/api/board") {
            param("from", TODAY.plusDays(3).toString())
            param("to", TODAY.toString())
        }.andExpect {
            status { isUnprocessableContent() }
            jsonPath("$.code") { value("INVALID_PERIOD") }
        }
    }
}
