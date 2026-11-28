import {describe,expect,it} from "vitest";
import {validateDeployment} from "./deployment";

const settings={WEB_ORIGIN:"https://travel.example.test",OIDC_ISSUER:"https://login.example.test/realms/travel",
  OIDC_BACKCHANNEL:"https://login.example.test/realms/travel",API_ORIGIN:"http://api:8089",
  SESSION_SECRET:"example-unit-test-secret-with-sufficient-length"};
describe("deployment config",()=>{
  it("accepts HTTPS public origins with a private backend",()=>expect(()=>validateDeployment(settings)).not.toThrow());
  it("rejects an origin with a path",()=>expect(()=>validateDeployment({...settings,WEB_ORIGIN:"https://example.test/book"})).toThrow("WEB_ORIGIN"));
  it("rejects an insecure identity endpoint",()=>expect(()=>validateDeployment({...settings,OIDC_BACKCHANNEL:"http://keycloak:8180"})).toThrow("OIDC_BACKCHANNEL"));
  it("rejects a demo session credential",()=>expect(()=>validateDeployment({...settings,SESSION_SECRET:"local-demo-session-secret-at-least-32-characters"})).toThrow("SESSION_SECRET"));
});
