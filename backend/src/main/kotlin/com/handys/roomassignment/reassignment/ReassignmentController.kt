package com.handys.roomassignment.reassignment

import com.handys.roomassignment.assignment.AssignmentResponse
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/room-types/{roomTypeId}")
class ReassignmentController(
    private val reassignmentService: ReassignmentService,
) {
    @PostMapping("/reassignment-plans")
    fun plan(@PathVariable roomTypeId: Long, @RequestBody request: ReassignmentPlanRequest): ReassignmentPlanResponse =
        reassignmentService.plan(roomTypeId, request.from, request.to)

    /** 옮긴 예약마다 바뀐 호실과 올라간 버전을 돌려준다. */
    @PostMapping("/reassignments")
    fun apply(@PathVariable roomTypeId: Long, @RequestBody request: ApplyReassignmentRequest): List<AssignmentResponse> =
        reassignmentService.apply(roomTypeId, request)
}
