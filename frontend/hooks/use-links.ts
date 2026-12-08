import { keepPreviousData, useMutation, useQuery, useQueryClient, type QueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api, ApiError, type Schema } from "@/lib/api";
import { linkState, type LinkData, type LinkSummary } from "@/lib/links";

type Page = Schema<"PageUrlStatsResponse">;
type Security = Schema<"LinkSecurity">;
const securityUrl = (shortId: string) => `/api/v1/url/${encodeURIComponent(shortId)}/security`;
const UNDO_MS = 6000;
const bioKey = ["bio-links"];

const isChecking = (links: LinkData[] = []) => links.some((link) => linkState(link) === "checking");

/** One page of the owner's links. It refreshes by itself, sooner while a check is running, and not while the tab is hidden. */
export type LinkOrder = "newest" | "clicks";

export function useLinks(search: string, page: number, blocked = false, order: LinkOrder = "newest") {
  return useQuery({
    queryKey: ["links", search, page, blocked, order],
    queryFn: ({ signal }) => api<Page>(`/api/v1/url/my-links?${new URLSearchParams({ page: `${page}`, size: "20", search, blocked: `${blocked}`, order })}`, { auth: true, signal }),
    placeholderData: keepPreviousData, // the old list stays while the new one loads, instead of flashing
    refetchInterval: ({ state }) => (isChecking(state.data?.content) ? 5_000 : 30_000),
  });
}

/** How all the owner's links stand, counted by the server. Under "links", so whatever refreshes the list refreshes it too. */
export function useLinkSummary() {
  return useQuery({
    queryKey: ["links", "summary"],
    queryFn: ({ signal }) => api<LinkSummary>("/api/v1/url/my-links/summary", { auth: true, signal }),
    refetchInterval: ({ state }) => (state.data?.checking ? 5_000 : 30_000),
  });
}

/** One link with its clicks. */
export function useLink(shortId = "", range: "7d" | "30d" | "all" = "30d") {
  return useQuery({
    queryKey: ["link", shortId, range],
    queryFn: ({ signal }) => api<LinkData>(`/api/v1/url/stats/${encodeURIComponent(shortId)}?range=${range}`, { auth: true, signal }),
    enabled: shortId !== "",
  });
}

/** What the safety checks found. While one runs, it asks again until it's done, then the link's state changes everywhere. */
export function useSecurity(shortId = "") {
  const client = useQueryClient();
  return useQuery({
    queryKey: ["security", shortId],
    queryFn: async ({ signal }) => {
      const security = await api<Security>(securityUrl(shortId), { auth: true, signal });
      patch(client, shortId, { securityState: security.state });
      return security;
    },
    enabled: shortId !== "",
    refetchInterval: ({ state }) => state.data?.checking && 3_000,
  });
}

export function useCheckNow() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (shortId: string) => api<Security>(`${securityUrl(shortId)}/recheck`, { method: "POST", auth: true }),
    onSuccess: (security, shortId) => client.setQueryData(["security", shortId], security),
    onError: (error) => toast.error(error instanceof ApiError && error.status === 429 ? "That's enough checks for today. Try again tomorrow." : error.message),
  });
}

export const useProfile = () =>
  useQuery({ queryKey: ["profile"], queryFn: () => api<Schema<"ProfileResponse">>("/api/v1/profile/me", { auth: true }) });

/** Whether to email this person about a blocked link. The switch moves at once, and moves back if the server refuses. */
export function useSecurityEmails() {
  const client = useQueryClient();
  const show = (securityEmails: boolean) => client.setQueryData<Schema<"ProfileResponse">>(["profile"], (profile) => profile && { ...profile, securityEmails });
  return useMutation({
    mutationFn: (securityEmails: boolean) => api("/api/v1/profile/settings", { method: "POST", auth: true, json: { securityEmails } }),
    onMutate: show,
    onError: (error, on) => { show(!on); toast.error(error.message); },
  });
}

