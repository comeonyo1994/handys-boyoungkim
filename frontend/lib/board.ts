// 배정표를 그리기 위한 순수 함수. 날짜는 시간대 영향을 받지 않도록 UTC 자정으로 계산한다.

import type {
  Board,
  BoardAssignment,
  BoardRoom,
  BoardRoomBlock,
  BoardRoomType,
  HousekeepingStatus,
  UnassignedReservation,
  UnsolvableReason,
} from "./api";

const DAY_MILLISECONDS = 24 * 60 * 60 * 1000;
const WEEKDAY_LABELS = ["일", "월", "화", "수", "목", "금", "토"];

export const PERIOD_DAYS = 14;

export const HOUSEKEEPING_LABELS: Record<HousekeepingStatus, string> = {
  DIRTY: "청소 전",
  CLEANING: "청소 중",
  INSPECTED: "점검 완료",
};

export const UNSOLVABLE_REASON_LABELS: Record<UnsolvableReason, string> = {
  NOT_ENOUGH_ROOMS: "호실 부족",
  PINNED_CONFLICT: "고정 배정과 겹침",
};

function toUtcTime(date: string): number {
  return Date.parse(`${date}T00:00:00Z`);
}

export function addDays(date: string, days: number): string {
  return new Date(toUtcTime(date) + days * DAY_MILLISECONDS).toISOString().slice(0, 10);
}

export function daysBetween(from: string, to: string): number {
  return Math.round((toUtcTime(to) - toUtcTime(from)) / DAY_MILLISECONDS);
}

/** from 포함, to 미포함 날짜 목록. */
export function dateRange(from: string, to: string): string[] {
  return Array.from({ length: daysBetween(from, to) }, (_, index) => addDays(from, index));
}

export function nightCount(checkIn: string, checkOut: string): number {
  return daysBetween(checkIn, checkOut);
}

/** "12/20" */
export function formatMonthDay(date: string): string {
  const [, month, day] = date.split("-");
  return `${Number(month)}/${Number(day)}`;
}

/**
 * [from, to) 기간을 "12/20~1/2"로 쓴다. 해를 넘기거나 시작 연도가 오늘(today)과 다르면
 * "2026년 12/20~2027년 1/2"처럼 연도를 붙인다.
 */
export function formatPeriod(from: string, to: string, today?: string): string {
  const last = addDays(to, -1);
  const year = (date: string) => date.slice(0, 4);
  const showYear = year(from) !== year(last) || (today !== undefined && year(from) !== year(today));
  const format = (date: string) => (showYear ? `${year(date)}년 ${formatMonthDay(date)}` : formatMonthDay(date));
  return `${format(from)}~${format(last)}`;
}

export function weekdayLabel(date: string): string {
  return WEEKDAY_LABELS[new Date(toUtcTime(date)).getUTCDay()];
}

export function isWeekend(date: string): boolean {
  const weekday = new Date(toUtcTime(date)).getUTCDay();
  return weekday === 0 || weekday === 6;
}

export type BarPlacement = {
  /** 기간 첫날이 1인 날짜 열 번호. */
  startColumn: number;
  span: number;
  clippedAtStart: boolean;
  clippedAtEnd: boolean;
};

/** [start, end) 막대를 [from, to) 기간에 맞게 자른다. 기간과 겹치지 않으면 null. */
export function placeBar(start: string, end: string, from: string, to: string): BarPlacement | null {
  const visibleStart = start < from ? from : start;
  const visibleEnd = end > to ? to : end;
  if (visibleStart >= visibleEnd) return null;
  return {
    startColumn: daysBetween(from, visibleStart) + 1,
    span: daysBetween(visibleStart, visibleEnd),
    clippedAtStart: start < from,
    clippedAtEnd: end > to,
  };
}

export type RoomBars = {
  assignments: BoardAssignment[];
  roomBlocks: BoardRoomBlock[];
};

export type RoomTypeGroup = {
  roomType: BoardRoomType;
  colorIndex: number;
  rooms: BoardRoom[];
};

export type UnassignedGroup = {
  roomType: BoardRoomType;
  colorIndex: number;
  reservations: UnassignedReservation[];
};

/** 미배정 예약은 풀 수 없는 예약과 나머지로 나눠 담는다. */
export type BoardView = {
  roomTypeGroups: RoomTypeGroup[];
  unassignedGroups: UnassignedGroup[];
  unassignedCount: number;
  unsolvableGroups: UnassignedGroup[];
  unsolvableCount: number;
  unsolvableReasonById: Map<number, UnsolvableReason>;
  barsByRoomId: Map<number, RoomBars>;
};

export const EMPTY_ROOM_BARS: RoomBars = { assignments: [], roomBlocks: [] };

/** 응답을 타입별 묶음과 호실별 막대로 가공한다. roomTypeId가 있으면 그 타입만 남긴다. */
export function buildBoardView(board: Board, roomTypeId: number | null): BoardView {
  const isShown = (id: number) => roomTypeId === null || id === roomTypeId;
  // 필터와 관계없이 같은 타입은 같은 색을 쓰도록 전체 목록에서의 순서로 정한다.
  const colorIndexByRoomTypeId = new Map(board.roomTypes.map((roomType, index) => [roomType.id, index]));
  const shownRoomTypes = board.roomTypes.filter((roomType) => isShown(roomType.id));

  const roomTypeGroups = shownRoomTypes
    .map((roomType) => ({
      roomType,
      colorIndex: colorIndexByRoomTypeId.get(roomType.id)!,
      rooms: board.rooms.filter((room) => room.roomTypeId === roomType.id),
    }))
    .filter((group) => group.rooms.length > 0);

  const unsolvableReasonById = new Map(
    board.unsolvableReservations.map((unsolvable) => [unsolvable.reservationId, unsolvable.reason]),
  );
  const groupByRoomType = (reservations: UnassignedReservation[]) =>
    shownRoomTypes
      .map((roomType) => ({
        roomType,
        colorIndex: colorIndexByRoomTypeId.get(roomType.id)!,
        reservations: reservations.filter((reservation) => reservation.roomTypeId === roomType.id),
      }))
      .filter((group) => group.reservations.length > 0);
  const unassignedGroups = groupByRoomType(
    board.unassignedReservations.filter((reservation) => !unsolvableReasonById.has(reservation.id)),
  );
  const unsolvableGroups = groupByRoomType(
    board.unassignedReservations.filter((reservation) => unsolvableReasonById.has(reservation.id)),
  );
  const countOf = (groups: UnassignedGroup[]) => groups.reduce((count, group) => count + group.reservations.length, 0);

  const barsByRoomId = new Map<number, RoomBars>();
  const barsOf = (roomId: number) => {
    let bars = barsByRoomId.get(roomId);
    if (!bars) {
      bars = { assignments: [], roomBlocks: [] };
      barsByRoomId.set(roomId, bars);
    }
    return bars;
  };
  board.assignments.forEach((assignment) => barsOf(assignment.roomId).assignments.push(assignment));
  board.roomBlocks.forEach((roomBlock) => barsOf(roomBlock.roomId).roomBlocks.push(roomBlock));

  return {
    roomTypeGroups,
    unassignedGroups,
    unassignedCount: countOf(unassignedGroups),
    unsolvableGroups,
    unsolvableCount: countOf(unsolvableGroups),
    unsolvableReasonById,
    barsByRoomId,
  };
}
