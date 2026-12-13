import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "./client";
import type { AskMessage, AskReply, DayView, Dish, DishInput, Favorite, FamilyMember, Food, Frequent, GoalInput, GoalPeriod, ItemInput, LastMeal, Me, MealSlot, MealType, Profile, ProfileInput, Recognition, Stats, Targets, Tip, WaterView, UserView, Weight, WeekReview, PlanDish, PlanItem, PlanJob, PlanNow, PlanView, Prefs, ShoppingItem, FridgeChange, FridgeIdea, FridgeItemInput, FridgeScan, FridgeView } from "./types";

export function useMe() {
  return useQuery({
    queryKey: ["me"],
    queryFn: async () => {
      try {
        return await api<Me>("/api/auth/me");
      } catch (e) {
        if (e instanceof ApiError && e.status === 401) return null;
        throw e;
      }
    },
    staleTime: Infinity,
  });
}

export function useProfiles() {
  return useQuery({ queryKey: ["profiles"], queryFn: () => api<Profile[]>("/api/profiles") });
}

export function useTargets(profileId: string | undefined) {
  return useQuery({
    queryKey: ["targets", profileId],
    queryFn: () => api<Targets>(`/api/profiles/${profileId}/targets`),
    enabled: !!profileId,
  });
}

export function useDay(profileId: string | undefined, day: string) {
  return useQuery({
    queryKey: ["day", profileId, day],
    queryFn: () => api<DayView>(`/api/profiles/${profileId}/days/${day}`),
    enabled: !!profileId,
  });
}

export function useFoodSearch(q: string) {
  return useQuery({
    queryKey: ["foods", q],
    queryFn: () => api<Food[]>(`/api/foods?q=${encodeURIComponent(q)}`),
    enabled: q.trim().length >= 2,
    placeholderData: (prev) => prev,
  });
}

export function useAddMeal(profileId: string | undefined) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: { day: string; meal: MealType; source?: string; prompt?: string; photoIds?: string[]; items: ItemInput[] }) =>
      api<DayView>(`/api/profiles/${profileId}/meals`, { body }),
    onSuccess: (view) => {
      qc.setQueryData(["day", profileId, view.day], view);
      for (const key of ["stats", "tips", "family", "goals", "lastMeal", "frequent"]) qc.invalidateQueries({ queryKey: [key] });
    },
  });
}

export function useMealSlots(profileId: string | undefined) {
  return useQuery({
    queryKey: ["mealSlots", profileId],
    queryFn: () => api<MealSlot[]>(`/api/profiles/${profileId}/meal-slots`),
    enabled: !!profileId,
  });
}

export function useSaveMealSlots(profileId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (slots: MealSlot[]) => api<MealSlot[]>(`/api/profiles/${profileId}/meal-slots`, { method: "PUT", body: slots }),
    onSuccess: (slots) => {
      qc.setQueryData(["mealSlots", profileId], slots);
      qc.invalidateQueries({ queryKey: ["day", profileId] });
    },
  });
}

/** Changes to a logged entry: grams of an item, an item removed, the entry moved to another meal. */
export function useEditEntry() {
  const qc = useQueryClient();
  const done = () => invalidateDayData(qc);
  return {
    grams: useMutation({
      mutationFn: ({ entryId, itemId, grams }: { entryId: string; itemId: string; grams: number }) =>
        api<void>(`/api/meals/${entryId}/items/${itemId}`, { method: "PUT", body: { grams } }),
      onSuccess: done,
    }),
    removeItem: useMutation({
      mutationFn: ({ entryId, itemId }: { entryId: string; itemId: string }) =>
        api<void>(`/api/meals/${entryId}/items/${itemId}`, { method: "DELETE" }),
      onSuccess: done,
    }),
    move: useMutation({
      mutationFn: ({ entryId, meal }: { entryId: string; meal: string }) =>
        api<void>(`/api/meals/${entryId}/meal`, { method: "PUT", body: { meal } }),
      onSuccess: done,
    }),
  };
}

export function useDeleteMeal() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (entryId: string) => api<void>(`/api/meals/${entryId}`, { method: "DELETE" }),
    onSuccess: () => invalidateDayData(qc),
  });
}

