import assert from "node:assert/strict";
import test from "node:test";
import { readFileSync } from "node:fs";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import ts from "typescript";
import { confirmTourPublication, publicationIssues } from "../src/lib/tour-publication.ts";
import { getCountryOptions } from "../src/lib/tour-format.ts";
import {fields, editorDetail, openEditor, editorReducer, changedGroups, buildPatch, normalizeDurationInput} from "../src/lib/management-editor.ts";

const dto = Object.fromEntries(fields.map(f=>[f.key.split(".")[0],null]));
Object.assign(dto,{id:5,publicationStatus:"DRAFT",statistics:null,recommendedBikeTypes:["XC"],surfaceComposition:[],youtubeVideoId:"abcdefghijk"});
const initial=editorDetail(dto,5);
const payload=overrides=>buildPatch(changedGroups(initial.values,{...initial.values,...overrides}));

test("loads incomplete drafts without defaults and rejects inconsistent detail",()=>{
  assert.equal(initial.values.title,"");
  assert.equal(initial.values["bike.XC"],"1");
  assert.throws(()=>editorDetail(dto,6));
  assert.throws(()=>editorDetail({...dto,physicalDifficulty:false},5));
});
test("builds only changed editorial attributes, including zero and explicit clears",()=>{
  assert.deepEqual(payload({}),{});
  assert.deepEqual(payload({title:" Test ",carryingPercentage:"0",youtubeVideoId:"","bike.XC":""}),{
    title:"Test",carryingPercentage:0,youtubeVideoId:null,recommendedBikeTypes:[]
  });
  assert.throws(()=>buildPatch({statistics:{}}));
  assert.throws(()=>payload({routeType:"UNKNOWN"}));
  assert.deepEqual(payload({routeType:"LOOP",GRAVEL:"1"}).routeType,"LOOP");
});
test("replaces nested objects atomically and allows partial draft surface totals",()=>{
  assert.throws(()=>payload({"startLocation.name":"Preval"}));
  assert.deepEqual(payload({"estimatedDuration.minimumHours":"1","estimatedDuration.maximumHours":"1.5"}),{estimatedDuration:{minimumHours:1,maximumHours:1.5}});
  assert.deepEqual(payload({ASPHALT:"0",SINGLETRACK:"30"}).surfaceComposition,[{surfaceType:"ASPHALT",percentage:0},{surfaceType:"SINGLETRACK",percentage:30}]);
  assert.throws(()=>payload({ASPHALT:"101"}));
});
test("localizes complete durations and preserves blank, intermediate, and invalid input", () => {
  for (const [input, expected] of [["3", "3,0"], ["3.5", "3,5"], ["3,5", "3,5"], ["4.0", "4,0"], [",5", "0,5"]]) {
    assert.equal(normalizeDurationInput(input), expected);
  }
  for (const input of ["", "3,", "3.", "3,2", "0", "1000", "3.50000000000000001"]) {
    assert.equal(normalizeDurationInput(input), input);
  }
  assert.equal(initial.values["estimatedDuration.minimumHours"], "");
  assert.equal(initial.values["estimatedDuration.maximumHours"], "");
});

test("serializes duration hours as JSON numbers and validates the whole range", () => {
  const minimum = "estimatedDuration.minimumHours";
  const maximum = "estimatedDuration.maximumHours";
  assert.equal(JSON.stringify(payload({[minimum]: "3,5", [maximum]: "4.0"})),
    '{"estimatedDuration":{"minimumHours":3.5,"maximumHours":4}}');
  for (const invalid of ["", "0", "3,2", "1000", "4,5", "3.50000000000000001"]) {
    assert.throws(() => payload({[minimum]: invalid, [maximum]: "4"}));
  }

  const saved = editorDetail({...dto, estimatedDuration: {minimumHours: 3, maximumHours: 4}}, 5);
  assert.equal(saved.values[minimum], "3,0");
  assert.equal(saved.values[maximum], "4,0");
  assert.deepEqual(changedGroups(saved.values, {...saved.values, [minimum]: "3.00"}), {});
  const view = openEditor(saved);
  const edit = editorReducer(view, {type: "edit"});
  const changed = editorReducer(edit, {type: "change", key: minimum, value: "3,5"});
  assert.deepEqual(editorReducer(changed, {type: "cancel"}), view);
});

