import "./globals.css";
import type { Metadata, Viewport } from "next";

export const metadata: Metadata = {
  title: "EditsProCam",
  description: "Download EditsProCam APK and manage teleprompter scripts",
};
export const viewport: Viewport = { themeColor: "#0A0A0C" };

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="en">
      <body className="min-h-screen bg-oled font-sans antialiased">{children}</body>
    </html>
  );
}
