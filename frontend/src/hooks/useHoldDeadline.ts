import { useEffect, useState } from "react";
import { holdWindow, secondsUntil } from "../utils/paymentHold";

/** Đếm ngược theo mốc tuyệt đối từ server, không cộng dồn interval, nên không bị trôi khi tab ngủ. */
export function useHoldDeadline(deadline: string | undefined | null) {
  const [now, setNow] = useState(() => Date.now());

  useEffect(() => {
    if (!deadline) return;
    setNow(Date.now());
    const timer = window.setInterval(() => setNow(Date.now()), 1000);
    return () => window.clearInterval(timer);
  }, [deadline]);

  const seconds = secondsUntil(deadline, now);
  return { seconds, window: holdWindow(seconds) };
}
