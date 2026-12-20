import { useEffect, useRef } from "react";
import styles from "./ConflictDialog.module.css";

type ConflictDialogProps = {
  guestName: string;
  originalRoomLabel: string;
  targetRoomLabel: string;
  currentRoomLabel: string;
  onReselect: () => void;
};

/** 내가 바꾸려던 내용과 지금 상태를 나란히 보여 준다. 닫으면 배정표를 다시 불러와 그 상태에서 다시 고른다. */
export default function ConflictDialog({
  guestName,
  originalRoomLabel,
  targetRoomLabel,
  currentRoomLabel,
  onReselect,
}: ConflictDialogProps) {
  const dialogRef = useRef<HTMLDialogElement>(null);

  useEffect(() => {
    const dialog = dialogRef.current;
    if (dialog && !dialog.open) dialog.showModal();
  }, []);

  return (
    <dialog
      ref={dialogRef}
      className={styles.dialog}
      aria-labelledby="conflict-dialog-title"
      aria-describedby="conflict-dialog-description"
      onCancel={(event) => {
        // Esc로 닫아도 같은 동작을 해야 지난 배정표로 다시 끄는 일이 없다.
        event.preventDefault();
        onReselect();
      }}
    >
      <h2 id="conflict-dialog-title" className={styles.title}>
        다른 운영자가 먼저 바꿨습니다
      </h2>
      <p id="conflict-dialog-description" className={styles.description}>{guestName} 손님의 배정이 그사이 바뀌어 내 변경은 저장하지 않았습니다.</p>
      <div className={styles.comparison}>
        <section className={styles.column}>
          <h3>내가 바꾸려던 내용</h3>
          <p>
            {originalRoomLabel} → <strong>{targetRoomLabel}</strong>
          </p>
        </section>
        <section className={styles.column}>
          <h3>지금 상태</h3>
          <p>
            <strong>{currentRoomLabel}</strong>
          </p>
        </section>
      </div>
      <div className={styles.actions}>
        <button type="button" className={styles.primary} onClick={onReselect} autoFocus>
          지금 상태로 다시 고르기
        </button>
      </div>
    </dialog>
  );
}
