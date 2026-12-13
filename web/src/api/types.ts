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
  /** The family's name: each family on the server sees only its own people and foods. */
  family: string;
  familyId: string;
  /** Runs the server: AI model and usage, families. */
  owner: boolean;
  /** Everyone in the header chips (true), or only the person's own profile. */
  showFamily: boolean;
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
export type Focus = "MORE_PROTEIN" | "MORE_FIBER" | "LESS_SUGAR" | "LESS_SALT" | "MORE_VEGETABLES" | "SPORT" | "ROUTINE" | "BREASTFEEDING" | "CAFFEINE";
export const FOCUSES: Focus[] = ["MORE_PROTEIN", "MORE_FIBER", "MORE_VEGETABLES", "LESS_SUGAR", "LESS_SALT", "CAFFEINE", "BREASTFEEDING", "SPORT", "ROUTINE"];
/** foods.nutrients key of caffeine, mg */
export const CAFFEINE = "caffeine_mg";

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
  /** mg per 100 g; null when none */
  caffeine?: number | null;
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
  /** EFSA: 400 mg, 200 while breastfeeding, about 3 mg/kg under 18 */
  caffeineMaxMg: number;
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

export interface StatTarget {
  kcal: number;
  protein: number;
  fat: number;
  carbs: number;
  fiber: number;
  sugarMax: number;
  saltMax: number;
  waterMl: number;
}

export interface StatDay {
  date: string;
  logged: boolean;
  /** At least half the day's kcal logged: only these count in averages. */
  full: boolean;
  kcal: number;
  protein: number;
  fat: number;
  carbs: number;
  fiber: number;
  sugar: number;
  salt: number;
  waterMl: number;
  target: StatTarget;
  firstAt: string | null;
  lastAt: string | null;
  kcalAfter21: number;
  kcalHit: boolean;
}

export interface StatAvg {
  kcal: number;
  protein: number;
  fat: number;
  carbs: number;
  fiber: number;
  sugar: number;
  salt: number;
  waterMl: number;
  target: StatTarget;
}

export interface Source {
  name: string;
  amount: number;
  share: number;
}

export interface MealStat {
  key: string;
  name: string | null;
  days: number;
  avgKcal: number;
  avgProtein: number;
  avgFiber: number;
  avgSugar: number;
  share: number;
  avgTime: string | null;
}

export interface Weight {
  date: string;
  kg: number;
}

export interface Stats {
  from: string;
  to: string;
  days: StatDay[];
  loggedDays: number;
  fullDays: number;
  avg: StatAvg;
  hit: { kcal: number; protein: number; fiber: number; sugarOver: number; saltOver: number };
  streak: { current: number; best: number; today: boolean };
  meals: MealStat[];
  top: { kcal: Source[]; sugar: Source[]; fiber: Source[]; protein: Source[] };
  weightHidden: boolean;
  weights: Weight[];
  targetWeightKg: number | null;
  goal: Goal;
  prev: StatAvg | null;
  prevFullDays: number;
}

export type TipVariant = "self" | "teen" | "parent" | "habits";

export interface Tip {
  key: string;
  scope: "DAY" | "WEEK";
  tone: "POSITIVE" | "NUDGE" | "CARE";
  priority: number;
  variant: TipVariant;
  params: Record<string, string | number>;
}

export interface WaterView {
  day: string;
  ml: number;
  targetMl: number;
}

export interface FamilyMember {
  profileId: string;
  name: string;
  color: string | null;
  age: number;
  self: boolean;
  teenView: TeenView;
  kcal: number;
  targetKcal: number;
  protein: number;
  targetProtein: number;
  fiber: number;
  targetFiber: number;
  waterMl: number;
  targetWaterMl: number;
  lastAt: string | null;
  logged: boolean;
  streak: number;
  weekFullDays: number;
  weekKcalHit: number;
  topTip: Tip | null;
}

export interface Frequent {
  foodId: string;
  name: string;
  grams: number;
  kcal: number;
  count: number;
  lastOn: string;
}

export interface LastMeal {
  day: string;
  meal: string;
  kcal: number;
  names: string[];
}

export interface WeekReview {
  from: string;
  to: string;
  review: { title: string; good: string; steps: string[]; idea: string };
  createdAt: string;
}

export interface Favorite {
  food: Food;
  grams: number;
  dish: boolean;
}

export interface DishIngredient {
  foodId: string;
  name: string;
  grams: number;
}

