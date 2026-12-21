"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import {
  fetchBoard,
  type Board,
  type BoardRoom,
  type BoardRoomBlock,
  type CreateRoomBlockResult,
  type ReassignmentPlan,
} from "@/lib/api";
import { addDays, buildBoardView, dateRange, EMPTY_ROOM_BARS, formatPeriod, PERIOD_DAYS } from "@/lib/board";
import { checkDrop, type DraggedReservation, type DropCheck } from "@/lib/dragRules";
import BoardGrid from "./BoardGrid";
import ConflictDialog from "./ConflictDialog";
import Notice from "./Notice";
import ReassignmentDialog from "./ReassignmentDialog";
import RoomBlockPanel, { type RoomBlockTarget } from "./RoomBlockPanel";
import Toolbar from "./Toolbar";
import UnassignedList from "./UnassignedList";
import { useAssignmentChanges } from "./useAssignmentChanges";
import styles from "./BoardPage.module.css";

/** from이 null이면 서버 기본값(오늘부터 14일)을 받는다. refreshCount는 같은 기간을 다시 부를 때 올린다. */
type BoardRequest = { from: string | null; refreshCount: number };

type LoadResult = {
  request: BoardRequest | null;
  board: Board | null;
  errorMessage: string | null;
  loadedAt: string | null;
};

const INITIAL_REQUEST: BoardRequest = { from: null, refreshCount: 0 };
const NO_RESERVATION_IDS: ReadonlySet<number> = new Set();

