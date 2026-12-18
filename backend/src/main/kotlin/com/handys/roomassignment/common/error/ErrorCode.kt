package com.handys.roomassignment.common.error

import org.springframework.http.HttpStatus

/** 409는 다른 사람의 변경과 부딪힌 경우라 다시 시도하면 되고, 422는 규칙상 안 되는 경우다. */
enum class ErrorCode(val status: HttpStatus, val message: String) {
    RESERVATION_NOT_FOUND(HttpStatus.NOT_FOUND, "예약을 찾을 수 없습니다."),
    ROOM_NOT_FOUND(HttpStatus.NOT_FOUND, "호실을 찾을 수 없습니다."),
    VERSION_CONFLICT(HttpStatus.CONFLICT, "다른 운영자가 이 예약의 배정을 먼저 바꿨습니다."),
    ROOM_OCCUPIED(HttpStatus.CONFLICT, "그 호실은 해당 날짜에 이미 사용 중입니다."),
    ASSIGNMENT_PINNED(HttpStatus.UNPROCESSABLE_CONTENT, "고정 배정은 옮기거나 해제할 수 없습니다."),
    ROOM_TYPE_MISMATCH(HttpStatus.UNPROCESSABLE_CONTENT, "예약한 객실 타입의 호실에만 배정할 수 있습니다."),
    REQUESTED_ROOM_MISMATCH(HttpStatus.UNPROCESSABLE_CONTENT, "손님이 요청한 호실에만 배정할 수 있습니다."),
    RESERVATION_NOT_ASSIGNABLE(HttpStatus.UNPROCESSABLE_CONTENT, "취소된 예약은 배정할 수 없습니다."),
    PAST_DATE(HttpStatus.UNPROCESSABLE_CONTENT, "오늘 이전 날짜의 배정은 바꿀 수 없습니다."),
}
