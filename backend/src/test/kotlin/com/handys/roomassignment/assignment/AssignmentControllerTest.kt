package com.handys.roomassignment.assignment

import com.handys.roomassignment.TestcontainersConfiguration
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
import org.springframework.test.web.servlet.put

@Import(TestcontainersConfiguration::class, FixedClockConfiguration::class, TestData::class)
@SpringBootTest
@AutoConfigureMockMvc
class AssignmentControllerTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val testData: TestData,
) {
    @AfterEach
    fun tearDown() = testData.clear()

    @Test
    fun `배정하면 바뀐 호실과 올라간 버전을 돌려준다`() {
        val deluxe = testData.roomType()
        val room = testData.room(deluxe, "101")
        val reservation = testData.reservation(deluxe, TODAY, TODAY.plusDays(2))

        assign(reservation.id, room.id, version = 0).andExpect {
            status { isOk() }
            jsonPath("$.roomId") { value(room.id) }
            jsonPath("$.version") { value(1) }
        }
    }

    @Test
    fun `버전 충돌이면 409와 함께 지금 상태를 돌려준다`() {
        val deluxe = testData.roomType()
        val room101 = testData.room(deluxe, "101")
        val room102 = testData.room(deluxe, "102")
        val reservation = testData.reservation(deluxe, TODAY, TODAY.plusDays(2))
        assign(reservation.id, room101.id, version = 0)

        assign(reservation.id, room102.id, version = 0).andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("VERSION_CONFLICT") }
            jsonPath("$.current.roomId") { value(room101.id) }
            jsonPath("$.current.version") { value(1) }
        }
    }

    @Test
    fun `규칙 위반이면 422와 오류 코드를 돌려준다`() {
        val deluxe = testData.roomType()
        val suite = testData.roomType("스위트")
        val room = testData.room(suite, "201")
        val reservation = testData.reservation(deluxe, TODAY, TODAY.plusDays(2))

        assign(reservation.id, room.id, version = 0).andExpect {
            status { isUnprocessableContent() }
            jsonPath("$.code") { value("ROOM_TYPE_MISMATCH") }
            jsonPath("$.current") { doesNotExist() }
        }
    }

    @Test
    fun `배정 해제는 버전을 쿼리 파라미터로 받는다`() {
        val deluxe = testData.roomType()
        val room = testData.room(deluxe, "101")
        val reservation = testData.reservation(deluxe, TODAY, TODAY.plusDays(2))
        testData.assign(reservation, room)

        mockMvc.delete("/api/reservations/${reservation.id}/assignment?version=0").andExpect {
            status { isOk() }
            jsonPath("$.roomId") { value(null) }
            jsonPath("$.version") { value(1) }
        }
    }

    @Test
    fun `없는 예약이면 404를 돌려준다`() {
        mockMvc.delete("/api/reservations/999/assignment?version=0").andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("RESERVATION_NOT_FOUND") }
        }
    }

    private fun assign(reservationId: Long, roomId: Long, version: Long) =
        mockMvc.put("/api/reservations/$reservationId/assignment") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"roomId": $roomId, "version": $version}"""
        }
}
