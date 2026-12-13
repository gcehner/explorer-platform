"use client";
import Link from "next/link";
import { useState,useRef,useEffect,useReducer } from "react";
import { fields,bikes,surfaces,ratingLabels,changedGroups,buildPatch,normalizeDurationInput,editorReducer,openEditor,type editorDetail } from "@/lib/management-editor";
import { formatBikeType,formatSurfaceType,formatRouteType,formatCountry,getCountryOptions } from "@/lib/tour-format";
import { confirmTourPublication } from "@/lib/tour-publication";
import { managementStatusLabel } from "@/lib/management-tour-list";
import { checkTourPublication, publishTour, saveTour, unpublishTour } from "./actions";

const control="block w-full rounded-md border border-stone-300 bg-white px-3 py-2 disabled:bg-stone-50 disabled:text-stone-800";
const button="rounded-md border border-stone-300 bg-white px-4 py-2 font-semibold disabled:opacity-50";
const discard="Zavržem neshranjene spremembe?";
const fieldsetStyle = "mb-4 rounded-xl border border-stone-200 bg-white p-4";
const legendStyle = "px-1 text-lg font-semibold";
const threeColumnGrid = "grid gap-3 sm:grid-cols-3";
const countryOptions = getCountryOptions();
const gpsStatistics = [
  ["distanceKm", "Razdalja", "km"],
  ["totalAscentMeters", "Vzpon", "m"],
  ["totalDescentMeters", "Spust", "m"],
  ["lowestPointMeters", "Najnižja točka", "m"],
  ["highestPointMeters", "Najvišja točka", "m"],
] as const;

