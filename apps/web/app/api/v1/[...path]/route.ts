import {origin} from "../../../../lib/api";
import {session,webOrigin} from "../../../../lib/session";
import {BodyTooLarge,readBoundedBody} from "../../../../lib/request-body";

async function proxy(req:Request,{params}:{params:Promise<{path:string[]}>}){
  const {path}=await params;
  if(path.some(segment=> !/^[a-zA-Z0-9_-]+$/.test(segment)) || path[0]==="webhooks") return new Response(null,{status:404});
  const writes=!["GET","HEAD"].includes(req.method);
  if(writes && req.headers.get("origin")!==webOrigin()) return new Response("Invalid request origin",{status:403});
  let body:Uint8Array<ArrayBuffer>|undefined;
  try{if(writes)body=await readBoundedBody(req,32768);}
  catch(error){return new Response(null,{status:error instanceof BodyTooLarge?413:400});}
  const user=await session(), headers=new Headers();
  if(user) headers.set("Authorization","Bearer "+user.token);
  for(const key of ["Content-Type","Idempotency-Key"]){
    const value=req.headers.get(key); if(value)headers.set(key,value);
  }
  try{
    const upstream=await fetch(origin()+"/api/v1/"+path.join("/")+new URL(req.url).search,{method:req.method,headers,body,cache:"no-store",signal:AbortSignal.timeout(15000)});
    const returned=new Headers({"cache-control":"no-store"});
    for(const key of ["Content-Type","Content-Disposition","Retry-After"]){
      const value=upstream.headers.get(key); if(value)returned.set(key,value);
    }
    return new Response(upstream.body,{status:upstream.status,headers:returned});
  }catch{
    return Response.json({detail:"The trip service is temporarily unavailable."},{status:503});
  }
}
export {proxy as GET,proxy as POST,proxy as PUT};