function useRefreshProfiles() {
  const qc = useQueryClient();
  return () => {
    qc.invalidateQueries({ queryKey: ["profiles"] });
    qc.invalidateQueries({ queryKey: ["targets"] });
    qc.invalidateQueries({ queryKey: ["day"] });
    qc.invalidateQueries({ queryKey: ["goals"] });
    qc.invalidateQueries({ queryKey: ["me"] });
  };
}

export function useSaveProfile() {
  const refresh = useRefreshProfiles();
  return useMutation({
    mutationFn: ({ id, input }: { id?: string; input: ProfileInput }) =>
      api<Profile>(id ? `/api/profiles/${id}` : "/api/profiles", { method: id ? "PUT" : "POST", body: input }),
    onSuccess: refresh,
  });
}

export function useGoals(profileId: string | undefined) {
  return useQuery({
    queryKey: ["goals", profileId],
    queryFn: () => api<GoalPeriod[]>(`/api/profiles/${profileId}/goals`),
    enabled: !!profileId,
  });
}

export function useSaveGoal(profileId: string) {
  const refresh = useRefreshProfiles();
  return useMutation({
    mutationFn: (input: GoalInput) => api<GoalPeriod[]>(`/api/profiles/${profileId}/goals`, { body: input }),
    onSuccess: refresh,
  });
}

export function useSetAccess(profileId: string) {
  const refresh = useRefreshProfiles();
  return useMutation({
    mutationFn: (body: { login?: string; password?: string; parent: boolean }) =>
      api<Profile>(`/api/profiles/${profileId}/access`, { method: "PUT", body }),
    onSuccess: refresh,
  });
}

export function useRemoveAccess(profileId: string) {
  const refresh = useRefreshProfiles();
  return useMutation({
    mutationFn: () => api<Profile>(`/api/profiles/${profileId}/access`, { method: "DELETE" }),
    onSuccess: refresh,
  });
}

export function useAiStatus() {
  return useQuery({
    queryKey: ["ai"],
    queryFn: () => api<{ enabled: boolean }>("/api/ai/status"),
    staleTime: 5 * 60_000,
  });
}

export function useRecognize() {
  return useMutation({
    mutationFn: (m: { photos?: Blob[]; text?: string; photoIds?: string[]; history?: string[]; items?: { name: string; grams: number }[] }) => {
      const form = new FormData();
      (m.photos ?? []).forEach((p, i) => form.append("photo", p, `meal-${i + 1}.jpg`));
      if (m.text) form.append("text", m.text);
      for (const id of m.photoIds ?? []) form.append("photoIds", id);
      for (const h of m.history ?? []) form.append("history", h);
      if (m.items?.length) form.append("items", JSON.stringify(m.items));
      return api<Recognition>("/api/ai/recognize", { body: form });
    },
  });
}

export function useDeleteProfile() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api<void>(`/api/profiles/${id}`, { method: "DELETE" }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["profiles"] }),
  });
}

export function useStats(profileId: string | undefined, days: number, to?: string) {
  return useQuery({
    queryKey: ["stats", profileId, days, to ?? ""],
    queryFn: () => api<Stats>(`/api/profiles/${profileId}/stats?days=${days}${to ? `&to=${to}` : ""}`),
    enabled: !!profileId,
    placeholderData: (prev) => (prev && prev.days.length === days ? prev : undefined),
  });
}

export function useTips(profileId: string | undefined, day: string) {
  return useQuery({
    queryKey: ["tips", profileId, day],
    queryFn: () => api<Tip[]>(`/api/profiles/${profileId}/tips?day=${day}`),
    enabled: !!profileId,
  });
}

export function useFamilyOverview(day: string) {
  return useQuery({ queryKey: ["family", day], queryFn: () => api<FamilyMember[]>(`/api/family/overview?day=${day}`) });
}

/** Anything that changes the numbers of a day refreshes the statistics built on it. */
export function invalidateDayData(qc: ReturnType<typeof useQueryClient>) {
  for (const key of ["day", "stats", "tips", "family", "goals", "water", "lastMeal", "frequent"]) {
    qc.invalidateQueries({ queryKey: [key] });
  }
}

