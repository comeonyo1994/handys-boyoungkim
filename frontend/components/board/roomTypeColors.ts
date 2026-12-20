export type RoomTypeColor = {
  light: string;
  strong: string;
  text: string;
};

// 객실 타입마다 고정 색. 체크인 완료 막대는 strong을 쓴다.
const ROOM_TYPE_COLORS: RoomTypeColor[] = [
  { light: "#dbeafe", strong: "#1d4ed8", text: "#1e3a8a" },
  { light: "#dcfce7", strong: "#15803d", text: "#14532d" },
  { light: "#fef3c7", strong: "#b45309", text: "#78350f" },
  { light: "#ede9fe", strong: "#6d28d9", text: "#4c1d95" },
];

export function roomTypeColor(colorIndex: number): RoomTypeColor {
  return ROOM_TYPE_COLORS[colorIndex % ROOM_TYPE_COLORS.length];
}
