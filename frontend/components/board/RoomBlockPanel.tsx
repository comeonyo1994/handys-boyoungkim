import { useEffect, useRef, useState, type FormEvent } from "react";
import {
  ApiError,
  createRoomBlock,
  releaseRoomBlock,
  type BoardRoom,
  type BoardRoomBlock,
  type CreateRoomBlockResult,
} from "@/lib/api";
import { addDays, formatPeriod, nightCount } from "@/lib/board";
import styles from "./RoomBlockPanel.module.css";

/** 호실 번호를 누르면 등록, 판매 중지 막대를 누르면 확인과 해제다. */
export type RoomBlockTarget = { kind: "create"; room: BoardRoom } | { kind: "detail"; roomBlock: BoardRoomBlock };

type RoomBlockPanelProps = {
  target: RoomBlockTarget;
  roomNumber: string;
  today: string;
  onCreated: (result: CreateRoomBlockResult) => void;
  onReleased: (roomBlock: BoardRoomBlock) => void;
  /** 다른 운영자의 변경과 부딪혔을 때 최신 배정표를 다시 불러온다. */
  onConflict: () => void;
  onClose: () => void;
};

/** 판매 중지 등록과 해제를 하는 비모달 패널. 배정표를 보면서 쓸 수 있게 오른쪽에 띄운다. 오류는 패널 안에 보여 준다. */
export default function RoomBlockPanel({
  target,
  roomNumber,
  today,
  onCreated,
  onReleased,
  onConflict,
  onClose,
}: RoomBlockPanelProps) {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const [startDate, setStartDate] = useState(today);
  const [endDate, setEndDate] = useState(addDays(today, 1));
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  useEffect(() => {
    const dialog = dialogRef.current;
    if (dialog && !dialog.open) dialog.show();
  }, []);

  const run = async (action: () => Promise<void>) => {
    setBusy(true);
    setErrorMessage(null);
    try {
      await action();
    } catch (error) {
      setErrorMessage(error instanceof ApiError ? error.message : "처리하지 못했습니다. 연결을 확인해 주세요.");
      if (error instanceof ApiError && error.status === 409) onConflict();
      setBusy(false);
    }
  };

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (target.kind !== "create") return;
    void run(async () => onCreated(await createRoomBlock(target.room.id, startDate, endDate, reason.trim())));
  };

  const release = () => {
    if (target.kind !== "detail") return;
    void run(async () => {
      await releaseRoomBlock(target.roomBlock.id);
      onReleased(target.roomBlock);
    });
  };

  return (
    <dialog
      ref={dialogRef}
      className={styles.dialog}
      aria-labelledby="room-block-panel-title"
      onCancel={(event) => {
        event.preventDefault();
        if (!busy) onClose();
      }}
    >
      <div className={styles.header}>
        <h2 id="room-block-panel-title" className={styles.title}>
          {roomNumber}호 판매 중지
        </h2>
        <button type="button" className={styles.close} onClick={onClose} disabled={busy} aria-label="닫기">
          ×
        </button>
      </div>

      {target.kind === "create" ? (
        <form className={styles.form} onSubmit={submit}>
          <label className={styles.field}>
            시작일
            <input type="date" value={startDate} min={today} required onChange={(e) => setStartDate(e.target.value)} />
          </label>
          <label className={styles.field}>
            종료일 (이날은 막지 않음)
            <input
              type="date"
              value={endDate}
              min={addDays(startDate, 1)}
              required
              onChange={(e) => setEndDate(e.target.value)}
            />
          </label>
          <label className={styles.field}>
            사유
            <input
              type="text"
              value={reason}
              maxLength={200}
              required
              placeholder="고장, 공사 등"
              onChange={(e) => setReason(e.target.value)}
            />
          </label>
          <p className={styles.hint}>그 기간에 배정된 예약은 풀려서 미배정 목록으로 갑니다.</p>
          {errorMessage && <p className={styles.error} role="alert">{errorMessage}</p>}
          <div className={styles.actions}>
            <button type="submit" className={styles.primary} disabled={busy}>
              {busy ? "등록 중…" : "등록"}
            </button>
          </div>
        </form>
      ) : (
        <RoomBlockDetail
          roomBlock={target.roomBlock}
          today={today}
          busy={busy}
          errorMessage={errorMessage}
          onRelease={release}
        />
      )}
    </dialog>
  );
}

type RoomBlockDetailProps = {
  roomBlock: BoardRoomBlock;
  today: string;
  busy: boolean;
  errorMessage: string | null;
  onRelease: () => void;
};

function RoomBlockDetail({ roomBlock, today, busy, errorMessage, onRelease }: RoomBlockDetailProps) {
  const ended = roomBlock.endDate <= today;
  const started = roomBlock.startDate < today;

  return (
    <div className={styles.form}>
      <dl className={styles.detail}>
        <dt>기간</dt>
        <dd>
          {formatPeriod(roomBlock.startDate, roomBlock.endDate, today)} ({nightCount(roomBlock.startDate, roomBlock.endDate)}박)
        </dd>
        <dt>사유</dt>
        <dd>{roomBlock.reason}</dd>
      </dl>
      <p className={styles.hint}>
        {ended
          ? "이미 끝난 판매 중지는 해제할 수 없습니다."
          : started
            ? "이미 시작했으므로 오늘부터 풉니다. 지난 날짜는 그대로 남습니다."
            : "해제해도 이때 풀렸던 예약은 원래 호실로 돌아가지 않습니다."}
      </p>
      {errorMessage && <p className={styles.error} role="alert">{errorMessage}</p>}
      <div className={styles.actions}>
        <button type="button" className={styles.primary} onClick={onRelease} disabled={busy || ended}>
          {busy ? "해제 중…" : started ? "오늘부터 해제" : "해제"}
        </button>
      </div>
    </div>
  );
}