export function TourForm({initial}:{initial:ReturnType<typeof editorDetail>}) {
  const [{saved,values,editing,error,notice},dispatch]=useReducer(editorReducer,initial,openEditor);
  const [busy,setBusy]=useState(false);
  const lock=useRef(false);
  const unpublishDialog = useRef<HTMLDialogElement>(null);
  const [publicationPending, setPublicationPending] = useState(false);
  const [issues, setIssues] = useState<string[]>([]);
  const changes=changedGroups(saved.values,values), dirty=Object.keys(changes).length>0;
  useEffect(()=>{
    if (!dirty) return;
    function unload(e:BeforeUnloadEvent){e.preventDefault();e.returnValue="";}
    function follow(e:MouseEvent){
      if (e.target instanceof Element && e.target.closest("a[href]") && !e.ctrlKey && !e.metaKey && !window.confirm(discard)) {e.preventDefault();e.stopPropagation();}
    }
    window.addEventListener("beforeunload",unload);
    document.addEventListener("click",follow,true);
    return ()=>{window.removeEventListener("beforeunload",unload);document.removeEventListener("click",follow,true);};
  },[dirty]);
  function change(key:string,value:string){dispatch({type:"change",key,value});}
  function cancel(){if(dirty && !window.confirm(discard)) return;dispatch({type:"cancel"});}
  async function submit(e:React.FormEvent){
    e.preventDefault();
    if (!editing||!dirty||lock.current) return;
    lock.current=true;setBusy(true);
    try {
      buildPatch(changes);
      const result=await saveTour(saved.id, changes, saved.status === "PUBLISHED");
      if (!result.tour) {dispatch({type:"failed",error:result.error});return;}
      dispatch({type:"saved",tour:result.tour});
    } catch (err){dispatch({type:"failed",error:err instanceof Error?err.message:"Shranjevanje ni uspelo."});}
    finally{lock.current=false;setBusy(false);}
  }
  async function publish() {
    if (editing || saved.status !== "DRAFT" || lock.current) return;
    lock.current = true;
    setPublicationPending(true);
    setIssues([]);
    dispatch({ type: "clearMessages" });
    try {
      const readiness = await checkTourPublication(saved.id);
      if (readiness.error !== undefined) {
        dispatch({ type: "failed", error: readiness.error });
        return;
      }
      if (readiness.issues.length) {
        setIssues(readiness.issues);
        return;
      }

      const title = readiness.title || saved.values.title;
      const result = await confirmTourPublication(title, (message) => window.confirm(message), () => publishTour(saved.id));
      if (!result) return;
      if (result.tour) dispatch({ type: "published", tour: result.tour });
      else dispatch({ type: "failed", error: result.error });
    } catch {
      dispatch({ type: "failed", error: "Postopka objave ni bilo mogoče dokončati. Osveži stran in preveri stanje ture." });
    } finally {
      lock.current = false;
      setPublicationPending(false);
    }
  }

  async function unpublish() {
    if (editing || saved.status !== "PUBLISHED" || lock.current) return;
    lock.current = true;
    unpublishDialog.current?.close();
    setPublicationPending(true);
    dispatch({ type: "clearMessages" });
    try {
      const result = await unpublishTour(saved.id);
      if (result.tour) dispatch({ type: "unpublished", tour: result.tour });
      else dispatch({ type: "failed", error: result.error });
    } catch {
      dispatch({ type: "failed", error: "Umika objave ni bilo mogoče potrditi. Osveži stran in preveri stanje ture." });
    } finally {
      lock.current = false;
      setPublicationPending(false);
    }
  }

  const total=surfaces.reduce((sum,k)=>sum+Number(values[k]),0);
  return <main className="mx-auto max-w-5xl px-4 py-6">
    <Link href="/management/tours" className="text-[var(--color-mtb-dark)] underline">Nazaj na seznam tur</Link>
    <form onSubmit={submit}>
      <header className="my-5 flex flex-wrap items-center justify-between gap-3">
        <div><h1 className="text-2xl font-bold">#{saved.id} · {saved.values.title || "Neimenovana tura"}</h1>
          <p>{managementStatusLabel(saved.status)}{dirty && " · Neshranjene spremembe"}</p></div>
        <div className="flex flex-wrap gap-2">{editing ? <>
          <button type="submit" className={button} disabled={busy||!dirty}>{busy?"Shranjujem …":"Shrani"}</button>
          <button type="button" className={button} disabled={busy} onClick={cancel}>Prekliči</button></> :
          <>
            <button type="button" className={button} disabled={publicationPending} onClick={() => {
              setIssues([]);
              dispatch({ type: "edit" });
            }}>Uredi</button>
            {saved.status === "DRAFT" ? (
            <>
              <Link className={button} href={"/management/tours/" + saved.id + "/preview"} target="_blank" rel="noopener" prefetch={false}>
                Predogled
              </Link>
              <button type="button" className={button} disabled={publicationPending} onClick={publish}>
                {publicationPending ? "Objava v teku …" : "Objavi"}
              </button>
            </>
            ) : (
              <>
                <Link className={button} href={"/mtb/" + saved.id}>Javna stran</Link>
                <button type="button" className={button + " text-red-800"} disabled={publicationPending}
                  onClick={() => unpublishDialog.current?.showModal()}>
                  {publicationPending ? "Umik objave v teku …" : "Umakni objavo"}
                </button>
              </>
            )}
          </>}</div>
      </header>
      {editing && saved.status === "PUBLISHED" && (
        <p className="mb-4 text-sm text-stone-700">
          Tura je objavljena. Shranjene spremembe bodo takoj vidne na javni strani.
        </p>
      )}
      {error && <p className="mb-3 text-red-800" role="alert">{error}</p>}
      {issues.length > 0 && (
        <div className="mb-4 rounded-lg border border-amber-300 bg-amber-50 p-4" role="alert">
          <h2 className="font-semibold">Pred objavo dopolni podatke</h2>
          <ul className="mt-2 list-disc space-y-1 pl-5">
            {issues.map((issue) => <li key={issue}>{issue}</li>)}
          </ul>
        </div>
      )}
      <p role="status">{notice}</p>
      {["Osnovni podatki","Opisi","Zahtevnost in značilnosti","Podlaga"].map(group=><fieldset key={group} disabled={!editing||busy} className={fieldsetStyle}>
        <legend className={legendStyle}>{group}</legend>
        <div className="grid gap-3 sm:grid-cols-2">
          {fields.filter((field) => field.group === group).map((field) => {
            const { key, label, options, type, min, max, step, maxLength } = field;
            const value = values[key];
            const isCountry = key === "countryCode";
            const storedCountry = saved.values.countryCode;
            const isLegacyCountry = isCountry && storedCountry !== "" &&
              !countryOptions.some((country) => country.value === storedCountry);
            const onChange = (event: React.ChangeEvent<HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement>) =>
              change(key, event.target.value);
            const inputClass = type === "date" && value === ""
              ? control + " text-transparent focus:text-stone-900 disabled:text-transparent"
              : control;

            return (
              <label key={key} className={group === "Opisi" ? "sm:col-span-2" : ""}>
                {label}
                {isCountry || options ? (
                  <select className={control} value={value} onChange={onChange}>
                    <option value=""></option>
                    {isCountry ? (
                      <>
                        {isLegacyCountry && <option value={storedCountry}>{formatCountry(storedCountry)}</option>}
                        {countryOptions.map((country) => (
                          <option key={country.value} value={country.value}>{country.label}</option>
                        ))}
                      </>
                    ) : options?.map((option) => (
                      <option key={option} value={option}>
                        {option === "LOOP" || option === "POINT_TO_POINT"
                          ? formatRouteType(option)
                          : ratingLabels[key] ? option + " – " + ratingLabels[key][option] : option}
                      </option>
                    ))}
                  </select>
                ) : type === "duration" ? (
                  <span className="flex items-center gap-2">
                    <input
                      className={control + " min-w-0 text-right"}
                      type="text"
                      inputMode="decimal"
                      aria-describedby="duration-format-hint"
                      value={value}
                      onChange={onChange}
                      onBlur={(event) => {
                        const normalized = normalizeDurationInput(event.currentTarget.value);
                        if (normalized !== value) change(key, normalized);
                      }}
                    />
                    <span aria-hidden="true">h</span>
                  </span>
                ) : type === "textarea" ? (
                  <textarea
                    className={control}
                    rows={key === "technicalDescription" ? 6 : 3}
                    maxLength={maxLength}
                    value={value}
                    onChange={onChange}
                  />
                ) : (
                  <input
                    className={inputClass}
                    type={type ?? (min === undefined ? "text" : "number")}
                    min={min}
                    max={max}
                    step={step}
                    maxLength={maxLength}
                    disabled={key === "tourDate" && Boolean(saved.values.tourDate)}
                    value={value}
                    onChange={onChange}
                  />
                )}
              </label>
            );
          })}
        </div>
        {group === "Osnovni podatki" && (
          <p id="duration-format-hint" className="mt-3 text-sm text-stone-600">
            Vnos v urah, s korakom 0,5 h.
          </p>
        )}
        {group==="Zahtevnost in značilnosti" && <fieldset className="mt-4"><legend>Priporočena kolesa</legend><div className="flex flex-wrap gap-4">{bikes.map(k=><label key={k}><input type="checkbox" checked={values["bike."+k]==="1"} onChange={e=>change("bike."+k,e.target.checked?"1":"")}/> {formatBikeType(k)}</label>)}</div></fieldset>}
        {group==="Podlaga" && <><div className={threeColumnGrid}>{surfaces.map(k=><label key={k}>{formatSurfaceType(k)} (%)<input className={control} type="number" min="0" max="100" step="1" value={values[k]} onChange={e=>change(k,e.target.value)}/></label>)}</div>
          <p className="mt-3">Skupaj: {total} %{total!==100 && " · Za objavo mora biti vsota 100 %."}</p></>}
      </fieldset>)}
      <fieldset disabled className={fieldsetStyle}>
        <legend className={legendStyle}>GPS podatki</legend>
        <div className={threeColumnGrid}>
          {gpsStatistics.map(([key, label, unit]) => {
            const value = saved.statistics?.[key];
            return (
              <label key={key}>
                {label}
                <input
                  className={control}
                  type="text"
                  value={value == null ? "" : value.toLocaleString("sl-SI") + " " + unit}
                  readOnly
                />
              </label>
            );
          })}
        </div>
        <p className="mt-3 text-sm text-stone-600">Samodejno izračunani podatki iz GPS trase.</p>
      </fieldset>
    </form>
    {saved.status === "PUBLISHED" && !editing && (
      <dialog ref={unpublishDialog} aria-labelledby="unpublish-title" aria-describedby="unpublish-description"
        className="m-auto w-[min(90vw,32rem)] rounded-xl border border-stone-200 bg-white p-5 backdrop:bg-black/40">
        <h2 id="unpublish-title" className="text-lg font-semibold">Umik objave</h2>
        <p id="unpublish-description" className="mt-2 text-sm text-stone-700">
          Ali želiš umakniti objavo ture »{saved.values.title}«? Tura ne bo več dostopna na javni strani Explorer.
          Vsi podatki bodo ohranjeni, turo pa boš lahko ponovno uredil in objavil.
        </p>
        <form method="dialog" className="mt-4 flex flex-wrap justify-end gap-2">
          <button type="submit" className={button}>Prekliči</button>
          <button type="button" className={button + " border-red-800 text-red-800"} onClick={unpublish}>
            Umakni objavo
          </button>
        </form>
      </dialog>
    )}
  </main>;
}