export function useWater(profileId: string | undefined, day: string) {
  const qc = useQueryClient();
  const key = ["water", profileId, day];
  const query = useQuery({
    queryKey: key,
    queryFn: () => api<WaterView>(`/api/profiles/${profileId}/water/${day}`),
    enabled: !!profileId,
  });
  const done = (v: WaterView) => {
    qc.setQueryData(key, v);
    qc.invalidateQueries({ queryKey: ["stats", profileId] });
    qc.invalidateQueries({ queryKey: ["family"] });
  };
  const add = useMutation({
    mutationFn: (ml: number) => api<WaterView>(`/api/profiles/${profileId}/water`, { body: { day, ml } }),
    onSuccess: done,
  });
  const remove = useMutation({
    mutationFn: () => api<WaterView>(`/api/profiles/${profileId}/water/${day}`, { method: "DELETE" }),
    onSuccess: done,
  });
  return { query, add, remove };
}

export function useWeights(profileId: string | undefined) {
  return useQuery({
    queryKey: ["weights", profileId],
    queryFn: () => api<Weight[]>(`/api/profiles/${profileId}/weights?days=365`),
    enabled: !!profileId,
  });
}

export function useAddWeight(profileId: string | undefined) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: { date: string; weightKg: number }) => api<Weight[]>(`/api/profiles/${profileId}/weights`, { body }),
    onSuccess: (list) => {
      qc.setQueryData(["weights", profileId], list);
      for (const key of ["stats", "tips", "profiles", "targets", "day", "goals"]) qc.invalidateQueries({ queryKey: [key] });
    },
  });
}

export function useFrequent(profileId: string | undefined, meal: string | undefined) {
  return useQuery({
    queryKey: ["frequent", profileId, meal ?? ""],
    queryFn: () => api<Frequent[]>(`/api/profiles/${profileId}/frequent?limit=12${meal ? `&meal=${encodeURIComponent(meal)}` : ""}`),
    enabled: !!profileId,
  });
}

export function useLastMeal(profileId: string | undefined, meal: string, before: string, enabled: boolean) {
  return useQuery({
    queryKey: ["lastMeal", profileId, meal, before],
    queryFn: async () => (await api<LastMeal | undefined>(`/api/profiles/${profileId}/last-meal?meal=${encodeURIComponent(meal)}&before=${before}`)) ?? null,
    enabled: !!profileId && enabled,
    staleTime: 60_000,
  });
}

export function useRepeatMeal(profileId: string | undefined) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: { fromDay: string; meal: string; toDay: string; toMeal?: string }) =>
      api<{ entryIds: string[] }>(`/api/profiles/${profileId}/repeat`, { body }),
    onSuccess: () => invalidateDayData(qc),
  });
}

/** The AI review of the week ending yesterday: null until someone asks for it. */
export function useReview(profileId: string | undefined, enabled: boolean) {
  return useQuery({
    queryKey: ["review", profileId],
    enabled: !!profileId && enabled,
    queryFn: async () => (await api<WeekReview | undefined>(`/api/profiles/${profileId}/review`)) ?? null,
    staleTime: 10 * 60_000,
  });
}

export function useCreateReview(profileId: string | undefined) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: () => api<WeekReview>(`/api/profiles/${profileId}/review`, { method: "POST" }),
    onSuccess: (r) => qc.setQueryData(["review", profileId], r),
  });
}

export function useFavorites(profileId: string | undefined) {
  return useQuery({
    queryKey: ["favorites", profileId],
    enabled: !!profileId,
    queryFn: () => api<Favorite[]>(`/api/profiles/${profileId}/favorites`),
  });
}

/** Stars a food with a usual portion, or takes the star away (grams null). */
export function useSetFavorite(profileId: string | undefined) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ foodId, grams }: { foodId: string; grams: number | null }) =>
      api<Favorite[]>(`/api/profiles/${profileId}/favorites/${foodId}`, grams === null ? { method: "DELETE" } : { method: "PUT", body: { grams } }),
    onSuccess: (list) => qc.setQueryData(["favorites", profileId], list),
  });
}

export function useDishes() {
  return useQuery({ queryKey: ["dishes"], queryFn: () => api<Dish[]>("/api/dishes") });
}

export function useSaveDish() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, input }: { id?: string; input: DishInput }) =>
      api<Dish>(id ? `/api/dishes/${id}` : "/api/dishes", { method: id ? "PUT" : "POST", body: input }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["dishes"] });
      qc.invalidateQueries({ queryKey: ["foods"] });
      qc.invalidateQueries({ queryKey: ["favorites"] });
    },
  });
}

