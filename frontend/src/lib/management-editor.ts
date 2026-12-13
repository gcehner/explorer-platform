import type { TourDetail } from "./tour-types";

export const bikes = ["GRAVEL", "XC", "ALL_MOUNTAIN", "ENDURO"] as const;
export const surfaces = ["ASPHALT", "GRAVEL", "FOREST_ROAD", "SINGLETRACK", "DOUBLETRACK"] as const;
export type Field = { key: string; label: string; group: string; options?: readonly string[]; maxLength?: number; min?: number; max?: number; step?: number | "any"; type?: "textarea" | "date" | "duration" };
const ratingOptions = ["1", "2", "3", "4", "5"] as const;

export const ratingLabels: Readonly<Record<string, Readonly<Record<string, string>>>> = {
  physicalDifficulty: {
    "1": "Zelo lahka",
    "2": "Lahka",
    "3": "Srednje zahtevna",
    "4": "Zahtevna",
    "5": "Zelo zahtevna",
  },
  scenicRating: {
    "1": "Zelo nizka",
    "2": "Nizka",
    "3": "Srednja",
    "4": "Visoka",
    "5": "Zelo visoka",
  },
};

const basic = "Osnovni podatki", difficulty = "Zahtevnost in značilnosti";
export const fields: Field[] = [
  {key:"title", label:"Naziv ture", group:basic, maxLength:200},
  {key:"countryCode", label:"Država", group:basic, maxLength:2},
  {key:"mountainRange", label:"Gorovje", group:basic, maxLength:200},
  {key:"startLocation.name", label:"Ime izhodišča", group:basic, maxLength:200},
  {key:"startLocation.latitude", label:"Zemljepisna širina (°)", group:basic, min:-90, max:90, step:"any"},
  {key:"startLocation.longitude", label:"Zemljepisna dolžina (°)", group:basic, min:-180, max:180, step:"any"},
  {key:"tourDate", label:"Datum ture", group:basic, type:"date"},
  {key:"estimatedDuration.minimumHours", label:"Najkrajše trajanje", group:basic, type:"duration"},
  {key:"estimatedDuration.maximumHours", label:"Najdaljše trajanje", group:basic, type:"duration"},
  {key:"routeType", label:"Potek ture", group:basic, options:["LOOP","POINT_TO_POINT"]},
  {key:"youtubeVideoId", label:"ID videa YouTube", group:basic, maxLength:11},
  {key:"shortDescription", label:"Kratek opis", group:"Opisi", type:"textarea",maxLength:500},
  {key:"technicalDescription", label:"Tehnični opis", group:"Opisi", type:"textarea",maxLength:10000},
  {key:"technicalDifficulty", label:"Tehnična zahtevnost", group:difficulty,options:["S0","S1","S2","S3","S4","S5"]},
  {key:"physicalDifficulty", label:"Fizična zahtevnost", group:difficulty,options:ratingOptions,min:1,max:5},
  {key:"exposureRating", label:"Izpostavljenost", group:difficulty,options:["E1","E2","E3","E4"]},
  {key:"scenicRating", label:"Razglednost", group:difficulty,options:ratingOptions,min:1,max:5},
  {key:"carryingPercentage", label:"Nošenje ali potiskanje (%)", group:difficulty,min:0,max:100},
];
const durationFormatter = new Intl.NumberFormat("sl-SI", {
  minimumFractionDigits: 1,
  maximumFractionDigits: 1,
  useGrouping: false,
});

function parseDurationHours(value: string): number | undefined {
  const text = value.trim();
  // Check the decimal digits before conversion to avoid rounding an invalid increment.
  if (!/^(?:\d+(?:[,.](?:0+|50*))?|[,.]50*)$/.test(text)) return undefined;

  const hours = Number(text.replace(",", "."));
  return hours >= 0.5 && hours <= 999.5 ? hours : undefined;
}

export function normalizeDurationInput(value: string): string {
  const hours = parseDurationHours(value);
  return hours === undefined ? value : durationFormatter.format(hours);
}

export type Values = Record<string,string>;
const entries = (x: unknown): Record<string,unknown> => {
  if (!x || typeof x !== "object" || Array.isArray(x)) throw Error("Neveljavni podatki ture.");
  return x as Record<string,unknown>;
};
export function formValues(input: unknown): Values {
  const tour = entries(input);
  const values: Values = {};
  for (const {key,min,type} of fields) {
    const [parent,child] = key.split(".");
    const v = child && tour[parent] !== null ? entries(tour[parent])[child] : tour[parent];
    if (v !== null && (min === undefined && type !== "duration" ? typeof v !== "string" : typeof v !== "number" || !Number.isFinite(v))) throw Error("Neveljavno polje: "+key);
    const value = v === null ? "" : String(v);
    values[key] = type === "duration" ? normalizeDurationInput(value) : value;
  }
  if (!Array.isArray(tour.recommendedBikeTypes) || !Array.isArray(tour.surfaceComposition)) throw Error("Neveljavne značilnosti ture.");
  for (const b of tour.recommendedBikeTypes) if (!bikes.includes(b)) throw Error("Neveljavna vrsta kolesa.");
  for (const b of bikes) values['bike.'+b] = tour.recommendedBikeTypes.includes(b) ? "1" : "";
  for (const s of surfaces) values[s] = "";
  for (const share of tour.surfaceComposition) {
    if (!share || !surfaces.includes(share.surfaceType) || !Number.isInteger(share.percentage) || share.percentage<0 || share.percentage>100 || values[share.surfaceType]) throw Error("Neveljavna podlaga.");
    values[share.surfaceType] = String(share.percentage);
  }
  return values;
}
export function editorDetail(input: TourDetail, id: number) {
  if (input.id !== id || !["DRAFT","PUBLISHED"].includes(input.publicationStatus)) throw Error("Neveljaven odgovor za turo.");
  return {id,status:input.publicationStatus,values:formValues(input),statistics:input.statistics};
}
type EditorTour = ReturnType<typeof editorDetail>;
export function openEditor(saved: EditorTour) {
  return { saved, values: saved.values, editing: false, error: "", notice: "" };
}
type EditorEvent =
  | { type: "edit" | "cancel" | "clearMessages" }
  | { type: "change"; key: string; value: string }
  | { type: "saved" | "published" | "unpublished"; tour: EditorTour }
  | { type: "failed"; error: string };
