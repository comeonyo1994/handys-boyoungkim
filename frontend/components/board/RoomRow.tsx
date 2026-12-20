import { memo } from "react";
import type { BoardRoom } from "@/lib/api";
import { HOUSEKEEPING_LABELS, placeBar, type RoomBars } from "@/lib/board";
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
};

/** 첫 열은 호실 정보, 이어서 날짜 열. 막대는 grid-column으로 날짜 열에 놓는다. */
function RoomRow({ room, dates, today, from, to, bars, color }: RoomRowProps) {
  return (
    <div className={styles.row}>
      <div className={styles.roomCell}>
        <span className={styles.number}>{room.number}</span>
        <span className={`${styles.housekeeping} ${styles[room.housekeepingStatus]}`}>
          {HOUSEKEEPING_LABELS[room.housekeepingStatus]}
        </span>
      </div>
      {dates.map((date, index) => {
        const classNames = [styles.dayCell];
        if (date < today) classNames.push(styles.past);
        if (date === today) classNames.push(styles.today);
        return <div key={date} className={classNames.join(" ")} style={{ gridColumn: index + 2 }} />;
      })}
      {bars.roomBlocks.map((roomBlock) => {
        const placement = placeBar(roomBlock.startDate, roomBlock.endDate, from, to);
        return placement && <RoomBlockBar key={roomBlock.id} roomBlock={roomBlock} placement={placement} />;
      })}
      {bars.assignments.map((assignment) => {
        const placement = placeBar(assignment.checkIn, assignment.checkOut, from, to);
        return (
          placement && (
            <AssignmentBar
              key={assignment.reservationId}
              assignment={assignment}
              placement={placement}
              color={color}
            />
          )
        );
      })}
    </div>
  );
}

/** 다시 불러오면 호실과 막대 객체가 새로 만들어지므로 내용으로 비교한다. */
function hasSameRoomRowProps(previous: RoomRowProps, next: RoomRowProps): boolean {
  return (
    previous.dates === next.dates &&
    previous.today === next.today &&
    previous.from === next.from &&
    previous.to === next.to &&
    previous.color === next.color &&
    (previous.room === next.room || JSON.stringify(previous.room) === JSON.stringify(next.room)) &&
    (previous.bars === next.bars || JSON.stringify(previous.bars) === JSON.stringify(next.bars))
  );
}

// 새로 불러오거나 필터를 바꿔도 호실과 막대 내용이 같은 줄은 다시 그리지 않는다.
export default memo(RoomRow, hasSameRoomRowProps);
