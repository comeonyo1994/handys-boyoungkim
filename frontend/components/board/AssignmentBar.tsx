import type { CSSProperties, DragEvent } from "react";
import type { BoardAssignment } from "@/lib/api";
import { nightCount, type BarPlacement } from "@/lib/board";
import type { RoomTypeColor } from "./roomTypeColors";
import styles from "./Bar.module.css";

type AssignmentBarProps = {
  assignment: BoardAssignment;
  placement: BarPlacement;
  color: RoomTypeColor;
  saving: boolean;
  /** 다시 배정 팝업에서 옮길 막대. */
  highlighted: boolean;
  /** 끌 수 없는 이유. null이면 끌 수 있다. */
  dragBlockReason: string | null;
  onDragStart: (assignment: BoardAssignment) => void;
  onDragEnd: () => void;
};

export default function AssignmentBar({
  assignment,
  placement,
  color,
  saving,
  highlighted,
  dragBlockReason,
  onDragStart,
  onDragEnd,
}: AssignmentBarProps) {
  const nights = nightCount(assignment.checkIn, assignment.checkOut);
  const checkedIn = assignment.status === "CHECKED_IN";
  const requested = assignment.requestedRoomId !== null;

  const classNames = [styles.bar, checkedIn ? styles.checkedIn : styles.confirmed];
  if (placement.clippedAtStart) classNames.push(styles.clippedAtStart);
  if (placement.clippedAtEnd) classNames.push(styles.clippedAtEnd);
  classNames.push(dragBlockReason === null ? styles.draggable : styles.notDraggable);
  if (saving) classNames.push(styles.saving);
  if (highlighted) classNames.push(styles.highlighted);

  const details = [
    `${assignment.guestName} · ${nights}박`,
    `${assignment.checkIn} ~ ${assignment.checkOut}`,
    checkedIn ? "체크인 완료 (고정)" : "체크인 전",
    requested ? "손님 요청 호실 (고정)" : null,
    dragBlockReason && `끌 수 없음: ${dragBlockReason}`,
  ];

  const startDrag = (event: DragEvent) => {
    event.dataTransfer.effectAllowed = "move";
    // 일부 브라우저는 데이터가 없으면 끌기를 시작하지 않는다.
    event.dataTransfer.setData("text/plain", assignment.guestName);
    onDragStart(assignment);
  };

  return (
    <div
      className={classNames.join(" ")}
      style={
        {
          gridColumn: `${placement.startColumn + 1} / span ${placement.span}`,
          "--bar-light": color.light,
          "--bar-strong": color.strong,
          "--bar-text": color.text,
        } as CSSProperties
      }
      title={details.filter(Boolean).join("\n")}
      draggable={dragBlockReason === null}
      onDragStart={dragBlockReason === null ? startDrag : undefined}
      onDragEnd={onDragEnd}
    >
      {checkedIn && <span role="img" aria-label="체크인 완료">🔒</span>}
      {requested && <span role="img" aria-label="손님 요청 호실">📌</span>}
      <span className={styles.label}>
        {assignment.guestName} {nights}박
      </span>
    </div>
  );
}
