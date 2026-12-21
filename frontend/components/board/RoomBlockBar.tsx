import type { BoardRoomBlock } from "@/lib/api";
import type { BarPlacement } from "@/lib/board";
import styles from "./Bar.module.css";

type RoomBlockBarProps = {
  roomBlock: BoardRoomBlock;
  placement: BarPlacement;
  onSelect: (roomBlock: BoardRoomBlock) => void;
};

export default function RoomBlockBar({ roomBlock, placement, onSelect }: RoomBlockBarProps) {
  const classNames = [styles.bar, styles.roomBlock];
  if (placement.clippedAtStart) classNames.push(styles.clippedAtStart);
  if (placement.clippedAtEnd) classNames.push(styles.clippedAtEnd);

  return (
    <button
      type="button"
      className={classNames.join(" ")}
      style={{ gridColumn: `${placement.startColumn + 1} / span ${placement.span}` }}
      title={`판매 중지: ${roomBlock.reason}\n${roomBlock.startDate} ~ ${roomBlock.endDate}`}
      onClick={() => onSelect(roomBlock)}
    >
      <span className={styles.label}>판매 중지</span>
    </button>
  );
}
