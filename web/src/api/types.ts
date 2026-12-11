export type Role = "ADMIN" | "MEMBER";
export type Sex = "MALE" | "FEMALE";
export type Goal = "MAINTAIN" | "LOSE" | "GAIN";
export type TeenView = "FULL" | "NO_NUMBERS" | "HABITS";
/** The key of a meal of a profile's day: BREAKFAST, LUNCH, DINNER, SNACK or one the person added (c…). */
export type MealType = string;
export const STANDARD_MEALS = ["BREAKFAST", "LUNCH", "DINNER", "SNACK"];

export interface MealSlot {
  key: string;
  /** null: the standard name of the key */
  name: string | null;
  /** "HH:MM" or "HH:MM:SS": from this time on new food goes here by default */
  startsAt: string | null;
}

export interface Me {
  id: string;
  login: string;
  name: string;
  role: Role;
  /** The signed-in person's own profile; null until the first-start questionnaire. */
  profileId: string | null;
}

export interface Profile {
  id: string;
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
  /** This is the signed-in person. */
  me: boolean;
  /** Set when the member signs in themselves. */
  login: string | null;
  /** Can manage the family. */
  parent: boolean;
}

export interface ProfileInput {
  self?: boolean;
  name: string;
  sex: Sex;
  birthDate: string;
  heightCm: number;
  weightKg: number;
  basePal: number;
  exerciseFactor: number | null;
  teenView: TeenView;
  color: string | null;
  /** Only when creating: the first answer of the goal questionnaire. */
  goal?: GoalInput;
}

export type Pace = "SLOW" | "NORMAL" | "FAST";
export type Focus = "MORE_PROTEIN" | "MORE_FIBER" | "LESS_SUGAR" | "LESS_SALT" | "MORE_VEGETABLES" | "SPORT" | "ROUTINE";
export const FOCUSES: Focus[] = ["MORE_PROTEIN", "MORE_FIBER", "MORE_VEGETABLES", "LESS_SUGAR", "LESS_SALT", "SPORT", "ROUTINE"];

export interface GoalInput {
  goal: Goal;
  pace: Pace;
  targetWeightKg: number | null;
  focus: Focus[];
  note?: string | null;
}

/** One answer of the goal questionnaire, in force until the next one, with how that period went. */
export interface GoalPeriod {
  id: string;
  startedOn: string;
  endedOn: string | null;
  current: boolean;
  goal: Goal;
  pace: Pace;
  targetWeightKg: number | null;
  focus: Focus[];
  note: string | null;
  days: number;
  loggedDays: number;
  targetKcal: number;
  avgKcal: number;
  targetProtein: number;
  avgProtein: number;
  targetFiber: number;
  avgFiber: number;
  maxSugar: number;
  avgSugar: number;
  weightStart: number | null;
  weightEnd: number | null;
}

export interface Estimate {
  kcal: number;
  protein: number;
  fat: number;
  carbs: number;
  sugar: number;
  fiber: number;
  salt: number;
}

export interface RecognizedItem {
  name: string;
  grams: number;
  confidence: number;
  food: Food | null;
  estimate: Estimate;
}

export interface Recognition {
  items: RecognizedItem[];
  comment: string | null;
  photoIds: string[];
}

export type ItemInput = { foodId: string; grams: number } | { estimate: Estimate & { name: string }; grams: number };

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
  prompt: string | null;
  photoIds: string[];
  items: Item[];
}

export interface DayView {
  day: string;
  meals: MealSlot[];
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
