export function validateDeployment(env:Readonly<Record<string,string|undefined>>){
  for (const name of ["WEB_ORIGIN","OIDC_ISSUER","OIDC_BACKCHANNEL"] as const){
    const url=URL.parse(env[name]||"");
    if(!url || url.protocol!=="https:" || url.username || url.password || url.hash || url.search ||
      (name==="WEB_ORIGIN" && url.origin!==env[name]))throw new Error(name+" must be configured as an HTTPS URL.");
  }
  const api=URL.parse(env.API_ORIGIN||"");
  if(!api || !["https:","http:"].includes(api.protocol) || api.origin!==env.API_ORIGIN)
    throw new Error("API_ORIGIN must be an explicit private service origin.");
  if(!env.SESSION_SECRET || env.SESSION_SECRET.length<32 || /^(?:local-demo|CHANGE_ME)/i.test(env.SESSION_SECRET))
    throw new Error("A separately generated SESSION_SECRET is required.");
}
