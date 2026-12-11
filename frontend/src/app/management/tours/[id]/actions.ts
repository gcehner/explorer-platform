"use server";
import { revalidatePath } from "next/cache";
import { getBackendBaseUrl } from "@/lib/tour-api";
import { isManagementAccessAllowed } from "@/lib/management-access";
import { buildPatch, editorDetail } from "@/lib/management-editor";

export async function saveTour(id: number, changes: unknown) {
  if (!isManagementAccessAllowed(process.env.NODE_ENV) || !Number.isSafeInteger(id) || id<1)
    return {error:"Urejanje ni na voljo."} as const;
  try {
    const patch=buildPatch(changes);
    if (!Object.keys(patch).length) return {error:"Ni sprememb za shranjevanje."} as const;
    const response=await fetch(getBackendBaseUrl()+"/api/management/tours/"+id,{
      method:"PATCH",headers:{"Content-Type":"application/json"},body:JSON.stringify(patch),cache:"no-store"
    });
    if (!response.ok) {
      const detail=await response.json().catch(()=>null);
      return {error:response.status===409 ? "Urejati je mogoče le osnutke." : "Shranjevanje ni uspelo. "+(typeof detail?.message==="string"?detail.message:"HTTP "+response.status)} as const;
    }
    const tour=editorDetail(await response.json(),id);
    revalidatePath("/management/tours");
    return {tour} as const;
  } catch (error) {
    return {error:error instanceof Error ? error.message : "Shranjevanje ni uspelo."} as const;
  }
}
