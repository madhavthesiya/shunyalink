import { api } from "@/lib/api";

/** Saves something from the backend as a file. A plain link can't send the login, or name a file from another address. */
export async function download(path: string, name: string) {
  const url = URL.createObjectURL(await api<Blob>(path, { auth: true, blob: true }));
  Object.assign(document.createElement("a"), { href: url, download: name }).click();
  URL.revokeObjectURL(url);
}
