# 0002. 시연용 새 예약과 취소 API

3단계(시연용 새 예약과 취소 API)를 만들면서 정했다. tech-spec 8장 미결 사항 "API 경로와 요청·응답 필드의 세부 형태" 중 예약 API 부분이다.

## 새 예약과 취소의 형태

- `POST /api/reservations` → 201. 본문에 `guestName`, `roomTypeId`, `checkIn`, `checkOut`, `requestedRoomId`(없어도 된다). 미배정 상태(`CONFIRMED`, 버전 0)로 만든다.
- `POST /api/reservations/{id}/cancel` → 200. 본문이 없다.

둘 다 응답은 `id`, `guestName`, `roomTypeId`, `checkIn`, `checkOut`, `status`, `requestedRoomId`, `version`이다.

## 취소는 버전을 받지 않는다

버전 비교(낙관적 락)는 운영자가 몇 분 전에 본 화면을 근거로 배정을 바꿀 때, 그 사이 다른 변경을 덮어쓰지 않게 하려는 장치다. 취소는 다르다. 손님이나 판매처가 보낸 상태 변경이라서, 운영자가 그 사이 배정을 바꿨든 아니든 항상 반영돼야 한다. 그래서 버전 대신 상태 조건으로 지킨다.

```sql
update reservation set status = 'CANCELLED', assignment_version = assignment_version + 1
where id = ? and status = 'CONFIRMED' and check_in >= ?
```

한 문장이라 확인과 변경 사이에 틈이 없다. 0행이면 예약을 다시 읽어 `RESERVATION_NOT_FOUND`, `RESERVATION_CHECKED_IN`, `RESERVATION_ALREADY_CANCELLED`, `PAST_DATE` 중 하나로 응답한다.

취소도 `assignment_version`을 올린다(tech-spec 3장 "예약 상태 변화"). 그 예약을 보고 있던 운영자가 옛 버전으로 배정을 해제하려 하면 `VERSION_CONFLICT`를 받는다. 배정(PUT)은 버전보다 상태 검사가 먼저라서 `RESERVATION_NOT_ASSIGNABLE`(422)을 받는다. 어느 쪽이든 취소된 예약에 배정이 다시 생기지는 않는다.

검토한 대안:

- 배정 API처럼 버전을 받기: 운영자가 배정을 바꾸는 순간과 겹치면 손님의 취소가 `VERSION_CONFLICT`로 거절된다. 손님 쪽 변경이 운영자 화면 때문에 막히는 건 맞지 않다.

## 잠금 순서는 배정 API와 같게 한다

취소는 예약 행을 먼저 잠그고(위 UPDATE), 그다음 방 사용 기록을 기본 키로 지운다. 배정 API도 버전을 올리며 예약 행을 먼저 잠그고 방 사용 기록을 고친다. 순서가 같아서 같은 예약의 취소와 배정이 서로를 기다리다 deadlock이 나지 않는다. 기본 키로만 지우는 규칙은 두 곳이 같이 쓰도록 `OccupancyRepository.deleteByReservation`으로 옮겼다([결정 0001](0001-assignment-api.md)과 같은 이유).

## 체크인이 오늘 이전인 예약은 취소하지 않고 `PAST_DATE`(422)로 거절한다

취소하면 방 사용 기록을 지우는데, 지난 날짜의 기록까지 지우게 된다. 정책서는 오늘 이전 날짜의 배정을 고칠 수 없게 한다. 오늘 체크인하는 예약은 취소할 수 있다. 체크인 날짜가 지났는데 오지 않은 손님(노쇼)은 PRD의 이후 과제라 이번에는 다루지 않는다.

## 이미 취소된 예약을 다시 취소하면 `RESERVATION_ALREADY_CANCELLED`(422)로 거절한다

버전도 오르지 않는다. 같은 요청이 두 번 와도 상태는 한 번 취소한 것과 같지만, 아무 일도 없었는데 200을 돌려주면 시연할 때 무엇이 일어났는지 헷갈린다.

검토한 대안:

- 200으로 그대로 돌려주기(멱등 처리): 판매처 연동처럼 재시도가 잦은 곳에는 맞지만, 지금은 시연용이라 거절이 더 분명하다.

## 체크인이 오늘 이전인 새 예약은 `PAST_DATE`(422)로 거절한다

정책서는 오늘 이전 날짜의 배정을 고칠 수 없게 한다. 지난 날짜로 예약을 만들면 배정할 수도 없는 예약이 생긴다. 오늘 체크인은 만들 수 있다.

## 새 오류 코드

| HTTP | 코드 | 상황 |
| --- | --- | --- |
| 404 | `ROOM_TYPE_NOT_FOUND` | 없는 객실 타입으로 예약을 만들려 했다. |
| 422 | `INVALID_RESERVATION` | 손님 이름이 비었거나 체크아웃이 체크인보다 뒤가 아니다. |
| 422 | `RESERVATION_CHECKED_IN` | 체크인한 예약을 취소하려 했다. |
| 422 | `RESERVATION_ALREADY_CANCELLED` | 이미 취소된 예약을 취소하려 했다. |

요청 호실이 없거나 예약과 다른 타입이면 `ROOM_NOT_FOUND`, `ROOM_TYPE_MISMATCH`를 그대로 쓴다. `PAST_DATE`도 함께 쓰게 되어 메시지를 "오늘 이전 날짜는 바꿀 수 없습니다."로 넓혔다.
