import type { CSSProperties } from "react";
import type { Board } from "@/lib/api";
import { EMPTY_ROOM_BARS, type BoardView } from "@/lib/board";
import DateHeader from "./DateHeader";
import RoomRow from "./RoomRow";
import { roomTypeColor } from "./roomTypeColors";
import styles from "./BoardGrid.module.css";

type BoardGridProps = {
  board: Board;
  view: BoardView;
  dates: string[];
};

export default function BoardGrid({ board, view, dates }: BoardGridProps) {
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
              />
            ))}
          </section>
        ))}
      </div>
    </div>
  );
}
