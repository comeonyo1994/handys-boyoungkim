package com.handys.roomassignment.reservation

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
import org.springframework.test.web.servlet.post

@Import(TestcontainersConfiguration::class, FixedClockConfiguration::class, TestData::class)
@SpringBootTest
@AutoConfigureMockMvc
class ReservationControllerTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val testData: TestData,
) {
    @AfterEach
    fun tearDown() = testData.clear()

    @Test
    fun `새 예약을 만들면 201과 미배정 예약을 돌려준다`() {
        val deluxe = testData.roomType()

        mockMvc.post("/api/reservations") {
            contentType = MediaType.APPLICATION_JSON
            content = """
                {"guestName": "이지은", "roomTypeId": ${deluxe.id},
                 "checkIn": "${TODAY.plusDays(1)}", "checkOut": "${TODAY.plusDays(3)}"}
            """.trimIndent()
        }.andExpect {
            status { isCreated() }
            jsonPath("$.id") { isNumber() }
            jsonPath("$.guestName") { value("이지은") }
            jsonPath("$.roomTypeId") { value(deluxe.id) }
            jsonPath("$.checkIn") { value(TODAY.plusDays(1).toString()) }
            jsonPath("$.checkOut") { value(TODAY.plusDays(3).toString()) }
            jsonPath("$.status") { value("CONFIRMED") }
            jsonPath("$.requestedRoomId") { value(null) }
            jsonPath("$.version") { value(0) }
        }
    }

    @Test
    fun `취소하면 200과 취소된 예약을 돌려준다`() {
        val reservation = testData.reservation(testData.roomType(), TODAY, TODAY.plusDays(2))

        mockMvc.post("/api/reservations/${reservation.id}/cancel").andExpect {
            status { isOk() }
            jsonPath("$.status") { value("CANCELLED") }
            jsonPath("$.version") { value(1) }
        }
    }

    @Test
    fun `이미 취소된 예약을 취소하면 422와 오류 코드를 돌려준다`() {
        val reservation = testData.reservation(testData.roomType(), TODAY, TODAY.plusDays(2), ReservationStatus.CANCELLED)

        mockMvc.post("/api/reservations/${reservation.id}/cancel").andExpect {
            status { isUnprocessableContent() }
            jsonPath("$.code") { value("RESERVATION_ALREADY_CANCELLED") }
        }
    }
}
