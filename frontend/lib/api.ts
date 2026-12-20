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
};

/** 배정, 호실 이동, 배정 해제의 응답. 해제했거나 미배정이면 roomId가 null이다. */
export type AssignmentResult = {
  reservationId: number;
  roomId: number | null;
  version: number;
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
