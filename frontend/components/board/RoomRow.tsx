import { memo, useState, type DragEvent } from "react";
import type { BoardAssignment, BoardRoom, BoardRoomBlock } from "@/lib/api";
import { HOUSEKEEPING_LABELS, placeBar, type RoomBars } from "@/lib/board";
import { dragBlockReason, draggedFromAssignment, type DraggedReservation, type DropCheck } from "@/lib/dragRules";
import AssignmentBar from "./AssignmentBar";
import RoomBlockBar from "./RoomBlockBar";
import type { RoomTypeColor } from "./roomTypeColors";
import styles from "./RoomRow.module.css";

type RoomRowProps = {
  room: BoardRoom;
  dates: string[];
  today: string;
  from: string;
  to: string;
  bars: RoomBars;
  color: RoomTypeColor;
  /** 끄는 중일 때만 있다. 끌기 한 번 동안 같은 객체다. */
  dropCheck: DropCheck | undefined;
  savingReservationIds: ReadonlySet<number>;
  highlightedReservationIds: ReadonlySet<number>;
  onDragStartReservation: (reservation: DraggedReservation) => void;
  onDragEnd: () => void;
  onDropOnRoom: (roomId: number, dropCheck: DropCheck) => void;
  onSelectRoom: (room: BoardRoom) => void;
  onSelectRoomBlock: (roomBlock: BoardRoomBlock) => void;
};

/** 막대와 칸을 그리는 데 필요한 값. 줄의 색과 놓기에만 쓰는 값은 뺐다. */
type RoomRowContentProps = Omit<RoomRowProps, "dropCheck" | "onDropOnRoom">;

/**
 * 줄의 색(놓을 수 있는지)과 놓기 처리만 맡는다. 끌기를 시작하고 끝낼 때 모든 줄의 색이 바뀌는데,
 * 그때 이 부분만 다시 그리고 막대와 칸(RoomRowContent)은 다시 그리지 않으려고 나눴다.
 */
function RoomRow({ dropCheck, onDropOnRoom, ...contentProps }: RoomRowProps) {
  const { room } = contentProps;
  // 마우스가 올라간 줄 표시는 이 줄 안에서만 바꿔 다른 줄을 다시 그리지 않는다.
  const [hovered, setHovered] = useState(false);
  const [previousDropCheck, setPreviousDropCheck] = useState(dropCheck);
  if (dropCheck !== previousDropCheck) {
    setPreviousDropCheck(dropCheck);
    setHovered(false);
  }

  // 빨간 줄도 놓기를 받아야 이유를 보여 줄 수 있다. 지금 있는 호실(unchanged)은 받지 않는다.
  const acceptedDropCheck = dropCheck && dropCheck.status !== "unchanged" ? dropCheck : null;
  const dropHandlers = acceptedDropCheck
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
          onDropOnRoom(room.id, acceptedDropCheck);
        },
      }
    : {};

  const rowClassNames = [styles.row];
  if (dropCheck?.status === "allowed") rowClassNames.push(styles.allowed);
  if (dropCheck?.status === "blocked") rowClassNames.push(styles.blocked);
  if (acceptedDropCheck && hovered) rowClassNames.push(styles.hovered);

  return (
    <div className={rowClassNames.join(" ")} {...dropHandlers}>
      <RoomRowContent {...contentProps} />
    </div>
  );
}

/** 첫 열은 호실 정보, 이어서 날짜 열. 막대는 grid-column으로 날짜 열에 놓는다. */
const RoomRowContent = memo(function RoomRowContent({
  room,
  dates,
  today,
  from,
  to,
  bars,
  color,
  savingReservationIds,
  highlightedReservationIds,
  onDragStartReservation,
  onDragEnd,
  onSelectRoom,
  onSelectRoomBlock,
}: RoomRowContentProps) {
  const startDrag = (assignment: BoardAssignment) =>
    onDragStartReservation(draggedFromAssignment(assignment, room.roomTypeId));

  return (
    <>
      <button
        type="button"
        className={styles.roomCell}
        title={`${room.number}호 판매 중지 등록`}
        onClick={() => onSelectRoom(room)}
      >
        <span className={styles.number}>{room.number}</span>
        <span className={`${styles.housekeeping} ${styles[room.housekeepingStatus]}`}>
          {HOUSEKEEPING_LABELS[room.housekeepingStatus]}
        </span>
      </button>
      {dates.map((date, index) => {
        const classNames = [styles.dayCell];
        if (date < today) classNames.push(styles.past);
        if (date === today) classNames.push(styles.today);
        return <div key={date} className={classNames.join(" ")} style={{ gridColumn: index + 2 }} />;
      })}
      {bars.roomBlocks.map((roomBlock) => {
        const placement = placeBar(roomBlock.startDate, roomBlock.endDate, from, to);
        return (
          placement && (
            <RoomBlockBar key={roomBlock.id} roomBlock={roomBlock} placement={placement} onSelect={onSelectRoomBlock} />
          )
        );
      })}
      {bars.assignments.map((assignment) => {
        const placement = placeBar(assignment.checkIn, assignment.checkOut, from, to);
        const saving = savingReservationIds.has(assignment.reservationId);
        return (
          placement && (
            <AssignmentBar
              key={assignment.reservationId}
              assignment={assignment}
              placement={placement}
              color={color}
              saving={saving}
              highlighted={highlightedReservationIds.has(assignment.reservationId)}
              dragBlockReason={dragBlockReason(assignment, today, saving)}
              onDragStart={startDrag}
              onDragEnd={onDragEnd}
            />
          )
        );
      })}
    </>
  );
}, hasSameContentProps);

/** 다시 불러오면 호실과 막대 객체가 새로 만들어지므로 내용으로 비교한다. 저장 중, 강조 표시는 이 줄의 막대만 본다. */
function hasSameContentProps(previous: RoomRowContentProps, next: RoomRowContentProps): boolean {
  return (
    previous.dates === next.dates &&
    previous.today === next.today &&
    previous.from === next.from &&
    previous.to === next.to &&
    previous.color === next.color &&
    previous.onDragStartReservation === next.onDragStartReservation &&
    previous.onDragEnd === next.onDragEnd &&
    previous.onSelectRoom === next.onSelectRoom &&
    previous.onSelectRoomBlock === next.onSelectRoomBlock &&
    (previous.room === next.room || JSON.stringify(previous.room) === JSON.stringify(next.room)) &&
    (previous.bars === next.bars || JSON.stringify(previous.bars) === JSON.stringify(next.bars)) &&
    next.bars.assignments.every(
      (assignment) =>
        previous.savingReservationIds.has(assignment.reservationId) ===
          next.savingReservationIds.has(assignment.reservationId) &&
        previous.highlightedReservationIds.has(assignment.reservationId) ===
          next.highlightedReservationIds.has(assignment.reservationId),
    )
  );
}

function hasSameRoomRowProps(previous: RoomRowProps, next: RoomRowProps): boolean {
  return (
    previous.dropCheck === next.dropCheck &&
    previous.onDropOnRoom === next.onDropOnRoom &&
    hasSameContentProps(previous, next)
  );
}

// 새로 불러오거나 필터를 바꿔도 내용이 같은 줄은 다시 그리지 않는다.
export default memo(RoomRow, hasSameRoomRowProps);