export default function BoardPage() {
  const [request, setRequest] = useState<BoardRequest>(INITIAL_REQUEST);
  const [result, setResult] = useState<LoadResult>({ request: null, board: null, errorMessage: null, loadedAt: null });
  const [roomTypeId, setRoomTypeId] = useState<number | null>(null);
  const [dragging, setDragging] = useState<DraggedReservation | null>(null);
  // 놓기 처리에서 바로 읽으려고 상태와 같이 둔다. 콜백을 바꾸지 않아야 RoomRow가 다시 그려지지 않는다.
  const draggingRef = useRef<DraggedReservation | null>(null);
  const [reassignmentOpen, setReassignmentOpen] = useState(false);
  const [reassignmentPlan, setReassignmentPlan] = useState<ReassignmentPlan | null>(null);
  const [roomBlockTarget, setRoomBlockTarget] = useState<RoomBlockTarget | null>(null);
  // 판매 중지로 배정이 풀린 예약. 다른 작업을 시작할 때까지 미배정 목록에서 강조한다(screens.md "판매 중지").
  const [releasedReservationIds, setReleasedReservationIds] = useState<ReadonlySet<number>>(NO_RESERVATION_IDS);

  const updateBoard = useCallback((change: (board: Board) => Board) => {
    setResult((previous) => (previous.board ? { ...previous, board: change(previous.board) } : previous));
  }, []);
  const refresh = useCallback(() => {
    setRequest((previous) => ({ ...previous, refreshCount: previous.refreshCount + 1 }));
  }, []);
  const {
    savingReservationIds,
    notice,
    showNotice,
    dismissNotice,
    conflict,
    closeConflictAndReload,
    saveAssignment,
    reconcileBoard,
  } = useAssignmentChanges(updateBoard, refresh);

  // 끄는 중에 도착한 배정표. 놓은 뒤에 반영한다(screens.md "다른 운영자의 변경").
  const deferredLoadRef = useRef<LoadResult | null>(null);
  const showLoadedBoard = useCallback(
    (loaded: LoadResult) => setResult({ ...loaded, board: loaded.board && reconcileBoard(loaded.board) }),
    [reconcileBoard],
  );

  useEffect(() => {
    deferredLoadRef.current = null;
    // 늦게 온 이전 응답이 새 응답을 덮지 않도록 기간이 바뀌면 이전 요청을 끊는다.
    const controller = new AbortController();
    fetchBoard(request.from, controller.signal)
      .then((board) => {
        const loaded = { request, board, errorMessage: null, loadedAt: new Date().toLocaleTimeString("ko-KR") };
        // 끄는 중에 표를 바꾸면 끌던 요소가 사라져 dragend가 오지 않을 수 있다.
        if (draggingRef.current) deferredLoadRef.current = loaded;
        else showLoadedBoard(loaded);
      })
      .catch((error: unknown) => {
        if (controller.signal.aborted) return;
        const reason = error instanceof Error ? error.message : "알 수 없는 오류";
        const target = request.from ? `${formatPeriod(request.from, addDays(request.from, PERIOD_DAYS))}을` : "배정표를";
        setResult((previous) => ({ ...previous, request, errorMessage: `${target} 불러오지 못했습니다: ${reason}` }));
      });
    return () => controller.abort();
  }, [request, showLoadedBoard]);

  const { board } = result;
  const isLoading = result.request !== request;
  const view = useMemo(() => (board ? buildBoardView(board, roomTypeId) : null), [board, roomTypeId]);
  // 실패하면 이전 표가 남으므로 툴바와 이동 기준은 요청한 기간이 아니라 보이는 표의 기간이다.
  const shownFrom = board?.from ?? null;
  const shownTo = board?.to ?? null;
  // 같은 기간을 다시 불러와도 같은 배열을 써야 RoomRow가 다시 그려지지 않는다.
  const dates = useMemo(() => (shownFrom && shownTo ? dateRange(shownFrom, shownTo) : []), [shownFrom, shownTo]);

  // 끌기를 시작할 때 모든 호실을 한 번 판단한다. 끄는 동안에는 같은 객체라 줄이 다시 그려지지 않는다.
  const dropChecks = useMemo(() => {
    if (!dragging || !board || !view) return null;
    return new Map<number, DropCheck>(
      board.rooms.map((room) => [room.id, checkDrop(dragging, room, view.barsByRoomId.get(room.id) ?? EMPTY_ROOM_BARS)]),
    );
  }, [dragging, board, view]);

  const startDrag = useCallback((reservation: DraggedReservation) => {
    draggingRef.current = reservation;
    setDragging(reservation);
  }, []);
  const endDrag = useCallback(() => {
    draggingRef.current = null;
    setDragging(null);
    const deferredLoad = deferredLoadRef.current;
    if (deferredLoad) {
      deferredLoadRef.current = null;
      showLoadedBoard(deferredLoad);
    }
  }, [showLoadedBoard]);
  // 놓은 뒤 막대가 다른 줄로 옮겨지면 원래 요소의 dragend가 오지 않으므로 놓을 때 끌기를 끝낸다.
  const dropOnRoom = useCallback(
    (roomId: number, dropCheck: DropCheck) => {
      const reservation = draggingRef.current;
      endDrag();
      if (!reservation) return;
      if (dropCheck.status === "blocked") showNotice(dropCheck.reason);
      else if (dropCheck.status === "allowed") void saveAssignment(reservation, roomId);
    },
    [endDrag, showNotice, saveAssignment],
  );
  const dropUnassign = useCallback(() => {
    const reservation = draggingRef.current;
    endDrag();
    if (reservation && reservation.currentRoomId !== null) void saveAssignment(reservation, null);
  }, [endDrag, saveAssignment]);

  // 다시 배정 팝업이 열려 있는 동안 옮길 막대와 새로 배정될 카드를 강조한다.
  const highlightedReservationIds = useMemo(
    () =>
      reassignmentOpen && reassignmentPlan
        ? new Set(reassignmentPlan.moves.map((move) => move.reservationId))
        : releasedReservationIds,
    [reassignmentOpen, reassignmentPlan, releasedReservationIds],
  );
  const closeReassignment = useCallback(() => {
    setReassignmentOpen(false);
    setReassignmentPlan(null);
  }, []);
  const finishReassignment = useCallback(
    (movedCount: number) => {
      closeReassignment();
      showNotice(`${movedCount}건 옮겼습니다.`, "success");
      refresh();
    },
    [closeReassignment, showNotice, refresh],
  );

  // 다시 배정 팝업과 같은 자리에 뜨므로 하나만 연다.
  const openRoomBlockPanel = useCallback(
    (target: RoomBlockTarget) => {
      closeReassignment();
      setReleasedReservationIds(NO_RESERVATION_IDS);
      setRoomBlockTarget(target);
    },
    [closeReassignment],
  );
  const selectRoom = useCallback((room: BoardRoom) => openRoomBlockPanel({ kind: "create", room }), [openRoomBlockPanel]);
  const selectRoomBlock = useCallback(
    (roomBlock: BoardRoomBlock) => openRoomBlockPanel({ kind: "detail", roomBlock }),
    [openRoomBlockPanel],
  );
  const closeRoomBlockPanel = useCallback(() => setRoomBlockTarget(null), []);
  const finishRoomBlockCreate = useCallback(
    ({ releasedReservations }: CreateRoomBlockResult) => {
      setRoomBlockTarget(null);
      setReleasedReservationIds(new Set(releasedReservations.map((reservation) => reservation.reservationId)));
      const released =
        releasedReservations.length === 0
          ? "배정이 풀린 예약은 없습니다."
          : `배정이 풀린 예약 ${releasedReservations.length}건: ${releasedReservations.map((r) => r.guestName).join(", ")}`;
      showNotice(`판매 중지를 등록했습니다. ${released}`, "success");
      refresh();
    },
    [showNotice, refresh],
  );
  const finishRoomBlockRelease = useCallback(() => {
    setRoomBlockTarget(null);
    showNotice("판매 중지를 해제했습니다.", "success");
    refresh();
  }, [showNotice, refresh]);

  const moveDays = (days: number) => {
    if (shownFrom) setRequest((previous) => ({ ...previous, from: addDays(shownFrom, days) }));
  };
  const selectDate = (date: string) => setRequest((previous) => ({ ...previous, from: date }));

  const roomNumber = (roomId: number) => board?.rooms.find((room) => room.id === roomId)?.number ?? String(roomId);
  const roomLabel = (roomId: number | null) => (roomId === null ? "미배정" : `${roomNumber(roomId)}호`);

  return (
    <div className={styles.page}>
      <Toolbar
        from={shownFrom}
        to={shownTo}
        today={board?.today ?? null}
        roomTypes={board?.roomTypes ?? []}
        roomTypeId={roomTypeId}
        isLoading={isLoading}
        loadedAt={result.loadedAt}
        errorMessage={result.errorMessage}
        onMoveDays={moveDays}
        onSelectDate={selectDate}
        onChangeRoomType={setRoomTypeId}
        onRefresh={refresh}
        onOpenReassignment={() => {
          setRoomBlockTarget(null);
          setReleasedReservationIds(NO_RESERVATION_IDS);
          setReassignmentOpen(true);
        }}
      />
      {notice && <Notice key={notice.id} message={notice.message} tone={notice.tone} onClose={dismissNotice} />}
      {reassignmentOpen && board && board.roomTypes.length > 0 && (
        <ReassignmentDialog
          roomTypes={board.roomTypes}
          initialRoomTypeId={roomTypeId ?? board.roomTypes[0].id}
          from={board.from}
          to={board.to}
          today={board.today}
          rooms={board.rooms}
          onPlanChange={setReassignmentPlan}
          onApplied={finishReassignment}
          onOutdated={refresh}
          onError={showNotice}
          onClose={closeReassignment}
        />
      )}
      {roomBlockTarget && board && (
        <RoomBlockPanel
          key={roomBlockTarget.kind === "create" ? `room-${roomBlockTarget.room.id}` : `block-${roomBlockTarget.roomBlock.id}`}
          target={roomBlockTarget}
          roomNumber={roomNumber(
            roomBlockTarget.kind === "create" ? roomBlockTarget.room.id : roomBlockTarget.roomBlock.roomId,
          )}
          today={board.today}
          onCreated={finishRoomBlockCreate}
          onReleased={finishRoomBlockRelease}
          onConflict={refresh}
          onClose={closeRoomBlockPanel}
        />
      )}
      {conflict && (
        <ConflictDialog
          guestName={conflict.reservation.guestName}
          originalRoomLabel={roomLabel(conflict.reservation.currentRoomId)}
          targetRoomLabel={roomLabel(conflict.targetRoomId)}
          currentRoomLabel={conflict.current ? roomLabel(conflict.current.roomId) : "알 수 없음"}
          onReselect={closeConflictAndReload}
        />
      )}
      {board && view ? (
        <div className={styles.body}>
          <UnassignedList
            groups={view.unassignedGroups}
            count={view.unassignedCount}
            unsolvableGroups={view.unsolvableGroups}
            unsolvableCount={view.unsolvableCount}
            unsolvableReasonById={view.unsolvableReasonById}
            today={board.today}
            savingReservationIds={savingReservationIds}
            highlightedReservationIds={highlightedReservationIds}
            acceptsUnassignDrop={dragging !== null && dragging.currentRoomId !== null}
            onDragStartReservation={startDrag}
            onDragEnd={endDrag}
            onDropUnassign={dropUnassign}
          />
          <BoardGrid
            board={board}
            view={view}
            dates={dates}
            dropChecks={dropChecks}
            savingReservationIds={savingReservationIds}
            highlightedReservationIds={highlightedReservationIds}
            onDragStartReservation={startDrag}
            onDragEnd={endDrag}
            onDropOnRoom={dropOnRoom}
            onSelectRoom={selectRoom}
            onSelectRoomBlock={selectRoomBlock}
          />
        </div>
      ) : (
        <p className={styles.placeholder}>{result.errorMessage ?? "배정표를 불러오는 중입니다."}</p>
      )}
    </div>
  );
}
