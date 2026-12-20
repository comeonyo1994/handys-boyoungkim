import { useEffect, useRef, useState } from "react";
import {
  ApiError,
  applyReassignment,
  fetchReassignmentPlan,
  type BoardRoom,
  type BoardRoomType,
  type ReassignmentPlan,
} from "@/lib/api";
import { formatMonthDay, formatPeriod, nightCount, UNSOLVABLE_REASON_LABELS } from "@/lib/board";
import styles from "./ReassignmentDialog.module.css";

type ReassignmentDialogProps = {
  roomTypes: BoardRoomType[];
  initialRoomTypeId: number;
  /** 지금 배정표의 기간. 계산 버튼을 누를 때의 값을 쓴다. */
  from: string;
  to: string;
  today: string;
  rooms: BoardRoom[];
  /** 배정표에서 옮길 막대를 강조하는 데 쓴다. 안이 없어지면 null. */
  onPlanChange: (plan: ReassignmentPlan | null) => void;
  onApplied: (movedCount: number) => void;
  /** 적용하지 못한 안은 버리므로 배정표도 다시 불러온다. */
  onOutdated: () => void;
  onError: (message: string) => void;
  onClose: () => void;
};

type Status = "idle" | "calculating" | "applying";

/**
 * 다시 배정 안을 계산하고 적용하는 비모달 팝업. 배정표를 보면서 확인할 수 있게 오른쪽에 띄운다.
 * 적용하면 서버가 전부 반영하거나 전혀 반영하지 않는다. 화면은 그 뒤 배정표를 새로 불러온다.
 */