export function useDeleteDish() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api<void>(`/api/dishes/${id}`, { method: "DELETE" }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["dishes"] });
      qc.invalidateQueries({ queryKey: ["foods"] });
      qc.invalidateQueries({ queryKey: ["favorites"] });
    },
  });
}

export function useAsk(profileId: string | undefined) {
  return useMutation({
    mutationFn: (body: { day: string; messages: AskMessage[] }) => api<AskReply>(`/api/profiles/${profileId}/assistant`, { body }),
  });
}

export interface AiSettings {
  model: string;
  configured: string;
  chosen: boolean;
  choices: string[];
}

export function useAiSettings(enabled: boolean) {
  return useQuery({ queryKey: ["admin-ai"], enabled, queryFn: () => api<AiSettings>("/api/admin/ai") });
}

export interface AiUsageRow {
  userId: string;
  name: string | null;
  feature: string;
  requests: number;
  inputTokens: number;
  outputTokens: number;
  offTopic: number;
  costUsd: number;
}

export interface AiUsageReport {
  from: string;
  to: string;
  requests: number;
  inputTokens: number;
  outputTokens: number;
  offTopic: number;
  costUsd: number;
  rows: AiUsageRow[];
  days: { day: string; requests: number; inputTokens: number; outputTokens: number; offTopic: number; costUsd: number }[];
}

export function useAiUsage(enabled: boolean, days: number) {
  return useQuery({ queryKey: ["admin-ai-usage", days], enabled, queryFn: () => api<AiUsageReport>(`/api/admin/ai/usage?days=${days}`) });
}

export function useSetAiModel() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (model: string | null) => api<AiSettings>("/api/admin/ai", { method: "PUT", body: { model } }),
    onSuccess: (s) => qc.setQueryData(["admin-ai"], s),
  });
}

export interface McpToken {
  id: string;
  label: string;
  createdAt: string;
  lastUsedAt: string | null;
}

export function useMcpTokens() {
  return useQuery({ queryKey: ["mcp-tokens"], queryFn: () => api<McpToken[]>("/api/mcp-tokens") });
}

export function useIssueMcpToken() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (label: string) => api<{ token: string; path: string }>("/api/mcp-tokens", { method: "POST", body: { label } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["mcp-tokens"] }),
  });
}

/** What the person's assistant sees: the whole family, or only their own diary (the default). */
export function useMcpScope() {
  return useQuery({ queryKey: ["mcp-scope"], queryFn: () => api<{ family: boolean }>("/api/mcp-scope") });
}

export function useSetMcpScope() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (family: boolean) => api<{ family: boolean }>("/api/mcp-scope", { method: "PUT", body: { family } }),
    onSuccess: (r) => qc.setQueryData(["mcp-scope"], r),
  });
}

export interface OwnedMcpToken extends McpToken {
  userId: string;
  userName: string;
}

/** Admins: everyone's assistant tokens and the people to make one for. */
export function useAdminMcpTokens(enabled: boolean) {
  return useQuery({ queryKey: ["mcp-tokens", "all"], enabled, queryFn: () => api<OwnedMcpToken[]>("/api/admin/mcp-tokens") });
}

export interface FamilyView {
  id: string;
  name: string;
  createdAt: string;
  people: number;
  profiles: number;
}

export function useFamilies(enabled: boolean) {
  return useQuery({ queryKey: ["families"], enabled, queryFn: () => api<FamilyView[]>("/api/admin/families") });
}

export function useCreateFamily() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (v: { name: string; adminName: string; login: string; password: string }) =>
      api<FamilyView>("/api/admin/families", { method: "POST", body: v }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["families"] }),
  });
}

export function useDeleteFamily() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api<void>(`/api/admin/families/${id}`, { method: "DELETE" }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["families"] }),
  });
}

export function useAdminUsers(enabled: boolean) {
  return useQuery({ queryKey: ["admin-users"], enabled, queryFn: () => api<UserView[]>("/api/admin/users") });
}

export function useAdminIssueMcpToken() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (v: { userId: string; label: string }) =>
      api<{ token: string; path: string }>("/api/admin/mcp-tokens", { method: "POST", body: v }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["mcp-tokens"] }),
  });
}

export function useAdminRevokeMcpToken() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api<void>(`/api/admin/mcp-tokens/${id}`, { method: "DELETE" }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["mcp-tokens"] }),
  });
}

