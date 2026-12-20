import type { CSSProperties } from "react";
import type { BoardAssignment } from "@/lib/api";
import { nightCount, type BarPlacement } from "@/lib/board";
import type { RoomTypeColor } from "./roomTypeColors";
import styles from "./Bar.module.css";

type AssignmentBarProps = {
  assignment: BoardAssignment;
  placement: BarPlacement;
  color: RoomTypeColor;
};

export default function AssignmentBar({ assignment, placement, color }: AssignmentBarProps) {
  const nights = nightCount(assignment.checkIn, assignment.checkOut);
  const checkedIn = assignment.status === "CHECKED_IN";
  const requested = assignment.requestedRoomId !== null;

  const classNames = [styles.bar, checkedIn ? styles.checkedIn : styles.confirmed];
  if (placement.clippedAtStart) classNames.push(styles.clippedAtStart);
  if (placement.clippedAtEnd) classNames.push(styles.clippedAtEnd);

  const details = [
    `${assignment.guestName} · ${nights}박`,
    `${assignment.checkIn} ~ ${assignment.checkOut}`,
    checkedIn ? "체크인 완료 (고정)" : "체크인 전",
    requested ? "손님 요청 호실 (고정)" : null,
  ];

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
    >
      {checkedIn && <span role="img" aria-label="체크인 완료">🔒</span>}
      {requested && <span role="img" aria-label="손님 요청 호실">📌</span>}
      <span className={styles.label}>
        {assignment.guestName} {nights}박
      </span>
    </div>
  );
}
