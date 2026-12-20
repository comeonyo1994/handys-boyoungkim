import { formatMonthDay, nightCount, type UnassignedGroup } from "@/lib/board";
import { roomTypeColor } from "./roomTypeColors";
import styles from "./UnassignedList.module.css";

type UnassignedListProps = {
  groups: UnassignedGroup[];
  count: number;
};

export default function UnassignedList({ groups, count }: UnassignedListProps) {
  return (
    <aside className={styles.list}>
      <h2 className={styles.title}>미배정 {count}</h2>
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
              return (
                <li
                  key={reservation.id}
                  className={styles.card}
                  style={{ borderLeftColor: roomTypeColor(group.colorIndex).strong }}
                  title={`${reservation.guestName} · ${group.roomType.name} ${nights}박\n${reservation.checkIn} ~ ${reservation.checkOut}${reservation.requestedRoomId ? "\n손님 요청 호실 있음" : ""}`}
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