export default function ReassignmentDialog({
  roomTypes,
  initialRoomTypeId,
  from,
  to,
  today,
  rooms,
  onPlanChange,
  onApplied,
  onOutdated,
  onError,
  onClose,
}: ReassignmentDialogProps) {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const [roomTypeId, setRoomTypeId] = useState(initialRoomTypeId);
  const [plan, setPlan] = useState<ReassignmentPlan | null>(null);
  const [status, setStatus] = useState<Status>("idle");
  // 적용하지 못해 다시 계산해야 할 때의 안내 문구.
  const [recalculateMessage, setRecalculateMessage] = useState<string | null>(null);

  useEffect(() => {
    const dialog = dialogRef.current;
    if (dialog && !dialog.open) dialog.show();
  }, []);

  const changePlan = (next: ReassignmentPlan | null) => {
    setPlan(next);
    onPlanChange(next);
  };

  const calculate = async () => {
    setStatus("calculating");
    setRecalculateMessage(null);
    changePlan(null);
    try {
      changePlan(await fetchReassignmentPlan(roomTypeId, from, to));
    } catch (error) {
      onError(error instanceof ApiError ? error.message : "다시 배정 안을 계산하지 못했습니다. 연결을 확인해 주세요.");
    } finally {
      setStatus("idle");
    }
  };

  const apply = async () => {
    if (!plan) return;
    setStatus("applying");
    try {
      const results = await applyReassignment(plan);
      onApplied(results.length);
    } catch (error) {
      // 정책서 "다시 배정": 안을 본 뒤 관련 예약이 바뀌었으면 적용하지 않고 다시 계산한다.
      // 다른 오류도 안이 지금 상태와 맞지 않는 것이라 같은 흐름으로 처리한다.
      if (error instanceof ApiError && error.code === "PLAN_OUTDATED") {
        setRecalculateMessage(error.message);
      } else {
        const reason = error instanceof ApiError ? error.message : "적용하지 못했습니다. 연결을 확인해 주세요.";
        onError(reason);
        setRecalculateMessage(`${reason} 다시 계산해 주세요.`);
      }
      changePlan(null);
      onOutdated();
      setStatus("idle");
    }
  };

  const roomLabel = (roomId: number | null) => {
    if (roomId === null) return "미배정";
    const room = rooms.find((candidate) => candidate.id === roomId);
    return room ? `${room.number}호` : `호실 ${roomId}`;
  };
  const stayLabel = (checkIn: string, checkOut: string) =>
    `${formatMonthDay(checkIn)}~${formatMonthDay(checkOut)} (${nightCount(checkIn, checkOut)}박)`;
  const busy = status !== "idle";

  return (
    <dialog
      ref={dialogRef}
      className={styles.dialog}
      aria-labelledby="reassignment-dialog-title"
      onCancel={(event) => {
        event.preventDefault();
        if (!busy) onClose();
      }}
    >
      <div className={styles.header}>
        <h2 id="reassignment-dialog-title" className={styles.title}>
          다시 배정 제안
        </h2>
        <button type="button" className={styles.close} onClick={onClose} disabled={busy} aria-label="닫기">
          ×
        </button>
      </div>

      <div className={styles.controls}>
        <label className={styles.field}>
          객실 타입
          <select
            value={roomTypeId}
            disabled={busy}
            onChange={(event) => {
              setRoomTypeId(Number(event.target.value));
              setRecalculateMessage(null);
              changePlan(null);
            }}
          >
            {roomTypes.map((roomType) => (
              <option key={roomType.id} value={roomType.id}>
                {roomType.name}
              </option>
            ))}
          </select>
        </label>
        <span className={styles.period}>기간 {formatPeriod(from, to, today)}</span>
        <button type="button" onClick={() => void calculate()} disabled={busy}>
          {status === "calculating" ? "계산 중…" : "계산"}
        </button>
      </div>

      {recalculateMessage && (
        <div className={styles.outdated} role="alert">
          <p>{recalculateMessage}</p>
          <button type="button" onClick={() => void calculate()} disabled={busy}>
            다시 계산
          </button>
        </div>
      )}

      {plan && (
        <div className={styles.result}>
          <p className={styles.resultPeriod}>
            {roomTypes.find((roomType) => roomType.id === plan.roomTypeId)?.name} ·{" "}
            {formatPeriod(plan.from, plan.to, today)} 기준
          </p>

          <section>
            <h3 className={styles.sectionTitle}>옮길 예약 {plan.moves.length}</h3>
            {plan.moves.length === 0 ? (
              <p className={styles.empty}>옮길 예약이 없습니다.</p>
            ) : (
              <table className={styles.table}>
                <thead>
                  <tr>
                    <th>손님</th>
                    <th>날짜</th>
                    <th>호실</th>
                  </tr>
                </thead>
                <tbody>
                  {plan.moves.map((move) => (
                    <tr key={move.reservationId}>
                      <td>{move.guestName}</td>
                      <td>{stayLabel(move.checkIn, move.checkOut)}</td>
                      <td>
                        {roomLabel(move.fromRoomId)} → <strong>{roomLabel(move.toRoomId)}</strong>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </section>

          <section>
            <h3 className={styles.sectionTitle}>풀 수 없는 예약 {plan.unsolvableReservations.length}</h3>
            {plan.unsolvableReservations.length === 0 ? (
              <p className={styles.empty}>모든 예약을 넣을 수 있습니다.</p>
            ) : (
              <ul className={styles.unsolvableList}>
                {plan.unsolvableReservations.map((unsolvable) => (
                  <li key={unsolvable.reservationId}>
                    {unsolvable.guestName} · {stayLabel(unsolvable.checkIn, unsolvable.checkOut)} ·{" "}
                    <span className={styles.reason}>{UNSOLVABLE_REASON_LABELS[unsolvable.reason]}</span>
                  </li>
                ))}
              </ul>
            )}
          </section>

          <div className={styles.actions}>
            <button
              type="button"
              className={styles.primary}
              onClick={() => void apply()}
              disabled={busy || plan.moves.length === 0}
            >
              {status === "applying" ? "적용 중…" : "적용"}
            </button>
          </div>
        </div>
      )}
    </dialog>
  );
}
