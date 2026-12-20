type ActiveSlot = {
  id: string;
  close: () => void;
};

let active: ActiveSlot | null = null;

export function claimActiveDisclosure(id: string, close: () => void): void {
  if (active && active.id !== id) {
    active.close();
  }
  active = { id, close };
}

export function releaseActiveDisclosure(id: string): void {
  if (active?.id === id) {
    active = null;
  }
}