export function editorReducer(state: ReturnType<typeof openEditor>, event: EditorEvent) {
  switch (event.type) {
    case "edit": return { ...state, editing: true, notice: "", error: "" };
    case "cancel": return openEditor(state.saved);
    case "change": return state.editing ? { ...state, values: { ...state.values, [event.key]: event.value }, error: "" } : state;
    case "clearMessages": return { ...state, error: "", notice: "" };
    case "unpublished": return { ...openEditor(event.tour), notice: "Objava ture je umaknjena." };
    case "published": return { ...openEditor(event.tour), notice: "Tura je objavljena." };
    case "saved": return { ...openEditor(event.tour), notice: "Spremembe so shranjene." };
    case "failed": return { ...state, error: event.error };
  }
}
export function changedGroups(original: Values, current: Values): Record<string,Values> {
  const groups: Record<string,Values> = {};
  for (const [group,keys] of [
    ...Array.from(new Set(fields.map(f=>f.key.split(".")[0]))).map(g=>[g,fields.filter(f=>f.key.split(".")[0]===g).map(f=>f.key)] as const),
    ["recommendedBikeTypes",bikes.map(b=>"bike."+b)] as const, ["surfaceComposition",surfaces] as const
  ]) {
    const values = Object.fromEntries(keys.map((key) => [
      key,
      group === "estimatedDuration" ? normalizeDurationInput(current[key]) : current[key],
    ]));
    if (keys.some((key) => values[key] !== original[key])) groups[group] = values;
  }
  return groups;
}
export function buildPatch(changes: unknown) {
  const patch: Record<string,unknown> = {};
  for (const [group,raw] of Object.entries(entries(changes))) {
    const data = entries(raw);
    const defs = fields.filter(f=>f.key.split(".")[0]===group);
    const keys = group==="surfaceComposition" ? surfaces : group==="recommendedBikeTypes" ? bikes.map(b=>"bike."+b) : defs.map(f=>f.key);
    if (!keys.length || keys.length!==Object.keys(data).length || keys.some(k=>typeof data[k]!=="string")) throw Error("Neveljavna polja spremembe.");
    if (group==="recommendedBikeTypes") {
      if (bikes.some(k=>data['bike.'+k]!=="" && data['bike.'+k]!=="1")) throw Error("Neveljavna izbira koles.");
      patch[group]=bikes.filter(k=>data['bike.'+k]==="1"); continue;
    }
    if (group==="surfaceComposition") {
      patch[group]=surfaces.filter(k=>data[k]!=="").map(k=>{
        const percentage=Number(data[k]);
        if (!String(data[k]).trim() || !Number.isInteger(percentage)||percentage<0||percentage>100) throw Error("Delež podlage mora biti celo število od 0 do 100.");
        return {surfaceType:k,percentage};
      }); continue;
    }
    const nested: Record<string,unknown> = {};
    for (const f of defs) {
      const v=String(data[f.key]).trim();
      const invalid=()=>Error("Preverite polje: "+f.label+".");
      if ((!v && group!=="youtubeVideoId") || (f.maxLength && v.length>f.maxLength) || (f.options && !f.options.includes(v))) throw invalid();
      let value: string|number|null = v || null;
      if (f.type === "duration") {
        const hours = parseDurationHours(v);
        if (hours === undefined) throw invalid();
        value = hours;
      }
      if (f.min!==undefined) {
        value=Number(v);
        if (!Number.isFinite(value)||value<f.min||value>f.max!||(f.step!=="any" && !Number.isInteger(value/(f.step??1)))) throw invalid();
      }
      if (group === "countryCode") {
        if (!/^[a-z]{2}$/i.test(v)) throw invalid();
        value = v.toUpperCase();
      }
      if (group==="youtubeVideoId" && v && !/^[\w-]{11}$/.test(v)) throw invalid();
      if (group==="tourDate" && (!/^\d{4}-\d{2}-\d{2}$/.test(v)||!Number.isFinite(Date.parse(v))||new Date(v).toISOString().slice(0,10)!==v)) throw invalid();
      const child=f.key.split(".")[1];
      if (child) nested[child]=value; else patch[group]=value;
    }
    if (group==="estimatedDuration" && Number(nested.minimumHours)>Number(nested.maximumHours)) throw Error("Najdaljše trajanje mora biti vsaj enako najkrajšemu.");
    if (Object.keys(nested).length) patch[group]=nested;
  }
  return patch;
}