test("edit, error, cancel and authoritative save transitions",()=>{
  const view=openEditor(initial);
  assert.equal(view.editing,false);
  const edit=editorReducer(view,{type:"edit"});
  const dirty=editorReducer(edit,{type:"change",key:"title",value:"Preval"});
  const failed=editorReducer(dirty,{type:"failed",error:"Napaka"});
  assert.equal(failed.editing,true);
  assert.equal(failed.values.title,"Preval");
  assert.deepEqual(editorReducer(failed,{type:"cancel"}),view);
  const saved=editorReducer(dirty,{type:"saved",tour:editorDetail({...dto,title:"Preval"},5)});
  assert.equal(saved.editing,false);
  assert.deepEqual(changedGroups(saved.saved.values,saved.values),{});
  const publishedView = openEditor({...initial, status: "PUBLISHED"});
  const publishedEdit = editorReducer(publishedView, {type:"edit"});
  assert.equal(publishedEdit.editing, true);
  assert.deepEqual(editorReducer(publishedEdit, {type:"cancel"}), publishedView);
});

test("management actions guard production and handle backend success and rejection", async (t) => {
  const { registerHooks } = await import("node:module");
  const targets = {
    "@/lib/tour-publication": new URL("../src/lib/tour-publication.ts", import.meta.url).href,
    "@/lib/management-access": new URL("../src/lib/management-access.ts", import.meta.url).href,
    "@/lib/management-editor": new URL("../src/lib/management-editor.ts", import.meta.url).href,
    "@/lib/tour-api": "data:text/javascript,export const getBackendBaseUrl=()=>'http://fixture.invalid'; export class TourApiError extends Error {}; export const getManagementTour=(id)=>fetch('http://fixture.invalid/api/management/tours/'+id).then(response=>response.json())",
    "next/cache": "data:text/javascript,export const paths=[]; export const revalidatePath=(path)=>paths.push(path)",
  };
  const hooks = registerHooks({
    resolve(specifier, context, next) {
      return targets[specifier] ? {url: targets[specifier], shortCircuit: true} : next(specifier, context);
    },
  });
  const previous = process.env.NODE_ENV;
  t.after(() => {
    hooks.deregister();
    if (previous === undefined) delete process.env.NODE_ENV;
    else process.env.NODE_ENV = previous;
  });
  const { saveTour, checkTourPublication, publishTour, unpublishTour } = await import("../src/app/management/tours/[id]/actions.ts");
  const { paths } = await import("next/cache");
  const request = t.mock.method(globalThis, "fetch", async (url, options) => {
    assert.equal(url, "http://fixture.invalid/api/management/tours/5");
    assert.equal(options.method, "PATCH");
    assert.deepEqual(JSON.parse(options.body), {title: "Preval"});
    return Response.json({...dto, title: "Preval"});
  });
  const change = {title: {title: "Preval"}};
  process.env.NODE_ENV = "production";
  assert.ok((await saveTour(5, change)).error);
  assert.ok((await checkTourPublication(5)).error);
  assert.ok((await publishTour(5)).error);
  assert.ok((await unpublishTour(5)).error);
  assert.ok((await saveTour(5, change, true)).error);
  assert.equal(request.mock.callCount(), 0);
  process.env.NODE_ENV = "test";
  assert.equal((await saveTour(5, change)).tour.values.title, "Preval");
  request.mock.mockImplementation(async () => Response.json({message:"Invalid field"}, {status:422}));
  assert.match((await saveTour(5, change)).error, /Invalid field/);
  assert.equal(request.mock.callCount(), 2);

  const draft = {...dto, elevationProfile: [], photos: [], coverPhotoId: null};
  request.mock.mockImplementation(async (url, options) => {
    assert.equal(url, "http://fixture.invalid/api/management/tours/5");
    assert.equal(options, undefined);
    return Response.json(draft);
  });
  assert.ok((await checkTourPublication(5)).issues.some((issue) => issue.startsWith("Podlaga")));

  request.mock.mockImplementation(async (url, options) => {
    assert.equal(url, "http://fixture.invalid/api/management/tours/5/publish");
    assert.equal(options.method, "POST");
    return Response.json({...draft, title:"Preval", publicationStatus:"PUBLISHED", publishedAt:"2026-12-11T12:00:00Z"});
  });
  const result = await publishTour(5);
  assert.equal(result.tour.status, "PUBLISHED");
  const published = editorReducer(openEditor(initial), {type:"published", tour:result.tour});
  assert.equal(published.editing, false);
  assert.equal(published.notice, "Tura je objavljena.");

  request.mock.mockImplementation(async () => Response.json({message:"GPX track is required before publication."}, {status:422}));
  assert.match((await publishTour(5)).error, /Datoteka GPX/);
  request.mock.mockImplementation(async () => Response.json(draft));
  assert.match((await publishTour(5)).error, /nepričakovan odgovor/);

  const full = {
    ...draft, title:"Before", mountainRange:"Karavanke", countryCode:"SI",
    startLocation:{name:"Preval", latitude:46, longitude:14},
    shortDescription:"Kratek opis", technicalDescription:"Tehnični opis",
    statistics:{distanceKm:20}, estimatedDuration:{minimumHours:2, maximumHours:3},
    tourDate:"2026-12-11", routeGeometry:{type:"LineString", coordinates:[[14,46],[15,46]]},
    technicalDifficulty:"S0", physicalDifficulty:1, exposureRating:"E1", scenicRating:1,
    carryingPercentage:0, routeType:"LOOP",
    surfaceComposition:[{surfaceType:"GRAVEL", percentage:100}],
    elevationProfile:[{distanceKm:0, elevationMeters:500}],
    publicationStatus:"PUBLISHED", publishedAt:"2026-12-11T12:00:00Z",
  };
  const relevantPaths = ["/management/tours", "/management/tours/5", "/management/tours/5/preview", "/mtb/5", "/mtb", "/"];
  paths.length = 0;
  let writes = 0;
  request.mock.mockImplementation(async (_url, options) => {
    if (options?.method === "PATCH") {
      writes++;
      return Response.json({...full, ...JSON.parse(options.body)});
    }
    return Response.json(full);
  });
  assert.match((await saveTour(5, {surfaceComposition:{ASPHALT:"",GRAVEL:"90",FOREST_ROAD:"",SINGLETRACK:"",DOUBLETRACK:""}}, true)).error, /100 %/);
  assert.equal(writes, 0);
  assert.deepEqual(paths, []);
  const edited = await saveTour(5, change, true);
  assert.equal(edited.tour.status, "PUBLISHED");
  assert.equal(edited.tour.values.title, "Preval");
  assert.equal(writes, 1);
  assert.deepEqual(paths, relevantPaths);

  paths.length = 0;
  request.mock.mockImplementation(async (_url, options) => options?.method === "PATCH"
    ? Response.json({message:"Invalid field"}, {status:422}) : Response.json(full));
  assert.match((await saveTour(5, change, true)).error, /Invalid field/);
  assert.deepEqual(paths, []);

  request.mock.mockImplementation(async (url, options) => {
    assert.equal(url, "http://fixture.invalid/api/management/tours/5/unpublish");
    assert.equal(options.method, "POST");
    return Response.json({...full, publicationStatus:"DRAFT", publishedAt:null});
  });
  const resultAfterWithdrawal = await unpublishTour(5);
  const unpublished = editorReducer(published, {type:"unpublished", tour:resultAfterWithdrawal.tour});
  assert.equal(unpublished.saved.status, "DRAFT");
  assert.equal(unpublished.editing, false);
  assert.match(unpublished.notice, /umaknjena/);
  assert.deepEqual(paths, relevantPaths);
  paths.length = 0;
  request.mock.mockImplementation(async () => Response.json({message:"Unavailable"}, {status:503}));
  assert.match((await unpublishTour(5)).error, /Unavailable/);
  assert.deepEqual(paths, []);
});

