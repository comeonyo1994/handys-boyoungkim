import { formatMonthDay, isWeekend, weekdayLabel } from "@/lib/board";
import styles from "./DateHeader.module.css";

type DateHeaderProps = {
  dates: string[];
  today: string;
};

export default function DateHeader({ dates, today }: DateHeaderProps) {
  return (
    <div className={styles.header}>
      <div className={styles.corner}>호실</div>
      {dates.map((date) => {
        const classNames = [styles.day];
        if (date < today) classNames.push(styles.past);
        if (date === today) classNames.push(styles.today);
        if (isWeekend(date)) classNames.push(styles.weekend);
        return (
          <div key={date} className={classNames.join(" ")}>
            <span>{formatMonthDay(date)}</span>
            <span className={styles.weekday}>{date === today ? "오늘" : weekdayLabel(date)}</span>
          </div>
        );
      })}
    </div>
  );
}