export function useRevokeMcpToken() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api<void>(`/api/mcp-tokens/${id}`, { method: "DELETE" }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["mcp-tokens"] }),
  });
}

/** Whom the header chips show: the whole family or only oneself. */
export function useSetShowFamily() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (showFamily: boolean) => api<Me>("/api/auth/header", { method: "PUT", body: { showFamily } }),
    onSuccess: (me) => qc.setQueryData(["me"], me),
  });
}

// --- the meal planner ---------------------------------------------------------------------------------------------

export function usePlan(from?: string, days = 7) {
  return useQuery({
    queryKey: ["plan", from ?? "", days],
    queryFn: () => api<PlanView>(`/api/plan?days=${days}${from ? `&from=${from}` : ""}`),
  });
}

/** While a week's plan is being made: asks every few seconds, then refreshes the plan. */
export function usePlanJob(running: boolean) {
  const qc = useQueryClient();
  return useQuery({
    queryKey: ["plan-job"],
    queryFn: async () => {
      const job = await api<PlanJob | null>("/api/plan/job");
      if (job && job.status !== "RUNNING") qc.invalidateQueries({ queryKey: ["plan"] });
      return job;
    },
    enabled: running,
    refetchInterval: (q) => (q.state.data && q.state.data.status !== "RUNNING" ? false : 4000),
  });
}

export interface PlanAsk {
  photos: Blob[];
  message: string;
  profileIds: string[];
}

function planForm(a: PlanAsk) {
  const f = new FormData();
  a.photos.forEach((p, i) => f.append("photo", p, `photo-${i}.jpg`));
  if (a.message.trim()) f.append("message", a.message.trim());
  a.profileIds.forEach((id) => f.append("profileIds", id));
  return f;
}

export function usePlanNow() {
  return useMutation({
    mutationFn: (a: PlanAsk & { meal: string; day: string }) => {
      const f = planForm(a);
      f.append("meal", a.meal);
      f.append("day", a.day);
      return api<PlanNow>("/api/plan/now", { method: "POST", body: f });
    },
  });
}

export function useStartWeek() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (a: PlanAsk & { meals: string[]; from: string }) => {
      const f = planForm(a);
      a.meals.forEach((m) => f.append("meals", m));
      f.append("from", a.from);
      return api<PlanJob>("/api/plan/week", { method: "POST", body: f });
    },
    onSuccess: (job) => {
      qc.setQueryData(["plan-job"], job);
      qc.invalidateQueries({ queryKey: ["plan"] });
    },
  });
}

function usePlanRefresh() {
  const qc = useQueryClient();
  return () => {
    qc.invalidateQueries({ queryKey: ["plan"] });
  };
}

export function useAddPlanItem() {
  const refresh = usePlanRefresh();
  return useMutation({
    mutationFn: (body: { day: string; meal: string; dish: PlanDish; portions: { profileId: string; grams: number }[] }) =>
      api<PlanItem>("/api/plan/items", { method: "POST", body }),
    onSuccess: refresh,
  });
}

export function useDeletePlanItem() {
  const refresh = usePlanRefresh();
  return useMutation({
    mutationFn: (id: string) => api<void>(`/api/plan/items/${id}`, { method: "DELETE" }),
    onSuccess: refresh,
  });
}

export function useReplacePlanItem() {
  const refresh = usePlanRefresh();
  return useMutation({
    mutationFn: ({ id, message }: { id: string; message: string }) =>
      api<PlanItem>(`/api/plan/items/${id}/replace`, { method: "POST", body: { message } }),
    onSuccess: refresh,
  });
}

export function usePlanGrams() {
  const refresh = usePlanRefresh();
  return useMutation({
    mutationFn: ({ id, profileId, grams }: { id: string; profileId: string; grams: number }) =>
      api<PlanItem>(`/api/plan/items/${id}/portions/${profileId}`, { method: "PUT", body: { grams } }),
    onSuccess: refresh,
  });
}

/** A planned portion into the diary. */
export function useEatPlanned() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, profileId, grams }: { id: string; profileId: string; grams?: number }) =>
      api<PlanItem>(`/api/plan/items/${id}/eaten`, { method: "POST", body: { profileId, grams } }),
    onSuccess: (item) => {
      if (item.ranOut) {
        qc.invalidateQueries({ queryKey: ["fridge"] });
        qc.invalidateQueries({ queryKey: ["fridge-ideas"] });
      }
      qc.invalidateQueries({ queryKey: ["plan"] });
      qc.invalidateQueries({ queryKey: ["day"] });
      qc.invalidateQueries({ queryKey: ["stats"] });
      qc.invalidateQueries({ queryKey: ["tips"] });
    },
  });
}

