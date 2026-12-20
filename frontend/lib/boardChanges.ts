// 배정표에 배정 변경을 반영하는 순수 함수. 먼저 보여 주기, 확정, 되돌리기, 늦게 온 배정표 맞추기에 쓴다.

import type { AssignmentResult, Board, BoardAssignment, UnassignedReservation } from "./api";
import type { DraggedReservation } from "./dragRules";

/** 예약을 둘 자리와 버전. roomId가 null이면 미배정이다. */
export type AssignmentState = Pick<AssignmentResult, "roomId" | "version">;

/** 바꾸려는 예약과 그 결과 상태. 저장 중이면 목표 호실과 끌 때의 버전, 확정이면 서버 응답이다. */
export type TrackedChange = { reservation: DraggedReservation; state: AssignmentState };

/** 배정표에 보이는 그 예약의 자리와 버전. 배정표에 없으면 null. */
export function shownAssignmentState(board: Board, reservationId: number): AssignmentState | null {
  const assignment = board.assignments.find((candidate) => candidate.reservationId === reservationId);
  if (assignment) return { roomId: assignment.roomId, version: assignment.version };
  const unassigned = board.unassignedReservations.find((candidate) => candidate.id === reservationId);
  return unassigned ? { roomId: null, version: unassigned.version } : null;
}

/**
 * 예약을 change.roomId 호실에(null이면 미배정 목록에) 두고 버전을 change.version으로 맞춘다.
 * 그사이 기간을 바꿔 배정표에 그 예약이 없으면 그대로 둔다.
 */
export function applyAssignmentChange(board: Board, reservation: DraggedReservation, change: AssignmentState): Board {
  const { reservationId } = reservation;
  if (!shownAssignmentState(board, reservationId)) return board;

  const assignments = board.assignments.filter((assignment) => assignment.reservationId !== reservationId);
  const unassignedReservations = board.unassignedReservations.filter(
    (unassigned) => unassigned.id !== reservationId,
  );

  if (change.roomId !== null) {
    const assignment: BoardAssignment = {
      reservationId,
      roomId: change.roomId,
      guestName: reservation.guestName,
      checkIn: reservation.checkIn,
      checkOut: reservation.checkOut,
      status: reservation.status,
      requestedRoomId: reservation.requestedRoomId,
      // 서버의 Reservation.isPinned()와 같은 계산이다.
      pinned: reservation.status === "CHECKED_IN" || reservation.requestedRoomId !== null,
      version: change.version,
    };
    assignments.push(assignment);
  } else {
    const unassigned: UnassignedReservation = {
      id: reservationId,
      roomTypeId: reservation.roomTypeId,
      guestName: reservation.guestName,
      checkIn: reservation.checkIn,
      checkOut: reservation.checkOut,
      status: reservation.status,
      requestedRoomId: reservation.requestedRoomId,
      version: change.version,
    };
    unassignedReservations.push(unassigned);
    // 서버와 같은 순서(체크인, ID)를 지킨다.
    unassignedReservations.sort((a, b) => (a.checkIn === b.checkIn ? a.id - b.id : a.checkIn < b.checkIn ? -1 : 1));
  }

  return { ...board, assignments, unassignedReservations };
}

/** 배정표에 이미 더 새 버전이 보이면 그대로 둔다. 서버 응답을 반영할 때 쓴다. */
export function applyUnlessNewerShown(board: Board, reservation: DraggedReservation, change: AssignmentState): Board {
  const shown = shownAssignmentState(board, reservation.reservationId);
  if (shown && shown.version > change.version) return board;
  return applyAssignmentChange(board, reservation, change);
}

/**
 * 새로 받은 배정표에 저장 중·확정된 변경을 다시 얹는다. 화면 표시만 맞출 뿐 서버에 다시 저장하지 않는다.
 * 받은 버전이 확정 버전 이상이면 서버가 이미 반영한 것이라 그 확정 기록은 settledReservationIds로 돌려준다.
 */
export function reconcileLoadedBoard(
  loaded: Board,
  confirmed: Iterable<TrackedChange>,
  pending: Iterable<TrackedChange>,
): { board: Board; settledReservationIds: number[] } {
  let board = loaded;
  const settledReservationIds: number[] = [];
  for (const { reservation, state } of confirmed) {
    const shown = shownAssignmentState(board, reservation.reservationId);
    if (!shown) continue;
    if (shown.version < state.version) board = applyAssignmentChange(board, reservation, state);
    else settledReservationIds.push(reservation.reservationId);
  }
  for (const { reservation, state } of pending) {
    board = applyAssignmentChange(board, reservation, state);
  }
  return { board, settledReservationIds };
}
