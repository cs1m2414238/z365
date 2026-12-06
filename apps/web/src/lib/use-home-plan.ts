import { useEffect, useState } from "react";
import { readSessionPlan } from "@/lib/home";

export function useHomePlan(storageKey: string | null) {
  const [completed, setCompleted] = useState(() => {
    try {
      return storageKey ? readSessionPlan(localStorage.getItem(storageKey)) : [];
    } catch {
      return [];
    }
  });
  const [persistent, setPersistent] = useState(true);
  useEffect(() => {
    if (!storageKey) return;
    try {
      localStorage.setItem(storageKey, JSON.stringify(completed));
      setPersistent(true);
    } catch {
      setPersistent(false);
    }
  }, [completed, storageKey]);
  function toggle(id: string) {
    setCompleted((current) =>
      current.includes(id)
        ? current.filter((item) => item !== id)
        : [...current, id],
    );
  }
  return { completed, persistent, toggle, reset: () => setCompleted([]) };
}
