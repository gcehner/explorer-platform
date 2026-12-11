import type {
  BikeType,
  RouteType,
  SurfaceType,
} from "@/lib/tour-types";

const decimalFormatter = new Intl.NumberFormat("sl-SI", {
  maximumFractionDigits: 1,
});

const integerFormatter = new Intl.NumberFormat("sl-SI", {
  maximumFractionDigits: 0,
});

export function formatDecimal(value: number): string {
  return decimalFormatter.format(value);
}

export function formatInteger(value: number): string {
  return integerFormatter.format(value);
}

export function formatRouteType(value: RouteType): string {
  return value === "LOOP" ? "Krožna" : "Od točke do točke";
}

const bikeTypeLabels: Record<BikeType, string> = {
  GRAVEL: "Gravel",
  XC: "Cross-country",
  ALL_MOUNTAIN: "All Mountain",
  ENDURO: "Enduro",
};

export function formatBikeType(value: BikeType): string {
  return bikeTypeLabels[value];
}

const surfaceTypeLabels: Record<SurfaceType, string> = {
  ASPHALT: "Asfalt",
  GRAVEL: "Makadam",
  FOREST_ROAD: "Gozdna cesta",
  SINGLETRACK: "Singletrack",
  DOUBLETRACK: "Dvokolesnica",
};

export function formatSurfaceType(value: SurfaceType): string {
  return surfaceTypeLabels[value];
}

const countryNames = new Intl.DisplayNames(["sl"], { type: "region" });

export function formatCountry(countryCode: string): string {
  try {
    return (
      countryNames.of(countryCode) ??
      countryCode
    );
  } catch {
    return countryCode;
  }
}

// ISO 3166-1 alpha-2 assignments, from java.util.Locale.getISOCountries().
const isoCountryCodes = (
  "AD AE AF AG AI AL AM AO AQ AR AS AT AU AW AX AZ BA BB BD BE BF BG BH BI BJ BL BM BN BO BQ BR BS BT BV BW BY BZ " +
  "CA CC CD CF CG CH CI CK CL CM CN CO CR CU CV CW CX CY CZ DE DJ DK DM DO DZ EC EE EG EH ER ES ET FI FJ FK FM FO FR " +
  "GA GB GD GE GF GG GH GI GL GM GN GP GQ GR GS GT GU GW GY HK HM HN HR HT HU ID IE IL IM IN IO IQ IR IS IT JE JM JO " +
  "JP KE KG KH KI KM KN KP KR KW KY KZ LA LB LC LI LK LR LS LT LU LV LY MA MC MD ME MF MG MH MK ML MM MN MO MP MQ MR " +
  "MS MT MU MV MW MX MY MZ NA NC NE NF NG NI NL NO NP NR NU NZ OM PA PE PF PG PH PK PL PM PN PR PS PT PW PY QA RE RO " +
  "RS RU RW SA SB SC SD SE SG SH SI SJ SK SL SM SN SO SR SS ST SV SX SY SZ TC TD TF TG TH TJ TK TL TM TN TO TR TT TV " +
  "TW TZ UA UG UM US UY UZ VA VC VE VG VI VN VU WF WS YE YT ZA ZM ZW"
).split(" ");

export function getCountryOptions() {
  const collator = new Intl.Collator("sl");
  return isoCountryCodes
    .map((value) => ({ value, label: formatCountry(value) }))
    .sort((a, b) => collator.compare(a.label, b.label));
}
