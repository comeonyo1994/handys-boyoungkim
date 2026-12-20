import { useEffect } from "react";
import type { NoticeTone } from "./useAssignmentChanges";
import styles from "./Notice.module.css";

const NOTICE_DURATION_MILLISECONDS = 5000;

type NoticeProps = {
  message: string;
  tone: NoticeTone;
  onClose: () => void;
};

/** 화면 위쪽 한 줄 알림. 몇 초 뒤 저절로 닫힌다. 새 알림마다 key를 바꿔야 시간이 다시 잰다. */
export default function Notice({ message, tone, onClose }: NoticeProps) {
  useEffect(() => {
    const timer = setTimeout(onClose, NOTICE_DURATION_MILLISECONDS);
    return () => clearTimeout(timer);
  }, [onClose]);

  return (
    <div className={`${styles.notice} ${styles[tone]}`} role="status">
      <span>{message}</span>
      <button type="button" className={styles.close} onClick={onClose} aria-label="알림 닫기">
        ×
      </button>
    </div>
  );
}