test("uses all ISO country codes with Slovenian labels sorted by Slovenian collation", () => {
  const countries = getCountryOptions();
  const collator = new Intl.Collator("sl");
  assert.equal(new Set(countries.map(({ value }) => value)).size, 249);
  assert.deepEqual(countries.find(({ value }) => value === "SI"), {value: "SI", label: "Slovenija"});
  assert.deepEqual(countries.find(({ value }) => value === "AT"), {value: "AT", label: "Avstrija"});
  assert.ok(countries.every(({ value }, i) => /^[A-Z]{2}$/.test(value) &&
    (i === 0 || collator.compare(countries[i - 1].label, countries[i].label) <= 0)));
});

test("preserves blank and legacy country values and sends uppercase codes and integer ratings", () => {
  for (const key of ["countryCode", "physicalDifficulty", "scenicRating", "routeType"]) {
    assert.equal(initial.values[key], "");
  }
  const legacy = editorDetail({...dto, countryCode: "YU"}, 5).values;
  assert.equal(legacy.countryCode, "YU");
  assert.deepEqual(buildPatch(changedGroups(legacy, {...legacy, title: "Preval"})), {title: "Preval"});
  assert.deepEqual(payload({countryCode: "si", physicalDifficulty: "5", scenicRating: "1"}), {
    countryCode: "SI", physicalDifficulty: 5, scenicRating: 1
  });
  assert.throws(() => payload({physicalDifficulty: "2.5"}));
  assert.throws(() => payload({scenicRating: "6"}));
});

