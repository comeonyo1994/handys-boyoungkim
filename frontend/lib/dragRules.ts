// 끄는 동안 화면에서 미리 하는 판단(결정 0004). 최종 판단은 서버가 하고, 문구는 백엔드 ErrorCode와 맞춘다.

import type { BoardAssignment, BoardRoom, ReservationStatus, UnassignedReservation } from "./api";
import type { RoomBars } from "./board";

export const DRAG_BLOCK_MESSAGES = {
  saving: "저장 중입니다.",
  pinned: "고정 배정은 옮기거나 해제할 수 없습니다.",
  pastDate: "오늘 이전 날짜는 바꿀 수 없습니다.",
};

export const DROP_BLOCK_MESSAGES = {
  roomTypeMismatch: "예약한 객실 타입의 호실에만 배정할 수 있습니다.",
  requestedRoomMismatch: "손님이 요청한 호실에만 배정할 수 있습니다.",
  roomOccupied: "그 호실은 해당 날짜에 이미 사용 중입니다.",
};

/** 끌고 있는 예약. 미배정 카드와 배정 막대를 같은 모양으로 다룬다. currentRoomId가 null이면 미배정이다. */
export type DraggedReservation = {
  reservationId: number;
  roomTypeId: number;
  guestName: string;
  checkIn: string;
  checkOut: string;
  status: ReservationStatus;
  requestedRoomId: number | null;
  currentRoomId: number | null;
  version: number;
};

export function draggedFromAssignment(assignment: BoardAssignment, roomTypeId: number): DraggedReservation {
  return {
    reservationId: assignment.reservationId,
    roomTypeId,
    guestName: assignment.guestName,
    checkIn: assignment.checkIn,
    checkOut: assignment.checkOut,
    status: assignment.status,
    requestedRoomId: assignment.requestedRoomId,
    currentRoomId: assignment.roomId,
    version: assignment.version,
  };
}

export function draggedFromUnassigned(reservation: UnassignedReservation): DraggedReservation {
  return {
    reservationId: reservation.id,
    roomTypeId: reservation.roomTypeId,
    guestName: reservation.guestName,
    checkIn: reservation.checkIn,
    checkOut: reservation.checkOut,
    status: reservation.status,
    requestedRoomId: reservation.requestedRoomId,
    currentRoomId: null,
    version: reservation.version,
  };
}

/** 막대나 카드를 끌 수 없는 이유. 끌 수 있으면 null. pinned는 배정된 예약에만 의미가 있다. */
export function dragBlockReason(
  reservation: { pinned: boolean; checkIn: string },
  today: string,
  saving: boolean,
): string | null {
  if (saving) return DRAG_BLOCK_MESSAGES.saving;
  if (reservation.pinned) return DRAG_BLOCK_MESSAGES.pinned;
  // 숙박 중간에 호실을 옮길 수 없으므로 지난 밤이 하나라도 있으면 바꿀 수 없다(서버와 같은 기준).
  if (reservation.checkIn < today) return DRAG_BLOCK_MESSAGES.pastDate;
  return null;
}

/** allowed는 초록, blocked는 빨강. unchanged는 지금 있는 호실이라 놓아도 아무 일이 없다. */
export type DropCheck =
  | { status: "allowed" }
  | { status: "blocked"; reason: string }
  | { status: "unchanged" };

function overlaps(start: string, end: string, otherStart: string, otherEnd: string): boolean {
  return start < otherEnd && otherStart < end;
}

/** 불러온 배정표에 있는 막대와 판매 중지만 본다. 거기 없는 기록은 서버가 ROOM_OCCUPIED로 거절한다. */
export function checkDrop(reservation: DraggedReservation, room: BoardRoom, bars: RoomBars): DropCheck {
  if (room.id === reservation.currentRoomId) return { status: "unchanged" };
  if (room.roomTypeId !== reservation.roomTypeId) {
    return { status: "blocked", reason: DROP_BLOCK_MESSAGES.roomTypeMismatch };
  }
  if (reservation.requestedRoomId !== null && reservation.requestedRoomId !== room.id) {
    return { status: "blocked", reason: DROP_BLOCK_MESSAGES.requestedRoomMismatch };
  }
  const occupied =
    bars.assignments.some(
      (assignment) =>
        assignment.reservationId !== reservation.reservationId &&
        overlaps(reservation.checkIn, reservation.checkOut, assignment.checkIn, assignment.checkOut),
    ) ||
    bars.roomBlocks.some((roomBlock) =>
      overlaps(reservation.checkIn, reservation.checkOut, roomBlock.startDate, roomBlock.endDate),
    );
  if (occupied) return { status: "blocked", reason: DROP_BLOCK_MESSAGES.roomOccupied };
  return { status: "allowed" };
}
