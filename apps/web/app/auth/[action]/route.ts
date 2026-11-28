import {createHash,randomBytes,timingSafeEqual} from "node:crypto";
import {cookies} from "next/headers";
import {clearSession,cookieOptions,issuer,localRoute,webOrigin,writeSession} from "../../../lib/session";

const client="thaijourney-web";
export async function GET(req:Request,{params}:{params:Promise<{action:string}>}){
  const {action}=await params;
  const callback=webOrigin()+"/auth/callback";
  const paramsIn=new URL(req.url).searchParams;
  const jar=await cookies();
  if(action==="login"){
    const verifier=randomBytes(32).toString("base64url"), state=randomBytes(32).toString("hex");
    jar.set("tj_oidc",JSON.stringify({verifier,state,redirect:localRoute(paramsIn.get("next"))}),{...cookieOptions(),maxAge:600});
    const query=new URLSearchParams({client_id:client,response_type:"code",redirect_uri:callback,scope:"openid profile email",
      state,code_challenge_method:"S256",code_challenge:createHash("sha256").update(verifier).digest("base64url")});
    return Response.redirect(issuer()+"/protocol/openid-connect/auth?"+query);
  }
  if(action==="callback"){
    const raw=jar.get("tj_oidc")?.value;
    jar.delete("tj_oidc");
    const code=paramsIn.get("code"),state=paramsIn.get("state");
    if(!raw || !code || !state) return new Response("Login expired. Return to the storefront and sign in again.",{status:400});
    try {
      const pending=JSON.parse(raw);
      const given=Buffer.from(state), expected=Buffer.from(pending.state);
      if(given.length!==expected.length || !timingSafeEqual(given,expected)) return new Response("Invalid login state.",{status:400});
      const response=await fetch((process.env.OIDC_BACKCHANNEL || issuer())+"/protocol/openid-connect/token",{
        method:"POST",body:new URLSearchParams({grant_type:"authorization_code",client_id:client,code,redirect_uri:callback,code_verifier:pending.verifier})
      });
      if(!response.ok) return new Response("The identity provider could not complete login.",{status:502});
      const result=await response.json();
      await writeSession(result.access_token,result.expires_in);
      return Response.redirect(webOrigin()+localRoute(pending.redirect));
    } catch {return new Response("Unable to complete sign in.",{status:502});}
  }
  return new Response(null,{status:404});
}
export async function POST(req:Request,{params}:{params:Promise<{action:string}>}){
  if((await params).action!=="logout" || req.headers.get("origin")!==webOrigin()) return new Response(null,{status:403});
  await clearSession();
  return Response.redirect(webOrigin()+"/",303);
}
