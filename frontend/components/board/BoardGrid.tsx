import type { CSSProperties } from "react";
import type { Board, BoardRoom, BoardRoomBlock } from "@/lib/api";
import { EMPTY_ROOM_BARS, type BoardView } from "@/lib/board";
import type { DraggedReservation, DropCheck } from "@/lib/dragRules";
import DateHeader from "./DateHeader";
import RoomRow from "./RoomRow";
import { roomTypeColor } from "./roomTypeColors";
import styles from "./BoardGrid.module.css";

type BoardGridProps = {
  board: Board;
  view: BoardView;
  dates: string[];
  /** 끄는 중일 때 호실 ID별 놓기 판단. */
  dropChecks: Map<number, DropCheck> | null;
  savingReservationIds: ReadonlySet<number>;
  /** 다시 배정 팝업이 열려 있는 동안 옮길 예약, 또는 판매 중지로 배정이 풀린 예약. */
  highlightedReservationIds: ReadonlySet<number>;
  onDragStartReservation: (reservation: DraggedReservation) => void;
  onDragEnd: () => void;
  onDropOnRoom: (roomId: number, dropCheck: DropCheck) => void;
  onSelectRoom: (room: BoardRoom) => void;
  onSelectRoomBlock: (roomBlock: BoardRoomBlock) => void;
};

export default function BoardGrid({
  board,
  view,
  dates,
  dropChecks,
  savingReservationIds,
  highlightedReservationIds,
  onDragStartReservation,
  onDragEnd,
  onDropOnRoom,
  onSelectRoom,
  onSelectRoomBlock,
}: BoardGridProps) {
  return (
    <div className={styles.scroller}>
      <div className={styles.table} style={{ "--day-count": dates.length } as CSSProperties}>
        <DateHeader dates={dates} today={board.today} />
        {view.roomTypeGroups.map((group) => (
          <section key={group.roomType.id}>
            <div className={styles.groupHeader}>
              <span className={styles.groupName}>
                <span className={styles.colorDot} style={{ background: roomTypeColor(group.colorIndex).strong }} />
                {group.roomType.name} {group.rooms.length}실
              </span>
            </div>
            {group.rooms.map((room) => (
              <RoomRow
                key={room.id}
                room={room}
                dates={dates}
                today={board.today}
                from={board.from}
                to={board.to}
                bars={view.barsByRoomId.get(room.id) ?? EMPTY_ROOM_BARS}
                color={roomTypeColor(group.colorIndex)}
                dropCheck={dropChecks?.get(room.id)}
                savingReservationIds={savingReservationIds}
                highlightedReservationIds={highlightedReservationIds}
                onDragStartReservation={onDragStartReservation}
                onDragEnd={onDragEnd}
                onDropOnRoom={onDropOnRoom}
                onSelectRoom={onSelectRoom}
                onSelectRoomBlock={onSelectRoomBlock}
              />
            ))}
          </section>
        ))}
      </div>
    </div>
  );
}
