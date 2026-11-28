import {validateDeployment} from "../lib/deployment.ts";

if (process.env.APP_ENV==="production" || process.env.APP_ENV==="staging") {
  validateDeployment(process.env);
}
