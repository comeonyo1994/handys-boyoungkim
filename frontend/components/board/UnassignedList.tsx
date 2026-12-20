import { useState, type DragEvent } from "react";
import { formatMonthDay, nightCount, type UnassignedGroup } from "@/lib/board";
import { dragBlockReason, draggedFromUnassigned, type DraggedReservation } from "@/lib/dragRules";
import { roomTypeColor } from "./roomTypeColors";
import styles from "./UnassignedList.module.css";

type UnassignedListProps = {
  groups: UnassignedGroup[];
  count: number;
  today: string;
  savingReservationIds: ReadonlySet<number>;
  /** 배정된 막대를 끄는 중이면 true. 여기에 놓으면 배정을 해제한다. */
  acceptsUnassignDrop: boolean;
  onDragStartReservation: (reservation: DraggedReservation) => void;
  onDragEnd: () => void;
  onDropUnassign: () => void;
};

export default function UnassignedList({
  groups,
  count,
  today,
  savingReservationIds,
  acceptsUnassignDrop,
  onDragStartReservation,
  onDragEnd,
  onDropUnassign,
}: UnassignedListProps) {
  const [hovered, setHovered] = useState(false);
  const [previousAccepts, setPreviousAccepts] = useState(acceptsUnassignDrop);
  if (acceptsUnassignDrop !== previousAccepts) {
    setPreviousAccepts(acceptsUnassignDrop);
    setHovered(false);
  }

  const dropHandlers = acceptsUnassignDrop
    ? {
        onDragOver: (event: DragEvent) => {
          event.preventDefault();
          event.dataTransfer.dropEffect = "move";
          if (!hovered) setHovered(true);
        },
        onDragLeave: (event: DragEvent) => {
          if (!event.currentTarget.contains(event.relatedTarget as Node | null)) setHovered(false);
        },
        onDrop: (event: DragEvent) => {
          event.preventDefault();
          setHovered(false);
          onDropUnassign();
        },
      }
    : {};

  const listClassNames = [styles.list];
  if (acceptsUnassignDrop) listClassNames.push(styles.dropTarget);
  if (acceptsUnassignDrop && hovered) listClassNames.push(styles.hovered);

  return (
    <aside className={listClassNames.join(" ")} {...dropHandlers}>
      <h2 className={styles.title}>미배정 {count}</h2>
      {acceptsUnassignDrop && <p className={styles.dropHint}>여기에 놓으면 배정을 해제합니다.</p>}
      {groups.length === 0 && <p className={styles.empty}>이 기간에 미배정 예약이 없습니다.</p>}
      {groups.map((group) => (
        <section key={group.roomType.id} className={styles.group}>
          <h3 className={styles.groupTitle}>
            <span className={styles.colorDot} style={{ background: roomTypeColor(group.colorIndex).strong }} />
            {group.roomType.name} {group.reservations.length}
          </h3>
          <ul className={styles.cards}>
            {group.reservations.map((reservation) => {
              const nights = nightCount(reservation.checkIn, reservation.checkOut);
              const saving = savingReservationIds.has(reservation.id);
              const blockReason = dragBlockReason({ pinned: false, checkIn: reservation.checkIn }, today, saving);
              const details = [
                `${reservation.guestName} · ${group.roomType.name} ${nights}박`,
                `${reservation.checkIn} ~ ${reservation.checkOut}`,
                reservation.requestedRoomId ? "손님 요청 호실 있음" : null,
                blockReason && `끌 수 없음: ${blockReason}`,
              ];
              const classNames = [styles.card, blockReason === null ? styles.draggable : styles.notDraggable];
              if (saving) classNames.push(styles.saving);

              return (
                <li
                  key={reservation.id}
                  className={classNames.join(" ")}
                  style={{ borderLeftColor: roomTypeColor(group.colorIndex).strong }}
                  title={details.filter(Boolean).join("\n")}
                  draggable={blockReason === null}
                  onDragStart={
                    blockReason === null
                      ? (event) => {
                          event.dataTransfer.effectAllowed = "move";
                          // 일부 브라우저는 데이터가 없으면 끌기를 시작하지 않는다.
                          event.dataTransfer.setData("text/plain", reservation.guestName);
                          onDragStartReservation(draggedFromUnassigned(reservation));
                        }
                      : undefined
                  }
                  onDragEnd={onDragEnd}
                >
                  <span className={styles.guestName}>
                    {reservation.requestedRoomId && <span role="img" aria-label="손님 요청 호실">📌 </span>}
                    {reservation.guestName}
                  </span>
                  <span className={styles.stay}>
                    {nights}박 · {formatMonthDay(reservation.checkIn)}~{formatMonthDay(reservation.checkOut)}
                  </span>
                </li>
              );
            })}
          </ul>
        </section>
      ))}
    </aside>
  );
}
