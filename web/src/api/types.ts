export type Role = "ADMIN" | "MEMBER";
export type Sex = "MALE" | "FEMALE";
export type Goal = "MAINTAIN" | "LOSE" | "GAIN";
export type TeenView = "FULL" | "NO_NUMBERS" | "HABITS";
export type MealType = "BREAKFAST" | "LUNCH" | "DINNER" | "SNACK";
export const MEALS: MealType[] = ["BREAKFAST", "LUNCH", "DINNER", "SNACK"];

export interface Me {
  id: string;
  login: string;
  name: string;
  role: Role;
}

export interface Profile {
  id: string;
  userId: string | null;
  name: string;
  sex: Sex;
  birthDate: string;
  age: number;
  heightCm: number;
  weightKg: number;
  basePal: number;
  goal: Goal;
  exerciseFactor: number | null;
  teenView: TeenView;
  color: string | null;
  teen: boolean;
  editable: boolean;
}

export type ProfileInput = Omit<Profile, "id" | "age" | "teen" | "editable">;

export interface Targets {
  kcal: number;
  bmr: number;
  tee: number;
  proteinG: number;
  fatG: number;
  carbsG: number;
  fiberG: number;
  freeSugarMaxG: number;
  saltMaxG: number;
  waterMl: number;
  micro: Record<string, number>;
  bmrFormula: string;
  notes: string[];
}

export interface Food {
  id: string;
  source: string;
  name: string;
  brand: string | null;
  barcode: string | null;
  kcal: number;
  protein: number;
  fat: number;
  carbs: number;
  sugar: number | null;
  fiber: number | null;
  salt: number | null;
  nutrients: Record<string, number>;
}

export interface Amounts {
  kcal: number;
  protein: number;
  fat: number;
  carbs: number;
  sugar: number;
  fiber: number;
  salt: number;
  nutrients: Record<string, number>;
}

export interface Item {
  id: string;
  foodId: string | null;
  name: string;
  grams: number;
  amounts: Amounts;
}

export interface Entry {
  id: string;
  profileId: string;
  day: string;
  eatenAt: string;
  meal: MealType;
  source: string;
  note: string | null;
  items: Item[];
}

export interface DayView {
  day: string;
  entries: Entry[];
  totals: Amounts;
  targets: Targets;
}

export interface UserView {
  id: string;
  login: string;
  name: string;
  role: Role;
}
