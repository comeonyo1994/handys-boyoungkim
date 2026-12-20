package com.handys.roomassignment.reservation

import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** 예약이 바뀌는 상황을 시연하기 위한 API. 실제로는 판매처나 손님 쪽에서 들어오는 변경이다. */
@RestController
@RequestMapping("/api/reservations")
class ReservationController(
    private val reservationService: ReservationService,
) {
    @PostMapping
    fun create(@RequestBody request: CreateReservationRequest): ResponseEntity<ReservationResponse> =
        ResponseEntity.status(HttpStatus.CREATED).body(reservationService.create(request))

    @PostMapping("/{reservationId}/cancel")
    fun cancel(@PathVariable reservationId: Long): ReservationResponse =
        reservationService.cancel(reservationId)
}
