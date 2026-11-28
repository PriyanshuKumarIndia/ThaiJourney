import {expect,test,type Page} from "@playwright/test";

const travelDate=()=>{
  const date=new Date();date.setUTCDate(date.getUTCDate()+35);return date.toISOString().slice(0,10);
};
const demoPassword="ThaiJourney-local-2026";
async function login(page:Page,username:string,path:string){
  await page.goto("/auth/login?next="+encodeURIComponent(path));
  await page.locator("#username").fill(username);
  await page.locator("#password").fill(demoPassword);
  await page.locator("#kc-login").click();
  await expect(page).toHaveURL(new RegExp(path.replaceAll("/","\\/")+"$"));
}
async function pay(page:Page){
  await page.getByRole("button",{name:"Start demo payment"}).click();
  await page.getByRole("button",{name:"Simulate success"}).click();
  await expect(page.getByRole("heading",{name:"Your demo trip is confirmed"})).toBeVisible();
}
async function names(page:Page){
  await page.getByLabel("Traveller 1").fill("Demo One");
  await page.getByLabel("Traveller 2").fill("Demo Two");
  await page.getByRole("checkbox").check();
}
test("storefront searches and fits a mobile viewport",async({page})=>{
  await page.setViewportSize({width:390,height:844});
  await page.goto("/");
  await expect(page.getByRole("heading",{name:"Thailand, on your terms."})).toBeVisible();
  expect(await page.evaluate(()=>document.documentElement.scrollWidth)).toBeLessThanOrEqual(390);
  await page.getByLabel("Destination",{exact:true}).selectOption("bangkok");
  await page.getByRole("button",{name:"Search trips"}).click();
  await expect(page.getByRole("heading",{name:"Find your Thailand trip"})).toBeVisible();
  await expect(page.getByRole("link",{name:"View details for Bangkok & Pattaya Escape"})).toBeVisible();
});
test("instant booking takes a deposit and balance, then permits refund",async({page,browser})=>{
  await login(page,"traveller","/packages/bangkok-pattaya-escape");
  await page.getByLabel("Travel start").fill(travelDate());
  await page.getByRole("button",{name:"Check price"}).click();
  await page.getByRole("button",{name:"Create quote"}).click();
  await names(page);
  await page.getByRole("button",{name:"Reserve and continue"}).click();
  await expect(page.getByRole("heading",{name:"Checkout"})).toBeVisible();
  await page.getByRole("button",{name:"Start demo payment"}).click();
  await page.getByRole("button",{name:"Simulate failure"}).click();
  await expect(page.getByRole("alert").filter({hasText:"The simulated payment failed"})).toBeVisible();
  await pay(page);
  await expect(page.getByText("Partially paid",{exact:true})).toBeVisible();
  await pay(page);
  await expect(page.getByText("Paid",{exact:true})).toBeVisible();
  const voucher=await page.request.get(await page.getByRole("link",{name:"Download demo voucher"}).getAttribute("href")||"");
  expect(voucher.headers()["content-type"]).toContain("application/pdf");
  const bookingId=page.url().split("/").at(-1);
  const ref=(await page.locator(".page-top p").innerText()).split(" · ")[0];
  await page.getByLabel("Reason").fill("Demo cancellation requested.");
  await page.getByRole("button",{name:"Send request"}).click();
  await expect(page.getByText("Cancellation requested.")).toBeVisible();
  await page.goto("/admin/dashboard");
  await expect(page.getByRole("heading",{name:"Access denied"})).toBeVisible();
  const staff=await browser.newPage();
  await login(staff,"staff","/admin/refunds");
  await staff.getByRole("row").filter({hasText:ref}).getByRole("button",{name:"Approve cancellation"}).click();
  await expect(staff.getByRole("row").filter({hasText:ref}).filter({hasText:"APPROVED"})).toBeVisible();
  await staff.getByRole("row").filter({hasText:ref}).filter({has:staff.getByRole("button",{name:"Demo refund"})}).first().getByRole("button",{name:"Demo refund"}).click();
  await expect(staff.getByText("Saved.",{exact:true})).toBeVisible();
  await page.goto("/account/bookings/"+bookingId);
  await expect(page.getByText("Partially refunded",{exact:true})).toBeVisible();
  await staff.close();
});
test("on-request offer and guest enquiry enter staff queues",async({page,browser})=>{
  await login(page,"traveller","/packages/krabi-phuket-discovery");
  await page.getByLabel("Travel start").fill(travelDate());
  await page.getByRole("button",{name:"Check price"}).click();
  await page.getByRole("button",{name:"Request supplier confirmation"}).click();
  await expect(page.getByText("Your request is with the trip team.")).toBeVisible();
  const staff=await browser.newPage();
  await login(staff,"staff","/admin/quotes");
  const row=staff.getByRole("row").filter({hasText:"Krabi & Phuket Discovery"}).filter({has:staff.getByRole("button",{name:"Issue offer"})}).first();
  await row.getByRole("textbox",{name:"Supplier reference"}).fill("DEMO-"+Date.now());
  await row.getByRole("button",{name:"Issue offer"}).click();
  await expect(staff.getByText("Saved.",{exact:true})).toBeVisible();
  await page.goto("/account/bookings");
  const offer=page.locator(".quote-card").filter({hasText:"Krabi & Phuket Discovery"}).filter({has:page.getByRole("button",{name:"Accept offer and reserve"})}).first();
  await offer.getByLabel("Traveller 1").fill("Demo One");
  await offer.getByLabel("Traveller 2").fill("Demo Two");
  await offer.getByRole("checkbox").check();
  await offer.getByRole("button",{name:"Accept offer and reserve"}).click();
  await expect(page.getByRole("heading",{name:"Checkout"})).toBeVisible();
  await pay(page);
  await staff.close();
  const guest=await browser.newPage();
  await guest.goto("/custom-trip");
  await guest.getByLabel("Your name").fill("Demo Visitor");
  await guest.getByLabel("Email").fill("guest-"+Date.now()+"@example.test");
  await guest.getByLabel("Tell us about your trip").fill("A fictional demo week in Bangkok and Krabi.");
  await guest.getByRole("button",{name:"Send enquiry"}).click();
  await expect(guest.getByText("Enquiry saved.")).toBeVisible();
  await guest.close();
});

