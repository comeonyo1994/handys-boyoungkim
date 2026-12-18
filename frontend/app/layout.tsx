import type { Metadata } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "객실 배정",
};

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html lang="ko">
      <body>{children}</body>
    </html>
  );
}
