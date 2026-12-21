package com.handys.roomassignment.roomblock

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
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.post
import java.time.LocalDate

@Import(TestcontainersConfiguration::class, FixedClockConfiguration::class, TestData::class)
@SpringBootTest
@AutoConfigureMockMvc
class RoomBlockControllerTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val testData: TestData,
) {
    @AfterEach
    fun tearDown() = testData.clear()

    @Test
    fun `등록하면 201과 함께 판매 중지와 풀린 예약을 돌려준다`() {
        val deluxe = testData.roomType()
        val room = testData.room(deluxe, "101")
        val reservation = testData.reservation(deluxe, TODAY.plusDays(1), TODAY.plusDays(3))
        testData.assign(reservation, room)

        create(room.id, TODAY, TODAY.plusDays(2)).andExpect {
            status { isCreated() }
            jsonPath("$.roomBlock.roomId") { value(room.id) }
            jsonPath("$.roomBlock.endDate") { value(TODAY.plusDays(2).toString()) }
            jsonPath("$.releasedReservations[0].reservationId") { value(reservation.id) }
            jsonPath("$.releasedReservations[0].version") { value(1) }
        }
    }

    @Test
    fun `체크인한 손님이 있으면 422와 상황에 맞는 문구를 돌려준다`() {
        val deluxe = testData.roomType()
        val room = testData.room(deluxe, "101")
        val reservation = testData.reservation(deluxe, TODAY, TODAY.plusDays(2), ReservationStatus.CHECKED_IN)
        testData.assign(reservation, room)

        create(room.id, TODAY, TODAY.plusDays(1)).andExpect {
            status { isUnprocessableContent() }
            jsonPath("$.code") { value("ASSIGNMENT_PINNED") }
            jsonPath("$.message") { value("체크인한 손님이 있는 기간에는 판매 중지를 등록할 수 없습니다.") }
        }
    }

    @Test
    fun `해제하면 204를 돌려준다`() {
        val room = testData.room(testData.roomType(), "101")
        val roomBlock = testData.roomBlock(room, TODAY.plusDays(1), TODAY.plusDays(2))

        mockMvc.delete("/api/room-blocks/${roomBlock.id}").andExpect { status { isNoContent() } }
        mockMvc.delete("/api/room-blocks/${roomBlock.id}").andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("ROOM_BLOCK_NOT_FOUND") }
        }
    }

    private fun create(roomId: Long, startDate: LocalDate, endDate: LocalDate) =
        mockMvc.post("/api/room-blocks") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"roomId": $roomId, "startDate": "$startDate", "endDate": "$endDate", "reason": "고장"}"""
        }
}