test("renders blanks, zero, country and rating options inside read-only View fieldsets", async (t) => {
  const { registerHooks } = await import("node:module");
  const formUrl = new URL("../src/app/management/tours/%5Bid%5D/tour-form.tsx", import.meta.url);
  const links = import.meta.resolve("next/link.js");
  const action = "data:text/javascript,export function checkTourPublication(){}; export function publishTour(){}; export function unpublishTour(){}; export function saveTour(){throw Error('Unexpected save')}";
  const hooks = registerHooks({
    resolve(specifier, context, next) {
      if (context.parentURL === formUrl.href) {
        if (specifier === "next/link") return {url: links, shortCircuit: true};
        if (specifier === "./actions") return {url: action, shortCircuit: true};
        if (specifier.startsWith("@/lib/")) {
          return {url: new URL("../src/" + specifier.slice(2) + ".ts", import.meta.url).href, shortCircuit: true};
        }
      }
      return next(specifier, context);
    },
    load(url, context, next) {
      if (url !== formUrl.href) return next(url, context);
      const {outputText} = ts.transpileModule(readFileSync(formUrl, "utf8"), {
        compilerOptions: {jsx: ts.JsxEmit.ReactJSX, module: ts.ModuleKind.ESNext},
      });
      return {format: "module", source: outputText, shortCircuit: true};
    },
  });
  t.after(() => hooks.deregister());
  const {TourForm} = await import(formUrl.href);
  const render = (values) => renderToStaticMarkup(createElement(TourForm, {initial: editorDetail(values, 5)}));
  const blank = render(dto);
  assert.match(blank, /target="_blank" rel="noopener" href="\/management\/tours\/5\/preview">Predogled/);
  assert.match(blank, />Objavi<\/button>/);
  assert.doesNotMatch(blank, /placeholder=|>—<|value="—"/);
  assert.match(blank, /Država<select[^>]*><option value="" selected=""><\/option>/);
  assert.match(blank, /Fizična zahtevnost<select[^>]*><option value="" selected=""><\/option>/);
  assert.match(blank, /Razglednost<select[^>]*><option value="" selected=""><\/option>/);
  assert.match(blank, /Najkrajše trajanje<span[^>]*><input[^>]*inputMode="decimal"[^>]*value=""/i);
  assert.match(blank, /Vnos v urah, s korakom 0,5 h\./);
  assert.match(blank, /Naziv ture<input[^>]*value=""/);
  assert.match(blank, /Vzpon<input[^>]*readOnly=""[^>]*value=""/);
  assert.equal(Array.from(blank.matchAll(/<fieldset disabled=""[^>]*>/g)).length, 5);

  const populated = render({
    ...dto, publicationStatus: "PUBLISHED", countryCode: "SI", physicalDifficulty: 3,
    scenicRating: 5, carryingPercentage: 0, estimatedDuration: {minimumHours: 3, maximumHours: 3.5}, statistics: {totalAscentMeters: 0},
  });
  assert.match(populated, /<option value="SI" selected="">Slovenija<\/option>/);
  assert.match(populated, /<option value="3" selected="">3 – Srednje zahtevna<\/option>/);
  assert.match(populated, /<option value="5" selected="">5 – Zelo visoka<\/option>/);
  assert.match(populated, /Nošenje ali potiskanje \(%\)<input[^>]*value="0"/);
  assert.match(populated, /Najkrajše trajanje<span[^>]*><input[^>]*value="3,0"\/><span aria-hidden="true">h<\/span>/);
  assert.match(populated, /Najdaljše trajanje<span[^>]*><input[^>]*value="3,5"/);
  assert.match(populated, /Vzpon<input[^>]*value="0 m"/);
  assert.match(populated, />Uredi</);
  assert.match(populated, />Javna stran</);
  assert.match(populated, /<dialog[^>]*aria-labelledby="unpublish-title"[^>]*>/);
  const dialog = populated.slice(populated.indexOf("<dialog"));
  assert.match(dialog, /<form[^>]*method="dialog"/);
  assert.match(dialog, /<button[^>]*type="submit"[^>]*>Prekliči<\/button>/);
  assert.match(dialog, /<button[^>]*type="button"[^>]*>Umakni objavo/);
  assert.doesNotMatch(populated, />Objavi<|>Predogled</);
  assert.match(render({...dto, countryCode: "YU"}), /<option value="YU" selected="">[^<]+<\/option>/);
});

