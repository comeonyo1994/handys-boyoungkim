import { useCallback, useRef, useState } from "react";
import { ApiError, assignReservation, unassignReservation, type AssignmentResult, type Board } from "@/lib/api";
import {
  applyAssignmentChange,
  applyUnlessNewerShown,
  reconcileLoadedBoard,
  shownAssignmentState,
  type TrackedChange,
} from "@/lib/boardChanges";
import type { DraggedReservation } from "@/lib/dragRules";

/** 다른 운영자가 먼저 바꿔 저장하지 못한 변경. current는 서버가 알려 준 지금 상태다. */
export type AssignmentConflict = {
  reservation: DraggedReservation;
  targetRoomId: number | null;
  current: AssignmentResult | null;
};

/** error는 저장하지 못한 이유, success는 끝난 작업 안내다. */
export type NoticeTone = "error" | "success";

export type NoticeMessage = { id: number; message: string; tone: NoticeTone };

/**
 * 배정 변경을 화면에 먼저 반영하고 저장한다. 성공하면 서버 응답으로 확정하고, 실패하면 되돌린다.
 * updateBoard, reload는 바뀌지 않는 함수여야 돌려주는 함수들도 바뀌지 않는다.
 */
export function useAssignmentChanges(updateBoard: (change: (board: Board) => Board) => void, reload: () => void) {
  const [savingReservationIds, setSavingReservationIds] = useState<ReadonlySet<number>>(() => new Set());
  const [notice, setNotice] = useState<NoticeMessage | null>(null);
  const [conflict, setConflict] = useState<AssignmentConflict | null>(null);
  // 늦게 온 배정표가 이 변경들을 덮지 않도록 예약 ID별로 기억한다. 화면 표시에만 쓴다.
  const pendingChangesRef = useRef(new Map<number, TrackedChange>());
  const confirmedChangesRef = useRef(new Map<number, TrackedChange>());

  const showNotice = useCallback((message: string, tone: NoticeTone = "error") => {
    setNotice((previous) => ({ id: (previous?.id ?? 0) + 1, message, tone }));
  }, []);
  const dismissNotice = useCallback(() => setNotice(null), []);

  /** 새로 받은 배정표를 쓰기 전에 거친다. 서버가 이미 반영한 확정 기록은 지운다. */
  const reconcileBoard = useCallback((loaded: Board): Board => {
    const confirmedChanges = confirmedChangesRef.current;
    const { board, settledReservationIds } = reconcileLoadedBoard(
      loaded,
      confirmedChanges.values(),
      pendingChangesRef.current.values(),
    );
    settledReservationIds.forEach((reservationId) => confirmedChanges.delete(reservationId));
    return board;
  }, []);

  /** targetRoomId가 null이면 배정 해제다. */
  const saveAssignment = useCallback(
    async (reservation: DraggedReservation, targetRoomId: number | null) => {
      const { reservationId, version } = reservation;
      const optimistic = { roomId: targetRoomId, version };
      pendingChangesRef.current.set(reservationId, { reservation, state: optimistic });
      setSavingReservationIds((previous) => new Set(previous).add(reservationId));
      updateBoard((board) => applyAssignmentChange(board, reservation, optimistic));

      try {
        const result =
          targetRoomId === null
            ? await unassignReservation(reservationId, version)
            : await assignReservation(reservationId, targetRoomId, version);
        pendingChangesRef.current.delete(reservationId);
        confirmedChangesRef.current.set(reservationId, { reservation, state: result });
        updateBoard((board) => applyUnlessNewerShown(board, reservation, result));
      } catch (error) {
        pendingChangesRef.current.delete(reservationId);
        const current = error instanceof ApiError ? error.current : null;
        if (current) {
          // 팝업과 배정표가 같은 지금 상태를 보이게 한다. 다시 저장하지는 않는다.
          updateBoard((board) => applyUnlessNewerShown(board, reservation, current));
        } else {
          // 그사이 다른 배정표로 바뀌었으면 먼저 보여 준 상태가 아니므로 건드리지 않는다.
          updateBoard((board) => {
            const shown = shownAssignmentState(board, reservationId);
            const stillOptimistic = shown?.roomId === targetRoomId && shown?.version === version;
            return stillOptimistic
              ? applyAssignmentChange(board, reservation, { roomId: reservation.currentRoomId, version })
              : board;
          });
        }
        if (error instanceof ApiError && error.code === "VERSION_CONFLICT") {
          // 자동으로 합치거나 다시 저장하지 않는다. 운영자가 지금 상태를 보고 다시 고른다(정책서 "동시 수정").
          setConflict({ reservation, targetRoomId, current });
        } else {
          showNotice(error instanceof ApiError ? error.message : "저장하지 못했습니다. 연결을 확인해 주세요.");
          reload();
        }
      } finally {
        setSavingReservationIds((previous) => {
          const next = new Set(previous);
          next.delete(reservationId);
          return next;
        });
      }
    },
    [updateBoard, reload, showNotice],
  );

  const closeConflictAndReload = useCallback(() => {
    setConflict(null);
    reload();
  }, [reload]);

  return {
    savingReservationIds,
    notice,
    showNotice,
    dismissNotice,
    conflict,
    closeConflictAndReload,
    saveAssignment,
    reconcileBoard,
  };
}
