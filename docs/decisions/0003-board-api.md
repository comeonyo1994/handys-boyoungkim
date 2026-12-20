# 0003. 배정표 조회 API와 /api 중계

4단계(배정표 조회와 화면, 새로고침 버튼)를 만들면서 정했다. tech-spec 8장 미결 사항 "API 경로와 요청·응답 필드의 세부 형태" 중 배정표 조회 부분이다.

## 기간은 `from` 포함, `to` 미포함으로 받는다

`GET /api/board?from=2026-12-20&to=2027-01-03`

체크아웃, 판매 중지의 `end_date`와 같은 규칙이라 날짜 계산을 한 가지 방식으로 맞출 수 있다.

- 둘 다 생략하면 오늘(호텔 시간)부터 14일이다. 화면이 처음 열릴 때 브라우저 시계 대신 서버의 오늘을 쓰게 하려는 것이다.
- `to`만 생략하면 `from`부터 14일이다. `from`만 생략하면 오늘부터 `to`까지다.
- `from >= to`이거나 기간이 31일을 넘으면 422 `INVALID_PERIOD`로 거절한다. 화면은 2주씩 보므로 31일이면 충분하고, 상한이 없으면 한 번에 몇 년 치를 읽는 요청을 막을 수 없다.

## 응답 필드

| 필드 | 내용 |
| --- | --- |
| `from`, `to`, `today` | 실제로 적용한 기간과 호텔 시간의 오늘 |
| `roomTypes` | `id`, `name` |
| `rooms` | `id`, `roomTypeId`, `number`, `housekeepingStatus`. 타입, 번호 순 |
| `assignments` | 기간에 하루라도 걸친 배정 막대. `reservationId`, `roomId`, `guestName`, `checkIn`, `checkOut`, `status`, `requestedRoomId`, `pinned`, `version` |
| `roomBlocks` | 기간에 하루라도 걸친 판매 중지. `id`, `roomId`, `startDate`, `endDate`, `reason` |
| `unassignedReservations` | 취소되지 않았고 기간에 걸치며 방 사용 기록이 없는 예약. `id`, `roomTypeId`, `guestName`, `checkIn`, `checkOut`, `status`, `requestedRoomId`, `version`. `status`는 5단계에서 더했다. 끌어서 배정한 뒤 고정 배정인지 화면이 바로 그리려면 체크인 여부가 필요하다 |
| `unsolvableReservations` | 다시 배정해도 넣을 호실이 없는 예약. `reservationId`, `reason`(`NOT_ENOUGH_ROOMS`, `PINNED_CONFLICT`). 6단계에서 더했다([결정 0005](0005-reassignment.md)). 모두 `unassignedReservations`에도 있다 |

- 막대의 `checkIn`, `checkOut`은 기간 밖이어도 예약의 원래 날짜를 담는다. 화면이 기간에 맞게 잘라 그리고 잘린 쪽을 표시한다.
- `pinned`는 저장하지 않고 예약 정보로 계산한다(tech-spec 2장).
- `version`은 5단계에서 끌어서 배정할 때 그대로 돌려보낸다.
- 방 사용 기록은 1박에 한 줄이지만 막대 하나로 묶어서 돌려준다. 같은 예약의 기록은 모두 같은 호실이다.

모두 한 번의 읽기 전용 트랜잭션에서 읽는다. MySQL 기본 격리 수준에서는 트랜잭션 안의 읽기가 같은 시점을 보므로, 막대의 위치와 버전이 서로 다른 시점의 값이 되지 않는다.

점검 경고는 R8이라 이번 제출에서 다루지 않는다. 그때 필드를 더한다.

## 화면은 같은 주소의 `/api`로 부르고 Next.js가 백엔드로 넘긴다

`frontend/app/api/[...path]/route.ts`가 `/api/...` 요청의 메서드, 쿼리, 본문, `Content-Type`, `Accept`를 백엔드로 넘기고, 응답의 상태 코드와 본문을 그대로 돌려준다. 409, 422 오류 본문도 그대로다. 백엔드 주소는 실행할 때 환경 변수 `BACKEND_URL`(기본 `http://localhost:8080`)로 읽는다. Docker Compose에서는 `http://backend:8080`이다.

- 브라우저 입장에서는 같은 주소라 CORS 설정이 필요 없다.
- 백엔드 주소가 빌드 결과에 박히지 않아서, 같은 이미지를 다른 환경에서 그대로 쓸 수 있다.
- 요청 헤더는 `Content-Type`과 `Accept`만 넘긴다. 쿠키나 인증 헤더는 넘기지 않는다. 지금은 쓰지 않고, 필요해지면 그때 고른다.

검토한 대안:

- 브라우저가 백엔드를 직접 부르고 백엔드에 CORS 허용: 백엔드 주소를 `NEXT_PUBLIC_` 변수로 빌드 때 넣어야 해서 실행 환경마다 다시 빌드해야 한다.
- `next.config.ts`의 `rewrites`: 설정이 짧지만 목적지 주소를 빌드 때 정한다.