function useShoppingSet() {
  const qc = useQueryClient();
  return (list: ShoppingItem[]) => {
    qc.setQueriesData<PlanView>({ queryKey: ["plan"] }, (v) => (v ? { ...v, shopping: list } : v));
  };
}

export function useShopping() {
  const set = useShoppingSet();
  return {
    add: useMutation({
      mutationFn: (body: { name: string; grams?: number | null }) => api<ShoppingItem[]>("/api/shopping", { method: "POST", body }),
      onSuccess: set,
    }),
    done: useMutation({
      mutationFn: ({ id, done }: { id: string; done: boolean }) => api<ShoppingItem[]>(`/api/shopping/${id}`, { method: "PUT", body: { done } }),
      onSuccess: set,
    }),
    remove: useMutation({
      mutationFn: (id: string) => api<ShoppingItem[]>(`/api/shopping/${id}`, { method: "DELETE" }),
      onSuccess: set,
    }),
    clearDone: useMutation({
      mutationFn: () => api<ShoppingItem[]>("/api/shopping", { method: "DELETE" }),
      onSuccess: set,
    }),
  };
}

export function usePrefs(profileId: string | undefined) {
  return useQuery({
    queryKey: ["prefs", profileId],
    queryFn: () => api<Prefs>(`/api/profiles/${profileId}/prefs`),
    enabled: !!profileId,
  });
}

export function useSetPrefs(profileId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: Prefs) => api<Prefs>(`/api/profiles/${profileId}/prefs`, { method: "PUT", body }),
    onSuccess: (p) => qc.setQueryData(["prefs", profileId], p),
  });
}

// --- fridge ---------------------------------------------------------------------------------------------------------

export function useFridge() {
  return useQuery({ queryKey: ["fridge"], queryFn: () => api<FridgeView>("/api/fridge") });
}

/** Asked only when the fridge card is shown; the server makes new ideas only when the fridge changed. */
export function useFridgeIdeas(enabled: boolean) {
  return useQuery({
    queryKey: ["fridge-ideas"],
    queryFn: () => api<{ ideas: FridgeIdea[] }>("/api/fridge/ideas"),
    enabled,
    staleTime: 5 * 60_000,
  });
}

function useFridgeSet() {
  const qc = useQueryClient();
  return (v: FridgeView) => {
    qc.setQueryData(["fridge"], v);
    qc.invalidateQueries({ queryKey: ["fridge-ideas"] });
  };
}

export function useFridgeEdit() {
  const set = useFridgeSet();
  return {
    add: useMutation({ mutationFn: (body: FridgeItemInput) => api<FridgeView>("/api/fridge", { method: "POST", body }), onSuccess: set }),
    save: useMutation({
      mutationFn: ({ id, ...body }: FridgeItemInput & { id: string }) => api<FridgeView>(`/api/fridge/${id}`, { method: "PUT", body }),
      onSuccess: set,
    }),
    remove: useMutation({ mutationFn: (id: string) => api<FridgeView>(`/api/fridge/${id}`, { method: "DELETE" }), onSuccess: set }),
  };
}

export function useFridgeScan() {
  return useMutation({
    mutationFn: (photos: Blob[]) => {
      const f = new FormData();
      photos.forEach((p, i) => f.append("photo", p, `shelf-${i}.jpg`));
      return api<FridgeScan>("/api/fridge/scan", { method: "POST", body: f });
    },
  });
}

export function useFridgeApply() {
  const set = useFridgeSet();
  return useMutation({
    mutationFn: (changes: FridgeChange[]) => api<FridgeView>("/api/fridge/apply", { method: "POST", body: { changes } }),
    onSuccess: set,
  });
}

/** Ends the session: the app falls back to the login screen. */
export function useLogout() {
  const qc = useQueryClient();
  return async () => {
    await api("/api/auth/logout", { method: "POST" });
    qc.setQueryData(["me"], null);
    qc.removeQueries({ predicate: (q) => q.queryKey[0] !== "me" });
  };
}
