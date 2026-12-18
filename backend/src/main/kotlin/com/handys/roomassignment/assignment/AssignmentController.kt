package com.handys.roomassignment.assignment

import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/reservations/{reservationId}/assignment")
class AssignmentController(
    private val assignmentService: AssignmentService,
) {
    @PutMapping
    fun assign(@PathVariable reservationId: Long, @RequestBody request: AssignRequest): AssignmentResponse =
        assignmentService.assign(reservationId, request.roomId, request.version)

    @DeleteMapping
    fun unassign(@PathVariable reservationId: Long, @RequestParam version: Long): AssignmentResponse =
        assignmentService.unassign(reservationId, version)
}
