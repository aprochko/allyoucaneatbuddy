import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "./client";
import type { DayView, Food, Me, MealType, Profile, ProfileInput, Targets, UserView } from "./types";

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
    mutationFn: (body: { day: string; meal: MealType; items: { foodId: string; grams: number }[] }) =>
      api<DayView>(`/api/profiles/${profileId}/meals`, { body }),
    onSuccess: (view) => qc.setQueryData(["day", profileId, view.day], view),
  });
}

export function useDeleteMeal() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (entryId: string) => api<void>(`/api/meals/${entryId}`, { method: "DELETE" }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["day"] }),
  });
}

export function useSaveProfile() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, input }: { id?: string; input: ProfileInput }) =>
      api<Profile>(id ? `/api/profiles/${id}` : "/api/profiles", { method: id ? "PUT" : "POST", body: input }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["profiles"] });
      qc.invalidateQueries({ queryKey: ["targets"] });
      qc.invalidateQueries({ queryKey: ["day"] });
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

export function useUsers(enabled: boolean) {
  return useQuery({ queryKey: ["users"], queryFn: () => api<UserView[]>("/api/admin/users"), enabled });
}
