import {createCipheriv,createDecipheriv,createHash,randomBytes} from "node:crypto";
import {cookies} from "next/headers";
const cookieName="tj_session";
export const webOrigin=()=>process.env.WEB_ORIGIN || "http://localhost:3000";
export const issuer=()=>process.env.OIDC_ISSUER || "http://localhost:8180/realms/thaijourney";
export const localRoute=(value:string|null)=>value?.startsWith("/") && !value.startsWith("//") && !value.includes("\\") && !/[\u0000-\u0020]/.test(value) ? value : "/account";
export const cookieOptions=()=>({httpOnly:true,sameSite:"lax" as const,secure:webOrigin().startsWith("https:"),path:"/"});

function key(){
  const value=process.env.SESSION_SECRET;
  if(!value || value.length<32) throw new Error("SESSION_SECRET must be at least 32 characters");
  return createHash("sha256").update(value).digest();
}
export function seal(value:string){
  const nonce=randomBytes(12), cipher=createCipheriv("aes-256-gcm",key(),nonce);
  const encrypted=Buffer.concat([cipher.update(value,"utf8"),cipher.final()]);
  return Buffer.concat([nonce,cipher.getAuthTag(),encrypted]).toString("base64url");
}
export function unseal(value:string){
  const raw=Buffer.from(value,"base64url"), decipher=createDecipheriv("aes-256-gcm",key(),raw.subarray(0,12));
  decipher.setAuthTag(raw.subarray(12,28));
  return Buffer.concat([decipher.update(raw.subarray(28)),decipher.final()]).toString("utf8");
}
export async function session(){
  const value=(await cookies()).get(cookieName)?.value;
  if(!value) return null;
  try{
    const token=unseal(value);
    const claims=JSON.parse(Buffer.from(token.split(".")[1],"base64url").toString());
    if(claims.exp*1000<=Date.now()) return null;
    return {token, name:String(claims.name||claims.preferred_username||"Traveller"),email:String(claims.email||""),
      roles:(claims.realm_access?.roles || []) as string[]};
  }catch{return null;}
}
export async function writeSession(token:string,age:number){
  (await cookies()).set(cookieName,seal(token),{...cookieOptions(),maxAge:age});
}
export async function clearSession(){(await cookies()).delete(cookieName);}