/** Changes a link wherever it is already on screen. */
function patch(client: QueryClient, shortId: string | undefined, change: Partial<LinkData>) {
  const apply = (link: LinkData) => (link.shortId === shortId ? { ...link, ...change } : link);
  client.setQueriesData<Page>({ queryKey: ["links"] }, (page) => (page?.content ? { ...page, content: page.content.map(apply) } : page)); // not the summary
  if (change.securityState) void client.invalidateQueries({ queryKey: ["links", "summary"] });
  client.setQueryData<LinkData[]>(bioKey, (links) => links?.map(apply));
  client.setQueriesData<LinkData>({ queryKey: ["link", shortId] }, (link) => link && apply(link));
}

/** Shows or hides a link on the bio page. The switch moves at once, and moves back if the server refuses. */
export function useShowOnBio() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ shortId, showOnBio }: LinkData) => api(`/api/v1/url/${shortId}/bio-visibility`, { method: "PUT", auth: true, json: { showOnBio } }),
    onMutate: async ({ shortId, showOnBio }) => {
      // an answer already on its way would undo the change on screen
      await Promise.all([client.cancelQueries({ queryKey: ["links"] }), client.cancelQueries({ queryKey: bioKey })]);
      patch(client, shortId, { showOnBio });
    },
    onError: (error, { shortId, showOnBio }) => {
      patch(client, shortId, { showOnBio: !showOnBio });
      toast.error(error.message);
    },
    onSettled: () => client.invalidateQueries({ queryKey: bioKey }),
  });
}

/** Links that were deleted on screen while the person can still take it back. The server doesn't know yet. */
export const useLeaving = () => useQuery<string[]>({ queryKey: ["leaving"], enabled: false, initialData: [], staleTime: Infinity, gcTime: Infinity }).data;

export function useDeleteLinks() {
  const client = useQueryClient();
  const setLeaving = (change: (ids: string[]) => string[]) => client.setQueryData<string[]>(["leaving"], (ids = []) => change(ids));

  return (shortIds: string[]) => {
    const bringBack = () => setLeaving((ids) => ids.filter((id) => !shortIds.includes(id)));
    const finish = () => {
      clearTimeout(timer);
      removeEventListener("pagehide", commit);
    };
    const commit = async () => {
      finish();
      toast.dismiss(message);
      try {
        // keepalive: the request survives the page being closed
        await api("/api/v1/url/bulk-delete", { method: "POST", auth: true, json: shortIds, keepalive: true });
        await client.invalidateQueries({ queryKey: ["links"] });
      } catch (error) {
        toast.error(`Not deleted. ${(error as Error).message}`);
      }
      bringBack(); // after a success the fresh list no longer has them
    };

    setLeaving((ids) => [...ids, ...shortIds]);
    const timer = setTimeout(commit, UNDO_MS);
    addEventListener("pagehide", commit);
    const message = toast(shortIds.length === 1 ? "Link deleted" : `${shortIds.length} links deleted`, {
      duration: Infinity, // the timer above closes it, so the button can't outlive its power
      action: { label: "Undo", onClick: () => { finish(); bringBack(); } },
    });
  };
}

/** The links on the owner's bio page, in their order there; the ones visitors see; and the ones that could be added. */
export function useBioLinks() {
  const { data = [], isPending } = useQuery({
    queryKey: bioKey,
    queryFn: async () => (await api<Page>("/api/v1/url/my-links?page=0&size=200&sort=orderIndex,asc&sort=createdAt,desc", { auth: true })).content ?? [],
  });
  const onPage = data.filter((link) => link.showOnBio);
  const works = (link: LinkData) => linkState(link) !== "blocked"; // the public page leaves blocked links out
  return { onPage, visible: onPage.filter(works), others: data.filter((link) => !link.showOnBio && works(link)), isPending };
}

export function useReorder() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (links: LinkData[]) => api("/api/v1/url/reorder", { method: "PUT", auth: true, json: { shortIds: links.map((link) => link.shortId) } }),
    onMutate: async (links) => {
      await client.cancelQueries({ queryKey: bioKey });
      const before = client.getQueryData<LinkData[]>(bioKey);
      client.setQueryData(bioKey, [...links, ...(before ?? []).filter((link) => !link.showOnBio)]);
      return before;
    },
    onError: (error, _, before) => {
      client.setQueryData(bioKey, before);
      toast.error(error.message);
    },
  });
}
