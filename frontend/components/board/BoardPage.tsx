"use client";

import { useEffect, useMemo, useState } from "react";
import { fetchBoard, type Board } from "@/lib/api";
import { addDays, buildBoardView, dateRange, formatPeriod, PERIOD_DAYS } from "@/lib/board";
import BoardGrid from "./BoardGrid";
import Toolbar from "./Toolbar";
import UnassignedList from "./UnassignedList";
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

export default function BoardPage() {
  const [request, setRequest] = useState<BoardRequest>(INITIAL_REQUEST);
  const [result, setResult] = useState<LoadResult>({ request: null, board: null, errorMessage: null, loadedAt: null });
  const [roomTypeId, setRoomTypeId] = useState<number | null>(null);

  useEffect(() => {
    // 늦게 온 이전 응답이 새 응답을 덮지 않도록 기간이 바뀌면 이전 요청을 끊는다.
    const controller = new AbortController();
    fetchBoard(request.from, controller.signal)
      .then((board) => {
        setResult({ request, board, errorMessage: null, loadedAt: new Date().toLocaleTimeString("ko-KR") });
      })
      .catch((error: unknown) => {
        if (controller.signal.aborted) return;
        const reason = error instanceof Error ? error.message : "알 수 없는 오류";
        const target = request.from ? `${formatPeriod(request.from, addDays(request.from, PERIOD_DAYS))}을` : "배정표를";
        setResult((previous) => ({ ...previous, request, errorMessage: `${target} 불러오지 못했습니다: ${reason}` }));
      });
    return () => controller.abort();
  }, [request]);

  const { board } = result;
  const isLoading = result.request !== request;
  const view = useMemo(() => (board ? buildBoardView(board, roomTypeId) : null), [board, roomTypeId]);
  // 실패하면 이전 표가 남으므로 툴바와 이동 기준은 요청한 기간이 아니라 보이는 표의 기간이다.
  const shownFrom = board?.from ?? null;
  const shownTo = board?.to ?? null;
  // 같은 기간을 다시 불러와도 같은 배열을 써야 RoomRow가 다시 그려지지 않는다.
  const dates = useMemo(() => (shownFrom && shownTo ? dateRange(shownFrom, shownTo) : []), [shownFrom, shownTo]);

  const moveDays = (days: number) => {
    if (shownFrom) setRequest((previous) => ({ ...previous, from: addDays(shownFrom, days) }));
  };
  const selectDate = (date: string) => setRequest((previous) => ({ ...previous, from: date }));
  const refresh = () => setRequest((previous) => ({ ...previous, refreshCount: previous.refreshCount + 1 }));

  return (
    <div className={styles.page}>
      <Toolbar
        from={shownFrom}
        to={shownTo}
        roomTypes={board?.roomTypes ?? []}
        roomTypeId={roomTypeId}
        isLoading={isLoading}
        loadedAt={result.loadedAt}
        errorMessage={result.errorMessage}
        onMoveDays={moveDays}
        onSelectDate={selectDate}
        onChangeRoomType={setRoomTypeId}
        onRefresh={refresh}
      />
      {board && view ? (
        <div className={styles.body}>
          <UnassignedList groups={view.unassignedGroups} count={view.unassignedCount} />
          <BoardGrid board={board} view={view} dates={dates} />
        </div>
      ) : (
        <p className={styles.placeholder}>{result.errorMessage ?? "배정표를 불러오는 중입니다."}</p>
      )}
    </div>
  );
}
