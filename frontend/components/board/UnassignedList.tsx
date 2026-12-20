import { useState, type DragEvent } from "react";
import type { UnsolvableReason } from "@/lib/api";
import { formatMonthDay, nightCount, UNSOLVABLE_REASON_LABELS, type UnassignedGroup } from "@/lib/board";
import { dragBlockReason, draggedFromUnassigned, type DraggedReservation } from "@/lib/dragRules";
import { roomTypeColor } from "./roomTypeColors";
import styles from "./UnassignedList.module.css";

type UnassignedListProps = {
  groups: UnassignedGroup[];
  count: number;
  /** 다시 배정해도 넣을 호실이 없는 예약. 운영자가 손으로 정할 수 있게 이것도 끌 수 있다. */
  unsolvableGroups: UnassignedGroup[];
  unsolvableCount: number;
  unsolvableReasonById: ReadonlyMap<number, UnsolvableReason>;
  today: string;
  savingReservationIds: ReadonlySet<number>;
  /** 다시 배정 팝업이 열려 있는 동안 새로 배정될 예약. */
  highlightedReservationIds: ReadonlySet<number>;
  /** 배정된 막대를 끄는 중이면 true. 여기에 놓으면 배정을 해제한다. */
  acceptsUnassignDrop: boolean;
  onDragStartReservation: (reservation: DraggedReservation) => void;
  onDragEnd: () => void;
  onDropUnassign: () => void;
};

export default function UnassignedList({
  groups,
  count,
  unsolvableGroups,
  unsolvableCount,
  unsolvableReasonById,
  today,
  savingReservationIds,
  highlightedReservationIds,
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

  const cardGroups = (shownGroups: UnassignedGroup[]) =>
    shownGroups.map((group) => (
      <ReservationGroup
        key={group.roomType.id}
        group={group}
        unsolvableReasonById={unsolvableReasonById}
        today={today}
        savingReservationIds={savingReservationIds}
        highlightedReservationIds={highlightedReservationIds}
        onDragStartReservation={onDragStartReservation}
        onDragEnd={onDragEnd}
      />
    ));

  return (
    <aside className={listClassNames.join(" ")} {...dropHandlers}>
      <h2 className={styles.title}>미배정 {count}</h2>
      {acceptsUnassignDrop && <p className={styles.dropHint}>여기에 놓으면 배정을 해제합니다.</p>}
      {groups.length === 0 && (
        <p className={styles.empty}>
          {unsolvableCount > 0 ? "풀 수 없는 예약 말고는 미배정 예약이 없습니다." : "이 기간에 미배정 예약이 없습니다."}
        </p>
      )}
      {cardGroups(groups)}
      {unsolvableCount > 0 && (
        <>
          <h2 className={`${styles.title} ${styles.sectionTitle}`}>풀 수 없는 예약 {unsolvableCount}</h2>
          <p className={styles.sectionHint}>다시 배정해도 넣을 호실이 없습니다. 손님과 상의해 정해 주세요.</p>
          {cardGroups(unsolvableGroups)}
        </>
      )}
    </aside>
  );
}

type ReservationGroupProps = {
  group: UnassignedGroup;
  unsolvableReasonById: ReadonlyMap<number, UnsolvableReason>;
  today: string;
  savingReservationIds: ReadonlySet<number>;
  highlightedReservationIds: ReadonlySet<number>;
  onDragStartReservation: (reservation: DraggedReservation) => void;
  onDragEnd: () => void;
};

function ReservationGroup({
  group,
  unsolvableReasonById,
  today,
  savingReservationIds,
  highlightedReservationIds,
  onDragStartReservation,
  onDragEnd,
}: ReservationGroupProps) {
  return (
    <section className={styles.group}>
      <h3 className={styles.groupTitle}>
        <span className={styles.colorDot} style={{ background: roomTypeColor(group.colorIndex).strong }} />
        {group.roomType.name} {group.reservations.length}
      </h3>
      <ul className={styles.cards}>
        {group.reservations.map((reservation) => {
          const nights = nightCount(reservation.checkIn, reservation.checkOut);
          const saving = savingReservationIds.has(reservation.id);
          const blockReason = dragBlockReason({ pinned: false, checkIn: reservation.checkIn }, today, saving);
          const unsolvableReason = unsolvableReasonById.get(reservation.id);
          const details = [
            `${reservation.guestName} · ${group.roomType.name} ${nights}박`,
            `${reservation.checkIn} ~ ${reservation.checkOut}`,
            reservation.requestedRoomId ? "손님 요청 호실 있음" : null,
            unsolvableReason && `풀 수 없음: ${UNSOLVABLE_REASON_LABELS[unsolvableReason]}`,
            blockReason && `끌 수 없음: ${blockReason}`,
          ];
          const classNames = [styles.card, blockReason === null ? styles.draggable : styles.notDraggable];
          if (saving) classNames.push(styles.saving);
          if (highlightedReservationIds.has(reservation.id)) classNames.push(styles.highlighted);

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
              {unsolvableReason && (
                <span className={styles.unsolvableReason}>{UNSOLVABLE_REASON_LABELS[unsolvableReason]}</span>
              )}
            </li>
          );
        })}
      </ul>
    </section>
  );
}
