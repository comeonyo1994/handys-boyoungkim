package com.handys.roomassignment.reassignment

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
class ReassignmentControllerTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val testData: TestData,
) {
    @AfterEach
    fun tearDown() = testData.clear()

    @Test
    fun `안을 계산하면 옮길 것, 풀 수 없는 예약, 대상 버전을 돌려준다`() {
        val deluxe = testData.roomType()
        val room101 = testData.room(deluxe, "101")
        testData.room(deluxe, "102")
        val requested = testData.reservation(deluxe, TODAY.plusDays(1), TODAY.plusDays(2), requestedRoom = room101)
        testData.assign(requested, room101)
        val blocked = testData.reservation(deluxe, TODAY.plusDays(1), TODAY.plusDays(2), requestedRoom = room101)
        val unassigned = testData.reservation(deluxe, TODAY, TODAY.plusDays(1))

        plan(deluxe.id, """{"from": "$TODAY", "to": "${TODAY.plusDays(7)}"}""").andExpect {
            status { isOk() }
            jsonPath("$.roomTypeId") { value(deluxe.id) }
            jsonPath("$.from") { value(TODAY.toString()) }
            jsonPath("$.to") { value(TODAY.plusDays(7).toString()) }
            jsonPath("$.moves[0].reservationId") { value(unassigned.id) }
            jsonPath("$.moves[0].guestName") { value("김민수") }
            jsonPath("$.moves[0].checkIn") { value(TODAY.toString()) }
            jsonPath("$.moves[0].fromRoomId") { value(null) }
            jsonPath("$.moves[0].toRoomId") { value(room101.id) }
            jsonPath("$.unsolvableReservations[0].reservationId") { value(blocked.id) }
            jsonPath("$.unsolvableReservations[0].reason") { value("PINNED_CONFLICT") }
            jsonPath("$.reservationVersions.length()") { value(2) }
            jsonPath("$.reservationVersions[0].version") { value(0) }
        }
    }

    @Test
    fun `안을 계산할 때 기간이 잘못되거나 객실 타입이 없으면 거절한다`() {
        val deluxe = testData.roomType()

        plan(deluxe.id, """{"from": "${TODAY.plusDays(3)}", "to": "$TODAY"}""").andExpect {
            status { isUnprocessableContent() }
            jsonPath("$.code") { value("INVALID_PERIOD") }
        }
        plan(deluxe.id + 999, "{}").andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("ROOM_TYPE_NOT_FOUND") }
        }
    }

    @Test
    fun `안을 적용하면 옮긴 예약마다 호실과 올라간 버전을 돌려주고, 같은 안을 다시 적용하면 409다`() {
        val deluxe = testData.roomType()
        val room = testData.room(deluxe, "101")
        val reservation = testData.reservation(deluxe, TODAY, TODAY.plusDays(2))
        val body = """
            {"moves": [{"reservationId": ${reservation.id}, "toRoomId": ${room.id}}],
             "reservationVersions": [{"reservationId": ${reservation.id}, "version": 0}]}
        """.trimIndent()

        apply(deluxe.id, body).andExpect {
            status { isOk() }
            jsonPath("$[0].reservationId") { value(reservation.id) }
            jsonPath("$[0].roomId") { value(room.id) }
            jsonPath("$[0].version") { value(1) }
        }
        apply(deluxe.id, body).andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("PLAN_OUTDATED") }
        }
    }

    private fun plan(roomTypeId: Long, body: String) =
        mockMvc.post("/api/room-types/$roomTypeId/reassignment-plans") {
            contentType = MediaType.APPLICATION_JSON
            content = body
        }

    private fun apply(roomTypeId: Long, body: String) =
        mockMvc.post("/api/room-types/$roomTypeId/reassignments") {
            contentType = MediaType.APPLICATION_JSON
            content = body
        }
}