export interface Dish {
  id: string;
  name: string;
  ingredients: DishIngredient[];
  cookedGrams: number | null;
  portionGrams: number;
  food: Food;
  mine: boolean;
  updatedAt: string;
}

export interface DishInput {
  name: string;
  ingredients: { foodId: string; grams: number }[];
  cookedGrams: number | null;
  portionGrams: number;
}

export interface AskMessage {
  fromPerson: boolean;
  text: string;
}

export interface Proposal {
  kind: "SET_GRAMS" | "DELETE_ITEM" | "MOVE_ENTRY" | "SET_GOAL";
  /** SET_GOAL: the whole new goal setting, applied as a new goal period from today */
  goal: GoalInput | null;
  entryId: string;
  itemId: string | null;
  label: string;
  fromGrams: number;
  grams: number;
  meal: string | null;
  fromMeal: string;
}

export interface AskReply {
  reply: string;
  proposals: Proposal[];
}

// --- the meal planner ---------------------------------------------------------------------------------------------

export type PlanMeal = "BREAKFAST" | "LUNCH" | "DINNER" | "SNACK";
export const PLAN_MEALS: PlanMeal[] = ["BREAKFAST", "LUNCH", "DINNER", "SNACK"];

export interface PlanIngredient {
  name: string;
  grams: number;
  atHome?: boolean;
  /** the fridge item it is taken from (its id) */
  fridge?: string;
  fridgeId?: string | null;
}

/** grams null: this person should not eat now (their day is full) */
export interface PlanPortion {
  profileId: string;
  name: string;
  grams: number | null;
  entryId: string | null;
}

/** A dish the planner proposes; values per 100 g of the finished dish */
export interface PlanDish {
  name: string;
  kcal100: number;
  protein100: number;
  fat100: number;
  carbs100: number;
  sugar100: number;
  fiber100: number;
  salt100: number;
  ingredients: PlanIngredient[];
  yieldGrams: number;
  why: string | null;
  portions: PlanPortion[];
}

export interface PlanNow {
  dishes: PlanDish[];
  home: { name: string; grams: number }[];
  comment: string | null;
}

export interface PlanItem {
  id: string;
  day: string;
  meal: PlanMeal;
  name: string;
  kcal100: number;
  protein100: number;
  fat100: number;
  carbs100: number;
  fiber100: number;
  ingredients: PlanIngredient[];
  yieldGrams: number;
  note: string | null;
  portions: PlanPortion[];
  /** after "eaten": what ran out in the fridge */
  ranOut?: string[] | null;
}

export interface PlanPersonDay {
  profileId: string;
  name: string;
  plannedKcal: number;
  expectedKcal: number;
  status: "LOW" | "OK" | "HIGH";
}

export interface ShoppingItem {
  id: string;
  name: string;
  grams: number | null;
  done: boolean;
}

export interface PlanJob {
  id: string;
  status: "RUNNING" | "DONE" | "FAILED";
  error: string | null;
  comment: string | null;
}

export interface PlanView {
  from: string;
  to: string;
  items: PlanItem[];
  days: { day: string; people: PlanPersonDay[] }[];
  shopping: ShoppingItem[];
  job: PlanJob | null;
}

export interface Prefs {
  dislikes: string;
  likes: string;
}

// --- fridge ---------------------------------------------------------------------------------------------------------

export type FridgeUnit = "g" | "ml" | "pcs";
export const FRIDGE_UNITS: FridgeUnit[] = ["g", "ml", "pcs"];

export interface FridgeItem {
  id: string;
  name: string;
  /** null: there is some, amount unknown */
  qty: number | null;
  unit: FridgeUnit;
  gramsPerUnit: number | null;
  expires: string | null;
  /** the date is the AI's guess */
  approx: boolean;
  daysLeft: number | null;
}

export interface FridgeSoon {
  id: string;
  name: string;
  daysLeft: number;
}

export interface FridgeView {
  items: FridgeItem[];
  soon: FridgeSoon[];
}

export interface FridgeChange {
  kind: "ADD" | "UPDATE" | "GONE";
  id: string | null;
  name: string;
  from: number | null;
  qty: number | null;
  unit: FridgeUnit;
  gramsPerUnit: number | null;
  expires: string | null;
  approx: boolean;
  tick: boolean;
}

export interface FridgeScan {
  changes: FridgeChange[];
  comment: string | null;
}

export interface FridgeIdea {
  name: string;
  why: string | null;
}

export interface FridgeItemInput {
  name: string;
  qty: number | null;
  unit: FridgeUnit;
  gramsPerUnit: number | null;
  expires: string | null;
}
