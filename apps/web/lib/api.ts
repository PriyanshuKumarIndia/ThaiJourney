export type Product = {
  id:string; title:string; slug:string; description:string; image:string; type:"PACKAGE"|"HOTEL"|"ACTIVITY"|"TRANSFER";
  nights:number; base_minor:number; deposit_percent:number; mode:"INSTANT"|"REQUEST"; basis:"PERSON"|"ROOM_NIGHT"|"VEHICLE";
  city:string; city_name:string; policy_version:number; itinerary:string
};
export type Destination={slug:string; name:string; description:string; image:string};
export type Quote={id:string;title:string;slug:string;mode:string;status:string;version:number;expires_at:string;policy_version:number;total_minor:number;deposit_minor:number;balance_minor:number};
export type Booking={id:string;reference:string;title:string;status:string;supplier_status:string;financial_status:string;total_minor:number;travel_start:string;travel_end:string;hold_expires_at:string|null};
export const origin=()=>process.env.API_ORIGIN || "http://localhost:8089";
export class ApiError extends Error { constructor(public status:number,message:string){super(message);} }
export async function read<T>(path:string,token?:string):Promise<T>{
  const response=await fetch(origin()+"/api/v1"+path,{cache:"no-store",headers:token?{Authorization:"Bearer "+token}:undefined});
  if(!response.ok) throw new ApiError(response.status,"The requested data is unavailable.");
  return response.json() as Promise<T>;
}
export async function change<T=void>(path:string,body:unknown,method="POST",key?:string):Promise<T>{
  const response=await fetch("/api/v1"+path,{method,headers:{"Content-Type":"application/json",...(key?{"Idempotency-Key":key}:{})},body:JSON.stringify(body)});
  if(!response.ok){
    const problem=await response.json().catch(()=>null);
    throw new ApiError(response.status,problem?.detail || (response.status===401?"Please sign in to continue.":"The request could not be completed."));
  }
  const raw=await response.text();
  return (raw ? JSON.parse(raw) : undefined) as T;
}
export const money=(minor:number)=>new Intl.NumberFormat("en-IN",{style:"currency",currency:"INR",maximumFractionDigits:minor%100===0?0:2}).format(minor/100);
export const label=(value:string)=>value.toLowerCase().replaceAll("_"," ").replace(/^./,x=>x.toUpperCase());
export const productHref=(p:Product)=>`/${({PACKAGE:"packages",HOTEL:"hotels",ACTIVITY:"activities",TRANSFER:"transfers"} as const)[p.type]}/${p.slug}`;
