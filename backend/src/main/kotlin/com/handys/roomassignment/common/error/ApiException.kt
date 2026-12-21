package com.handys.roomassignment.common.error

/** [current]는 충돌 응답에 지금 상태를 담을 때 쓴다. [message]는 같은 코드라도 상황에 맞는 문구가 필요할 때 바꾼다. */
class ApiException(
    val code: ErrorCode,
    val current: Any? = null,
    override val message: String = code.message,
) : RuntimeException(message)
