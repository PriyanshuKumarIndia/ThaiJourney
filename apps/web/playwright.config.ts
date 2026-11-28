import {defineConfig} from "@playwright/test";
export default defineConfig({
  testDir:"./e2e",workers:1,timeout:60000,
  use:{baseURL:process.env.WEB_ORIGIN||"http://localhost:3000",
    launchOptions:{executablePath:process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE,args:["--no-sandbox"]}}
});