test("publication readiness allows zero carrying, no media, and a nonempty profile", () => {
  const complete = {
    ...dto, title: "Preval", mountainRange:"Karavanke", countryCode:"SI",
    startLocation:{name:"Preval", latitude:46, longitude:14},
    shortDescription:"Kratek opis", technicalDescription:"Tehnični opis",
    statistics:{distanceKm:20}, estimatedDuration:{minimumHours:2, maximumHours:3},
    tourDate:"2026-12-11", routeGeometry:{type:"LineString", coordinates:[[14,46],[15,46]]},
    technicalDifficulty:"S0", physicalDifficulty:1, exposureRating:"E1", scenicRating:1,
    carryingPercentage:0, routeType:"LOOP", coverPhotoId:null, photos:[], youtubeVideoId:null,
    surfaceComposition:[{surfaceType:"GRAVEL", percentage:100}],
    elevationProfile:[{distanceKm:0, elevationMeters:500}],
  };
  assert.deepEqual(publicationIssues(complete), []);
  const issues = publicationIssues({...complete, title:null, coverPhotoId:99, elevationProfile:[]});
  assert.deepEqual(issues.map((issue) => issue.split(" – ")[0]), ["Naziv ture", "Višinski profil", "Naslovna fotografija"]);
});

test("canceling the publication confirmation performs no write", async (t) => {
  const publish = t.mock.fn(async () => ({status:"PUBLISHED"}));
  assert.equal(await confirmTourPublication("Preval", (message) => {
    assert.match(message, /»Preval«.*javno dostopna/);
    return false;
  }, publish), undefined);
  assert.equal(publish.mock.callCount(), 0);
  assert.deepEqual(await confirmTourPublication("Preval", () => true, publish), {status:"PUBLISHED"});
  assert.equal(publish.mock.callCount(), 1);
});