test("competing reservations cannot oversell the final capacity",async({page,browser,baseURL})=>{
  await login(page,"traveller","/account");
  const staff=await browser.newPage();
  await login(staff,"staff","/admin/inventory");
  const product=await (await page.request.get("/api/v1/activities/railay-kayak")).json();
  const date=new Date();date.setUTCDate(date.getUTCDate()+70);
  const travelStart=date.toISOString().slice(0,10);
  const headers={Origin:baseURL||"http://localhost:3000"};
  const configured=await staff.request.put("/api/v1/admin/inventory",{headers,data:{productId:product.id,date:travelStart,capacity:2}});
  expect(configured.ok()).toBeTruthy();
  async function offer(){
    const result=await page.request.post("/api/v1/quotes",{headers,data:{productId:product.id,travelStart,adults:2,childrenAges:[],rooms:1,currency:"INR"}});
    expect(result.status()).toBe(201);
    const q=await result.json();
    expect((await page.request.post("/api/v1/quotes/"+q.id+"/accept",{headers,data:{}})).ok()).toBeTruthy();
    return q;
  }
  const quotes=[await offer(),await offer()];
  const responses=await Promise.all(quotes.map(q=>page.request.post("/api/v1/bookings",{headers:{...headers,"Idempotency-Key":crypto.randomUUID()},
    data:{quoteId:q.id,quoteVersion:q.version,acceptedPolicyVersion:q.policy_version,
      travellers:[{name:"Demo One"},{name:"Demo Two"}],contact:{email:"traveller@example.invalid"}}})));
  expect(responses.map(r=>r.status()).sort()).toEqual([201,409]);
  const booked=await responses.find(r=>r.ok())?.json();
  expect((await staff.request.get("/api/v1/bookings/"+booked.id)).status()).toBe(404);
  expect((await page.request.post("/api/v1/bookings/"+booked.id+"/cancellation-requests",{headers,data:{reason:"End of concurrency test"}})).ok()).toBeTruthy();
  expect((await staff.request.post("/api/v1/admin/bookings/"+booked.id+"/cancel",{headers,data:{}})).ok()).toBeTruthy();
  await staff.close();
});
