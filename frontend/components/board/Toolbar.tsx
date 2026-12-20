import { useRef, useState } from "react";
import type { BoardRoomType } from "@/lib/api";
import { formatPeriod, PERIOD_DAYS } from "@/lib/board";
import styles from "./Toolbar.module.css";

/** from, to는 지금 보이는 표의 기간이다. 불러오는 중이거나 실패한 기간이 아니다. */
type ToolbarProps = {
  from: string | null;
  to: string | null;
  /** 호텔 시간의 오늘. 기간 표시에 연도를 붙일지 정한다. */
  today: string | null;
  roomTypes: BoardRoomType[];
  roomTypeId: number | null;
  isLoading: boolean;
  loadedAt: string | null;
  errorMessage: string | null;
  onMoveDays: (days: number) => void;
  onSelectDate: (date: string) => void;
  onChangeRoomType: (roomTypeId: number | null) => void;
  onRefresh: () => void;
  onOpenReassignment: () => void;
};

export default function Toolbar({
  from,
  to,
  today,
  roomTypes,
  roomTypeId,
  isLoading,
  loadedAt,
  errorMessage,
  onMoveDays,
  onSelectDate,
  onChangeRoomType,
  onRefresh,
  onOpenReassignment,
}: ToolbarProps) {
  return (
    <header className={styles.toolbar}>
      <div className={styles.period}>
        <button type="button" onClick={() => onMoveDays(-PERIOD_DAYS)} disabled={!from} aria-label="이전 2주">
          ‹
        </button>
        <span className={styles.periodLabel}>
          {from && to ? formatPeriod(from, to, today ?? undefined) : "-"}
        </span>
        <button type="button" onClick={() => onMoveDays(PERIOD_DAYS)} disabled={!from} aria-label="다음 2주">
          ›
        </button>
        <StartDateInput
          from={from}
          isLoading={isLoading}
          errorMessage={errorMessage}
          onSelectDate={onSelectDate}
        />
      </div>

      <label className={styles.filter}>
        객실 타입
        <select
          value={roomTypeId ?? ""}
          onChange={(event) => onChangeRoomType(event.target.value ? Number(event.target.value) : null)}
        >
          <option value="">전체</option>
          {roomTypes.map((roomType) => (
            <option key={roomType.id} value={roomType.id}>
              {roomType.name}
            </option>
          ))}
        </select>
      </label>

      <button type="button" onClick={onOpenReassignment} disabled={!from}>
        다시 배정 제안
      </button>

      <div className={styles.status}>
        {errorMessage && <span className={styles.error}>{errorMessage}</span>}
        <span className={styles.loadedAt}>{isLoading ? "불러오는 중…" : loadedAt && `${loadedAt} 갱신`}</span>
        <button type="button" onClick={onRefresh} disabled={isLoading}>
          새로고침
        </button>
      </div>
    </header>
  );
}

// 연도가 0으로 시작하면 아직 입력 중인 값이다(예: "2" → 0002-12-20).
const COMPLETE_DATE = /^[1-9]\d{3}-\d{2}-\d{2}$/;

type StartDateInputProps = {
  from: string | null;
  isLoading: boolean;
  errorMessage: string | null;
  onSelectDate: (date: string) => void;
};

/**
 * 키보드로 치는 중에는 반영하지 않고 Enter나 포커스를 떠날 때 반영한다. 달력에서 고르면 바로 반영한다.
 * 표의 기간이 바뀌면 입력 칸을 새 기간으로 맞춘다. 다시 만들지 않으므로 포커스가 유지된다.
 */
function StartDateInput({ from, isLoading, errorMessage, onSelectDate }: StartDateInputProps) {
  const [draft, setDraft] = useState(from ?? "");
  // 보낸 날짜. Enter 뒤 포커스를 떠날 때 같은 날짜를 또 보내지 않게 한다. 표의 기간이 바뀌면 지운다.
  const [sentDate, setSentDate] = useState<string | null>(null);
  const [previousFrom, setPreviousFrom] = useState(from);
  const [previousIsLoading, setPreviousIsLoading] = useState(isLoading);
  if (from !== previousFrom) {
    setPreviousFrom(from);
    setDraft(from ?? "");
    setSentDate(null);
  }
  if (isLoading !== previousIsLoading) {
    setPreviousIsLoading(isLoading);
    // 보낸 날짜를 불러오지 못해 표가 그대로면, 입력 칸도 표의 기간으로 되돌리고 다시 보낼 수 있게 한다.
    if (!isLoading && errorMessage && from === previousFrom && sentDate !== null) {
      setDraft(from ?? "");
      setSentDate(null);
    }
  }
  // 키 입력 뒤의 change는 입력 중이고, 그 밖(달력 선택)의 change는 고른 것이다.
  const typingRef = useRef(false);

  const commit = (date: string) => {
    if (!COMPLETE_DATE.test(date)) {
      // 반영하지 않을 값이면 지금 표의 기간으로 되돌린다.
      setDraft(from ?? "");
      return;
    }
    if (date === from || date === sentDate) return;
    setSentDate(date);
    onSelectDate(date);
  };

  return (
    <input
      type="date"
      aria-label="시작 날짜"
      value={draft}
      onPointerDown={() => {
        typingRef.current = false;
      }}
      onKeyDown={(event) => {
        if (event.key === "Enter") commit(draft);
        else typingRef.current = true;
      }}
      onChange={(event) => {
        setDraft(event.target.value);
        if (!typingRef.current) commit(event.target.value);
        typingRef.current = false;
      }}
      onBlur={() => commit(draft)}
    />
  );
}
