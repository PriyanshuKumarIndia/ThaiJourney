export async function register(){
  if(process.env.APP_ENV!=="production" && process.env.APP_ENV!=="staging")return;
  const {validateDeployment}=await import("./lib/deployment");
  validateDeployment(process.env);
}
