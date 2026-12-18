# 0001. 배정 API의 세부 형태

2단계(배정, 호실 이동, 배정 해제 API)를 만들면서 정했다. tech-spec 8장 미결 사항 "API 경로와 요청·응답 필드의 세부 형태" 중 배정 API 부분이다.

## 배정 해제의 버전은 쿼리 파라미터로 받는다

`DELETE /api/reservations/{id}/assignment?version=3`

HTTP 표준(RFC 9110)은 DELETE 요청 본문에 정해진 의미를 두지 않아서, 프록시나 라이브러리가 본문을 버릴 수 있다. 본문 없는 DELETE가 관례에 맞다.

검토한 대안:

- 요청 본문 `{"version": 3}`: PUT과 방식이 같지만 위 이유로 뺐다.
- `If-Match` 헤더: 낙관적 락을 위한 HTTP 표준 방식이다. 하지만 PUT도 헤더로 바꾸고 응답도 409 대신 412로 바꾸는 게 관례라서 tech-spec의 `VERSION_CONFLICT` 설계까지 바뀐다.

## 요청 호실이 아닌 곳에 배정하면 `REQUESTED_ROOM_MISMATCH`(422)로 거절한다

`ROOM_TYPE_MISMATCH`를 다시 쓰면 같은 타입 호실인데도 "타입 불일치"라고 나와서 운영자가 이유를 알 수 없다.

## 오류 응답은 `code`, `message`, `current`로 한다

```json
{ "code": "VERSION_CONFLICT", "message": "...", "current": { "reservationId": 1, "roomId": 12, "version": 4 } }
```

`current`는 `VERSION_CONFLICT`일 때만 담는다. 충돌 팝업이 "지금 상태"를 보여 주는 데 쓴다. 없는 예약과 호실은 404 `RESERVATION_NOT_FOUND`, `ROOM_NOT_FOUND`로 돌려준다.

## 같은 자리를 두고 다투다 생긴 deadlock은 `ROOM_OCCUPIED`(409)로 돌려준다

같은 호실·날짜에 세 요청 이상이 동시에 들어오고 먼저 넣은 쪽이 롤백하면, MySQL이 남은 요청 중 하나를 deadlock으로 끊는다. 끊긴 요청은 다른 요청과 같은 자리를 두고 다투다 진 것이어서, 운영자는 최신 상태를 보고 다시 고르면 된다. 데이터베이스가 그 트랜잭션을 통째로 롤백하므로 배정이 틀린 상태로 남지는 않는다.

검토한 대안:

- 서버에서 한 번 더 시도: 이미 다른 요청이 그 자리를 차지했을 가능성이 높아서 결국 `ROOM_OCCUPIED`가 나온다.
