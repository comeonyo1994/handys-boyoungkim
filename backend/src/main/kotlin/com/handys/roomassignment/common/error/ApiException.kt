package com.handys.roomassignment.common.error

/** [current]는 충돌 응답에 지금 상태를 담을 때 쓴다. */
class ApiException(
    val code: ErrorCode,
    val current: Any? = null,
) : RuntimeException(code.message)
