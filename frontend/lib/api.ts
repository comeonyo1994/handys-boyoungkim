// 백엔드 응답 형태. 날짜는 "2026-12-20" 같은 ISO 문자열이다.

export type ReservationStatus = "CONFIRMED" | "CHECKED_IN" | "CANCELLED";
export type HousekeepingStatus = "DIRTY" | "CLEANING" | "INSPECTED";

export type BoardRoomType = { id: number; name: string };

export type BoardRoom = {
  id: number;
  roomTypeId: number;
  number: string;
  housekeepingStatus: HousekeepingStatus;
};

/** checkIn, checkOut은 기간 밖이어도 예약의 원래 날짜다. */
export type BoardAssignment = {
  reservationId: number;
  roomId: number;
  guestName: string;
  checkIn: string;
  checkOut: string;
  status: ReservationStatus;
  requestedRoomId: number | null;
  pinned: boolean;
  version: number;
};

export type BoardRoomBlock = {
  id: number;
  roomId: number;
  startDate: string;
  endDate: string;
  reason: string;
};

export type UnassignedReservation = {
  id: number;
  roomTypeId: number;
  guestName: string;
  checkIn: string;
  checkOut: string;
  status: ReservationStatus;
  requestedRoomId: number | null;
  version: number;
};

/** 다시 배정해도 넣을 호실이 없는 이유. */
export type UnsolvableReason = "NOT_ENOUGH_ROOMS" | "PINNED_CONFLICT";

/** 모두 unassignedReservations에도 있는 예약이다. */
export type BoardUnsolvableReservation = { reservationId: number; reason: UnsolvableReason };

/** from은 포함하고 to는 포함하지 않는다. */
export type Board = {
  from: string;
  to: string;
  today: string;
  roomTypes: BoardRoomType[];
  rooms: BoardRoom[];
  assignments: BoardAssignment[];
  roomBlocks: BoardRoomBlock[];
  unassignedReservations: UnassignedReservation[];
  unsolvableReservations: BoardUnsolvableReservation[];
};

/** fromRoomId가 null이면 미배정 예약을 새로 배정하는 것이다. */
export type ReassignmentMove = {
  reservationId: number;
  guestName: string;
  checkIn: string;
  checkOut: string;
  fromRoomId: number | null;
  toRoomId: number;
};

export type PlanUnsolvableReservation = {
  reservationId: number;
  guestName: string;
  checkIn: string;
  checkOut: string;
  reason: UnsolvableReason;
};

export type ReservationVersion = { reservationId: number; version: number };

/** 다시 배정 안. reservationVersions는 대상 예약 전부의 버전이며 적용할 때 그대로 돌려보낸다. */
export type ReassignmentPlan = {
  roomTypeId: number;
  from: string;
  to: string;
  moves: ReassignmentMove[];
  unsolvableReservations: PlanUnsolvableReservation[];
  reservationVersions: ReservationVersion[];
};

/** 배정, 호실 이동, 배정 해제의 응답. 해제했거나 미배정이면 roomId가 null이다. */
export type AssignmentResult = {
  reservationId: number;
  roomId: number | null;
  version: number;
};

/** 판매 중지 때문에 배정이 풀려 미배정이 된 예약. version은 풀면서 올라간 값이다. */
export type ReleasedReservation = {
  reservationId: number;
  guestName: string;
  checkIn: string;
  checkOut: string;
  version: number;
};

export type CreateRoomBlockResult = {
  roomBlock: BoardRoomBlock;
  releasedReservations: ReleasedReservation[];
};

/** 백엔드 오류 응답 {code, message, current}를 담는다. current는 VERSION_CONFLICT일 때만 있다. */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    message: string,
    readonly current: AssignmentResult | null = null,
  ) {
    super(message);
  }
}

async function requestJson<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(path, { cache: "no-store", ...init });
  if (response.status === 204) return undefined as T;
  if (response.ok) return (await response.json()) as T;

  const errorBody = (await response.json().catch(() => null)) as {
    code?: string;
    message?: string;
    current?: AssignmentResult;
  } | null;
  throw new ApiError(
    response.status,
    errorBody?.code ?? "UNKNOWN",
    errorBody?.message ?? `요청을 처리하지 못했습니다. (HTTP ${response.status})`,
    errorBody?.current ?? null,
  );
}

/** from을 생략하면 서버가 오늘(호텔 시간)부터 14일을 돌려준다. */
export function fetchBoard(from: string | null, signal?: AbortSignal): Promise<Board> {
  const query = from ? `?${new URLSearchParams({ from })}` : "";
  return requestJson<Board>(`/api/board${query}`, { signal });
}

/** 배정과 호실 이동. version은 배정표에서 읽은 값을 그대로 보낸다. */
export function assignReservation(reservationId: number, roomId: number, version: number): Promise<AssignmentResult> {
  return requestJson<AssignmentResult>(`/api/reservations/${reservationId}/assignment`, {
    method: "PUT",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ roomId, version }),
  });
}

export function unassignReservation(reservationId: number, version: number): Promise<AssignmentResult> {
  const query = new URLSearchParams({ version: String(version) });
  return requestJson<AssignmentResult>(`/api/reservations/${reservationId}/assignment?${query}`, { method: "DELETE" });
}

/** from 포함, to 미포함 기간의 다시 배정 안을 계산한다. 서버에 저장하지 않는다. */
export function fetchReassignmentPlan(roomTypeId: number, from: string, to: string): Promise<ReassignmentPlan> {
  return requestJson<ReassignmentPlan>(`/api/room-types/${roomTypeId}/reassignment-plans`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ from, to }),
  });
}

/** 안 전체를 한꺼번에 적용한다. 그사이 대상 예약이 바뀌었으면 PLAN_OUTDATED(409)로 거절된다. */
export function applyReassignment(plan: ReassignmentPlan): Promise<AssignmentResult[]> {
  return requestJson<AssignmentResult[]>(`/api/room-types/${plan.roomTypeId}/reassignments`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({
      moves: plan.moves.map(({ reservationId, toRoomId }) => ({ reservationId, toRoomId })),
      reservationVersions: plan.reservationVersions,
    }),
  });
}

/** 겹치는 배정은 풀리고 응답의 releasedReservations에 담긴다. endDate는 막지 않는 날이다. */
export function createRoomBlock(
  roomId: number,
  startDate: string,
  endDate: string,
  reason: string,
): Promise<CreateRoomBlockResult> {
  return requestJson<CreateRoomBlockResult>("/api/room-blocks", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ roomId, startDate, endDate, reason }),
  });
}

/** 이미 시작한 판매 중지는 오늘부터 풀린다. 풀렸던 예약은 원래 호실로 돌아가지 않는다. */
export function releaseRoomBlock(roomBlockId: number): Promise<void> {
  return requestJson<void>(`/api/room-blocks/${roomBlockId}`, { method: "DELETE" });
}
